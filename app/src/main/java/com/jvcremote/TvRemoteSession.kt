package com.jvcremote

import com.jvcremote.proto.remote.RemoteMessageProto
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket

class TvRemoteSession(
    private val host: String,
    private val tls: TvPairingTls
) {
    private val closed = AtomicBoolean(true)
    private val ready = CountDownLatch(1)
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var failure: String? = null
    private val writeLock = Any()
    @Volatile private var activeFeatures = DEFAULT_FEATURES

    @Synchronized
    @Throws(IOException::class)
    fun connect() {
        close()
        failure = null
        // Wait for the TV's RemoteStart message before enabling the controls.
        val latch = CountDownLatch(1)
        val s = tls.connect(host, 6466)
        socket = s
        s.soTimeout = 0
        closed.set(false)
        Thread({ readLoop(s, latch) }, "JVC-Remote-Reader").apply {
            isDaemon = true
            start()
        }
        if (!latch.await(15, TimeUnit.SECONDS)) {
            close()
            throw IOException(failure ?: "El televisor no completó el inicio del control remoto.")
        }
        failure?.let { close(); throw IOException(it) }
    }

    fun isConnected(): Boolean = !closed.get() && socket?.let { it.isConnected && !it.isClosed } == true

    fun sendKey(code: Int) {
        if (closed.get()) throw IOException("El control remoto no está conectado.")
        val key = RemoteMessageProto.RemoteKeyCode.forNumber(code)
            ?: throw IOException("Código de botón no compatible: $code")
        val msg = RemoteMessageProto.RemoteMessage.newBuilder()
            .setRemoteKeyInject(
                RemoteMessageProto.RemoteKeyInject.newBuilder()
                    .setKeyCode(key)
                    .setDirection(RemoteMessageProto.RemoteDirection.SHORT)
            ).build()
        write(msg)
    }

    fun sendText(text: String, deleteCount: Int = 0) {
        if (closed.get()) throw IOException("El control remoto no está conectado.")
        if (text.isEmpty() && deleteCount == 0) return
        // Field id 0 is the protocol's blind-edit mode: delete the requested
        // number of characters, then commit the supplied text.
        val edit = RemoteMessageProto.RemoteEditInfo.newBuilder()
            .setInsert(2)
            .setTextFieldStatus(
                RemoteMessageProto.RemoteImeObject.newBuilder()
                    .setStart(0)
                    .setEnd(deleteCount)
                    .setValue(text)
            )
        val batch = RemoteMessageProto.RemoteImeBatchEdit.newBuilder()
            .setImeCounter(0)
            .setFieldCounter(0)
            .addEditInfo(edit)
        write(RemoteMessageProto.RemoteMessage.newBuilder().setRemoteImeBatchEdit(batch).build())
    }

    @Synchronized
    fun close() {
        closed.set(true)
        runCatching { socket?.close() }
        socket = null
    }

    private fun readLoop(s: SSLSocket, latch: CountDownLatch) {
        try {
            while (!closed.get()) {
                val bytes = s.inputStream.readDelimited() ?: throw EOFException("El televisor cerró la conexión.")
                val msg = RemoteMessageProto.RemoteMessage.parseFrom(bytes)
                when {
                    msg.hasRemoteConfigure() -> {
                        activeFeatures = activeFeatures and msg.remoteConfigure.code1
                        val reply = RemoteMessageProto.RemoteMessage.newBuilder()
                            .setRemoteConfigure(
                                RemoteMessageProto.RemoteConfigure.newBuilder()
                                    .setCode1(activeFeatures)
                                    .setDeviceInfo(
                                        RemoteMessageProto.RemoteDeviceInfo.newBuilder()
                                            .setUnknown1(1)
                                            .setUnknown2("1")
                                            .setPackageName("atvremote")
                                            .setAppVersion("1.0.0")
                                    )
                            ).build()
                        write(reply)
                    }
                    msg.hasRemoteSetActive() -> {
                        write(
                            RemoteMessageProto.RemoteMessage.newBuilder()
                                .setRemoteSetActive(
                                    RemoteMessageProto.RemoteSetActive.newBuilder().setActive(activeFeatures)
                                ).build()
                        )
                    }
                    msg.hasRemotePingRequest() -> {
                        write(
                            RemoteMessageProto.RemoteMessage.newBuilder()
                                .setRemotePingResponse(
                                    RemoteMessageProto.RemotePingResponse.newBuilder()
                                        .setVal1(msg.remotePingRequest.val1)
                                ).build()
                        )
                    }
                    msg.hasRemoteStart() -> latch.countDown()
                }
            }
        } catch (t: Throwable) {
            if (!closed.get()) failure = t.message ?: "Se perdió la conexión con el televisor."
            latch.countDown()
            closed.set(true)
            runCatching { s.close() }
        }
    }

    private fun write(message: RemoteMessageProto.RemoteMessage) {
        val s = socket ?: throw IOException("No hay conexión con el televisor.")
        synchronized(writeLock) {
            if (closed.get()) throw IOException("El control remoto está desconectado.")
            s.outputStream.writeDelimited(message.toByteArray())
        }
    }

    private companion object {
        const val FEATURE_PING = 1 shl 0
        const val FEATURE_KEY = 1 shl 1
        const val FEATURE_IME = 1 shl 2
        const val FEATURE_POWER = 1 shl 5
        const val FEATURE_VOLUME = 1 shl 6
        const val FEATURE_APP_LINK = 1 shl 9
        const val DEFAULT_FEATURES =
            FEATURE_PING or FEATURE_KEY or FEATURE_IME or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK
    }
}

private fun java.io.OutputStream.writeDelimited(payload: ByteArray) {
    var size = payload.size
    while ((size and 0x7f.inv()) != 0) {
        write((size and 0x7f) or 0x80)
        size = size ushr 7
    }
    write(size)
    write(payload)
    flush()
}

private fun java.io.InputStream.readDelimited(): ByteArray? {
    val first = read()
    if (first < 0) return null
    var length = first and 0x7f
    var shift = 7
    var current = first
    while ((current and 0x80) != 0) {
        current = read()
        if (current < 0) throw EOFException("Prefijo protobuf incompleto.")
        if (shift > 28) throw IOException("Longitud protobuf inválida.")
        length = length or ((current and 0x7f) shl shift)
        shift += 7
    }
    if (length > 4 * 1024 * 1024) throw IOException("Mensaje protobuf demasiado grande.")
    val bytes = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val n = read(bytes, offset, length - offset)
        if (n < 0) throw EOFException("Mensaje protobuf incompleto.")
        offset += n
    }
    return bytes
}
