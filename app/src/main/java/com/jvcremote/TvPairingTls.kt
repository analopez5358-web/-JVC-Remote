package com.jvcremote

import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

class TvPairingTls(private val identityStore: TvIdentityStore) {
    fun connect(host: String, port: Int): SSLSocket {
        val identity = identityStore.get()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(identity.keyStore, identity.password)
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, arrayOf(trustAll), SecureRandom())
        }
        val raw = Socket()
        raw.tcpNoDelay = true
        raw.connect(InetSocketAddress(host, port), 8000)
        return try {
            (context.socketFactory.createSocket(raw, host, port, true) as SSLSocket).apply {
                soTimeout = 15000
                startHandshake()
            }
        } catch (t: Throwable) {
            raw.close()
            throw t
        }
    }
}
