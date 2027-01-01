// Adapted from CouchPilot (Apache-2.0), see LICENSE-THIRD-PARTY.md. Modified for this project.
package studio.veneruso.remote

import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import studio.veneruso.remote.core.googletv.GoogleTvDriver
import studio.veneruso.remote.core.googletv.PairingHandshake
import studio.veneruso.remote.core.googletv.PairingProtocol
import studio.veneruso.remote.core.googletv.ProtoWire
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

private const val ALIAS = "vs-remote-google-tv-2"

/** The private key never leaves the Android Keystore. */
private object ClientIdentity : X509ExtendedKeyManager() {
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    val certificate: X509Certificate by lazy {
        if (!store.containsAlias(ALIAS)) {
            val now = System.currentTimeMillis()
            // TLS hands the Keystore pre-hashed or already padded data (PSS is done as a raw
            // RSA operation), so the key must allow that too, or the handshake fails.
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(false)
                .setCertificateSubject(X500Principal("CN=VS Remote"))
                .setCertificateSerialNumber(BigInteger.valueOf(now))
                .setCertificateNotBefore(Date(now - 86_400_000L))
                .setCertificateNotAfter(Date(now + 20L * 365 * 86_400_000L))
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
                .apply { initialize(spec) }.generateKeyPair()
        }
        store.getCertificate(ALIAS) as X509Certificate
    }

    override fun getClientAliases(keyType: String?, issuers: Array<Principal>?): Array<String> = arrayOf(ALIAS)
    override fun chooseClientAlias(keyType: Array<String>?, issuers: Array<Principal>?, socket: Socket?): String = ALIAS
    override fun getServerAliases(keyType: String?, issuers: Array<Principal>?): Array<String>? = null
    override fun chooseServerAlias(keyType: String?, issuers: Array<Principal>?, socket: Socket?): String? = null
    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(certificate)
    override fun getPrivateKey(alias: String?): PrivateKey = store.getKey(ALIAS, null) as PrivateKey
}

private fun pinOf(certificate: X509Certificate): String = MessageDigest.getInstance("SHA-256")
    .digest(certificate.encoded).joinToString("") { "%02x".format(it) }

/** The TV certificate is self-signed: the on-screen code authenticates it, then we pin it. */
@SuppressLint("CustomX509TrustManager")
private class PinnedTrust(private val pin: String?) : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
    override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {
        val certificate = chain?.singleOrNull() ?: throw CertificateException("Certificato TV inatteso")
        certificate.checkValidity()
        if (pin == null) certificate.verify(certificate.publicKey)
        else if (pinOf(certificate) != pin) throw CertificateException("La TV è cambiata: rimuovila e associala di nuovo")
    }
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private fun openTls(host: String, port: Int, pin: String?): SSLSocket {
    ClientIdentity.certificate
    val context = SSLContext.getInstance("TLS")
    context.init(arrayOf(ClientIdentity), arrayOf(PinnedTrust(pin)), null)
    val socket = context.socketFactory.createSocket() as SSLSocket
    try {
        socket.soTimeout = 15_000
        socket.connect(InetSocketAddress(host, port), 8_000)
        socket.startHandshake()
        return socket
    } catch (error: Exception) {
        socket.close()
        throw error
    }
}

/** Blocks until the TV is ready for commands. */
fun connectGoogleTv(host: String, pin: String): GoogleTvDriver {
    val socket = openTls(host, 6466, pin)
    return GoogleTvDriver(socket.inputStream, socket.outputStream, socket).also { it.start() }
}

/** An open pairing exchange, waiting for the code shown on the TV. */
class GoogleTvPairing private constructor(
    val host: String,
    val name: String,
    private val socket: SSLSocket,
    private val handshake: PairingHandshake,
) : AutoCloseable {
    /** Returns the certificate pin to save. */
    fun finish(code: String): String {
        val server = socket.session.peerCertificates.single() as X509Certificate
        val secret = PairingProtocol.secretHash(
            ClientIdentity.certificate.publicKey as RSAPublicKey, server.publicKey as RSAPublicKey, code.trim())
        ProtoWire.writeFrame(socket.outputStream, handshake.submitSecret(secret))
        handshake.accept(ProtoWire.readFrame(socket.inputStream) ?: throw IOException("La TV ha chiuso il pairing"))
        check(handshake.step == PairingHandshake.Step.COMPLETE)
        return pinOf(server)
    }

    override fun close() = socket.close()

    companion object {
        fun begin(host: String, name: String): GoogleTvPairing {
            val socket = openTls(host, 6467, null)
            try {
                val handshake = PairingHandshake()
                ProtoWire.writeFrame(socket.outputStream, handshake.request("VS Remote"))
                repeat(3) {
                    val reply = ProtoWire.readFrame(socket.inputStream) ?: throw IOException("La TV ha chiuso il pairing")
                    handshake.accept(reply)?.let { ProtoWire.writeFrame(socket.outputStream, it) }
                }
                check(handshake.step == PairingHandshake.Step.CODE_REQUIRED)
                return GoogleTvPairing(host, name, socket, handshake)
            } catch (error: Exception) {
                socket.close()
                throw error
            }
        }
    }
}
