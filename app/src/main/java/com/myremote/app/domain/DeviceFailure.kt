package com.myremote.app.domain
import java.io.IOException
enum class FailureKind { NETWORK, SECURITY, NOT_CONNECTED, UNKNOWN }
open class DeviceFailure(val kind: FailureKind, message: String, cause: Throwable? = null) : IOException(message, cause)
internal fun isTlsIdentityFailure(error: Throwable): Boolean = generateSequence(error) { it.cause }
    .any { it is java.security.cert.CertificateException || it is javax.net.ssl.SSLPeerUnverifiedException }
