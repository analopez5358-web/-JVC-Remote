package com.jvcremote

import com.google.polo.wire.protobuf.PoloProto
import com.google.protobuf.ByteString
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

class TvPairingClient(
    private val host: String,
    private val tls: TvPairingTls
) {
    private var socket: SSLSocket? = null

    @Synchronized
    fun begin(): String {
        close()
        val s = tls.connect(host, 6467)
        socket = s
        try {
            s.send(outer {
                pairingRequest = PoloProto.PairingRequest.newBuilder()
                    .setServiceName("atvremote")
                    .setClientName("JVC Remote")
                    .build()
            })
            while (true) {
                val incoming = s.receive()
                if (incoming.status != PoloProto.OuterMessage.Status.STATUS_OK) {
                    throw IOException("El televisor rechazó el emparejamiento: ${incoming.status}")
                }
                when {
                    incoming.hasPairingRequestAck() -> s.send(outer {
                        options = PoloProto.Options.newBuilder()
                            .setPreferredRole(PoloProto.Options.RoleType.ROLE_TYPE_INPUT)
                            .addInputEncodings(encoding())
                            .build()
                    })
                    incoming.hasOptions() -> s.send(outer {
                        configuration = PoloProto.Configuration.newBuilder()
                            .setClientRole(PoloProto.Options.RoleType.ROLE_TYPE_INPUT)
                            .setEncoding(encoding())
                            .build()
                    })
                    incoming.hasConfigurationAck() -> return "El televisor debe mostrar ahora el código de emparejamiento."
                    incoming.hasSecretAck() -> return "El televisor confirmó el emparejamiento."
                }
            }
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    @Synchronized
    fun submitPin(pin: String): String {
        val s = socket ?: throw IOException("Primero solicita el emparejamiento.")
        val normalized = pin.trim().uppercase()
        require(normalized.length == 6 && normalized.all { it.isDigit() || it in 'A'..'F' }) {
            "El código debe tener seis caracteres hexadecimales."
        }
        try {
            val clientKey = tlsIdentityCertificate().publicKey as? RSAPublicKey
                ?: throw IOException("No se pudo leer la identidad RSA del teléfono.")
            val serverCertificate = s.session.peerCertificates.firstOrNull() as? java.security.cert.X509Certificate
                ?: throw IOException("El televisor no presentó un certificado.")
            val serverKey = serverCertificate.publicKey as? RSAPublicKey
                ?: throw IOException("El certificado del televisor no usa RSA.")
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(unsigned(clientKey.modulus))
            digest.update(unsigned(clientKey.publicExponent))
            digest.update(unsigned(serverKey.modulus))
            digest.update(unsigned(serverKey.publicExponent))
            digest.update(byteArrayOf(
                normalized.substring(2, 4).toInt(16).toByte(),
                normalized.substring(4, 6).toInt(16).toByte()
            ))
            val secret = digest.digest()
            if ((secret[0].toInt() and 0xff) != normalized.substring(0, 2).toInt(16)) {
                throw IOException("El código no coincide. Revisa los seis caracteres que muestra el TV.")
            }
            s.send(outer {
                this.secret = PoloProto.Secret.newBuilder().setSecret(ByteString.copyFrom(secret)).build()
            })
            while (true) {
                val response = s.receive()
                if (response.status != PoloProto.OuterMessage.Status.STATUS_OK) {
                    throw IOException("El televisor rechazó el código: ${response.status}")
                }
                if (response.hasSecretAck()) return "¡Emparejamiento confirmado por el televisor!"
            }
        } finally {
            close()
        }
    }

    private fun tlsIdentityCertificate() = identity.certificate
    private val identity by lazy { identityStore.get() }
    private lateinit var identityStore: TvIdentityStore

    fun setIdentityStore(store: TvIdentityStore) { identityStore = store }

    @Synchronized
    fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun encoding() = PoloProto.Options.Encoding.newBuilder()
        .setType(PoloProto.Options.Encoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
        .setSymbolLength(6)
        .build()

    private fun outer(block: PoloProto.OuterMessage.Builder.() -> Unit) =
        PoloProto.OuterMessage.newBuilder()
            .setProtocolVersion(2)
            .setStatus(PoloProto.OuterMessage.Status.STATUS_OK)
            .apply(block)
            .build()

    private fun SSLSocket.send(message: PoloProto.OuterMessage) {
        outputStream.writeDelimited(message.toByteArray())
    }

    private fun SSLSocket.receive(): PoloProto.OuterMessage {
        val bytes = inputStream.readDelimited() ?: throw EOFException("El TV cerró la conexión.")
        return PoloProto.OuterMessage.parseFrom(bytes)
    }

    private fun unsigned(value: java.math.BigInteger): ByteArray {
        val bytes = value.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }
}

private fun OutputStream.writeDelimited(payload: ByteArray) {
    var size = payload.size
    while ((size and 0x7f.inv()) != 0) {
        write((size and 0x7f) or 0x80)
        size = size ushr 7
    }
    write(size)
    write(payload)
    flush()
}

private fun InputStream.readDelimited(): ByteArray? {
    val first = read()
    if (first == -1) return null
    var length = first and 0x7f
    var shift = 7
    var current = first
    while ((current and 0x80) != 0) {
        current = read()
        if (current == -1) throw EOFException("Prefijo incompleto.")
        if (shift > 28) throw IOException("Longitud de mensaje inválida.")
        length = length or ((current and 0x7f) shl shift)
        shift += 7
    }
    if (length > 1024 * 1024) throw IOException("Mensaje demasiado grande.")
    val result = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val count = read(result, offset, length - offset)
        if (count < 0) throw EOFException("Mensaje incompleto.")
        offset += count
    }
    return result
}
