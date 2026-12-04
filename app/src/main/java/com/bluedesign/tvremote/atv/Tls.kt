package com.bluedesign.tvremote.atv

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

internal object Tls {
    fun connect(
        host: String,
        port: Int,
        identity: ClientIdentity,
        trust: X509TrustManager,
        timeoutMs: Int = 8000,
    ): SSLSocket {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(arrayOf(SingleKeyManager(identity)), arrayOf(trust), SecureRandom())
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(host, port), timeoutMs)
            plain.tcpNoDelay = true
            plain.soTimeout = timeoutMs
            val ssl = ctx.socketFactory.createSocket(plain, host, port, true) as SSLSocket
            ssl.useClientMode = true
            ssl.startHandshake()
            return ssl
        } catch (e: Exception) {
            runCatching { plain.close() }
            throw e
        }
    }

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
}

/** Presents our client certificate to the TV. */
private class SingleKeyManager(private val identity: ClientIdentity) : X509ExtendedKeyManager() {
    private val alias = "atvremote"
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = alias
    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = alias
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate)
    override fun getPrivateKey(alias: String?): PrivateKey = identity.privateKey
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
}

/**
 * TVs use self-signed certificates, so there is no CA to check against.
 * Instead the TV's certificate is remembered on first use (trust on first use) and
 * later connections are refused if it changes. Pass null to accept and record any certificate.
 */
internal class PinningTrustManager(private val expectedSha256: String?) : X509TrustManager {
    @Volatile
    var seenSha256: String? = null
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("TV sent no certificate")
        val fp = Tls.sha256Hex(leaf.encoded)
        seenSha256 = fp
        if (expectedSha256 != null && !expectedSha256.equals(fp, ignoreCase = true)) {
            throw CertificateException("TV certificate changed")
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client mode only")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
