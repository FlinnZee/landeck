package com.tknirmal.landeck.core

import android.util.Base64
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Trust, LanDeck style. Each PC runs its own little CA. While pairing we accept whatever
 * certificate the PC presents (and remember it); the pairing reply hands us the CA, and from then
 * on that one CA is the only thing this PC's connections trust. No system CAs, no warnings.
 */
object Tls {
    private val factory = CertificateFactory.getInstance("X.509")

    val base: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun cert(b64: String): X509Certificate =
        factory.generateCertificate(ByteArrayInputStream(Base64.decode(b64, Base64.DEFAULT))) as X509Certificate

    fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02X".format(it) }

    /** "4F2A-91C0": the short form the PC shows next to its pairing code. */
    fun securityCode(fp: String): String = fp.take(8).uppercase().let { if (it.length == 8) "${it.take(4)}-${it.drop(4)}" else it }

    fun pinned(caB64: String): X509TrustManager {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("landeck-ca", cert(caB64))
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Accepts any server certificate but keeps it, so the CA from the pairing reply can be checked against it. */
    class FirstContact : X509TrustManager {
        @Volatile var seen: Array<X509Certificate>? = null
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            seen = chain?.map { it }?.toTypedArray()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    fun client(tm: X509TrustManager, from: OkHttpClient = base): OkHttpClient {
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        return from.newBuilder()
            .sslSocketFactory(ssl.socketFactory, tm)
            // The trust anchor is this PC's private, name-constrained CA, and we dial it by IP,
            // so the chain is what proves identity. The host name check adds nothing here.
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    /** Did the certificate we saw during pairing really come from the CA the PC gave us? */
    fun signedBy(leaf: X509Certificate?, caB64: String): Boolean = runCatching {
        val ca = cert(caB64)
        leaf != null && (leaf.encoded.contentEquals(ca.encoded) || run { leaf.verify(ca.publicKey); true })
    }.getOrDefault(false)
}
