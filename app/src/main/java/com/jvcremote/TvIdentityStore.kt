package com.jvcremote

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date

data class TvClientIdentity(
    val keyStore: KeyStore,
    val password: CharArray,
    val certificate: X509Certificate
)

class TvIdentityStore(context: Context) {
    private val file = File(context.filesDir, "jvc-remote-identity.p12")
    private val password = "jvc-remote-local".toCharArray()

    @Synchronized
    fun get(): TvClientIdentity {
        if (file.exists()) {
            runCatching {
                val ks = KeyStore.getInstance("PKCS12")
                ks.load(ByteArrayInputStream(file.readBytes()), password)
                val cert = ks.getCertificate(ALIAS) as X509Certificate
                cert.checkValidity()
                return TvClientIdentity(ks, password, cert)
            }
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048, SecureRandom())
        }.generateKeyPair()
        val subject = X500Name("CN=JVC Remote, O=Local Remote, C=HN")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            subject,
            BigInteger.valueOf(now),
            Date(now - 86_400_000L),
            Date(now + 3_155_760_000_000L),
            subject,
            pair.public
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        builder.addExtension(
            Extension.keyUsage, true,
            KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment or KeyUsage.keyCertSign)
        )
        builder.addExtension(
            Extension.extendedKeyUsage, false,
            ExtendedKeyUsage(KeyPurposeId.id_kp_clientAuth)
        )
        val cert = JcaX509CertificateConverter().getCertificate(
            builder.build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
        )
        cert.checkValidity()
        cert.verify(pair.public)
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        ks.setKeyEntry(ALIAS, pair.private, password, arrayOf(cert))
        ByteArrayOutputStream().use { out ->
            ks.store(out, password)
            file.writeBytes(out.toByteArray())
        }
        return TvClientIdentity(ks, password, cert)
    }

    companion object { const val ALIAS = "jvc-remote-client" }
}
