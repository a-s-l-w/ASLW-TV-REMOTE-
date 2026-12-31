package com.myremote.app.domain
interface StreamerController {
    val connectionState: ConnectionState
    suspend fun powerOn()
    suspend fun powerOff()
    suspend fun sendKey(key: RemoteKey, pressKind: PressKind = PressKind.SHORT)
}