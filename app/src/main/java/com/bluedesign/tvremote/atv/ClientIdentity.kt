package com.bluedesign.tvremote.atv

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The phone's identity towards the TV: an RSA key and a self-signed certificate.
 * The TV remembers this certificate when you pair, so it must stay the same afterwards.
 */
class ClientIdentity(val privateKey: PrivateKey, val certificate: X509Certificate) {

    companion object {
        private const val KEY_FILE = "atv_client.key"
        private const val CERT_FILE = "atv_client.crt"

        /** Loads the identity from [dir], creating it the first time. */
        @Synchronized
        fun loadOrCreate(dir: File, commonName: String = "atvremote"): ClientIdentity {
            val keyFile = File(dir, KEY_FILE)
            val certFile = File(dir, CERT_FILE)
            if (keyFile.exists() && certFile.exists()) {
                runCatching {
                    val key = KeyFactory.getInstance("RSA")
                        .generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                    val cert = CertificateFactory.getInstance("X.509")
                        .generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                    return ClientIdentity(key, cert)
                }
            }
            val identity = create(commonName)
            dir.mkdirs()
            keyFile.writeBytes(identity.privateKey.encoded)
            certFile.writeBytes(identity.certificate.encoded)
            return identity
        }

        /** Deletes the stored identity (forces pairing again with every TV). */
        fun reset(dir: File) {
            File(dir, KEY_FILE).delete()
            File(dir, CERT_FILE).delete()
        }

        fun create(commonName: String): ClientIdentity {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, SecureRandom())
            val pair = kpg.generateKeyPair()

            val sigAlg = Der.seq(Der.oid("1.2.840.113549.1.1.11"), Der.NULL) // sha256WithRSAEncryption
            val name = Der.seq(Der.set(Der.seq(Der.oid("2.5.4.3"), Der.utf8(commonName))))
            val now = System.currentTimeMillis()
            val notBefore = Date(now - 24L * 3600 * 1000)
            val notAfter = Date(now + 20L * 365 * 24 * 3600 * 1000)
            val serial = BigInteger(63, SecureRandom()).add(BigInteger.ONE)

            val basicConstraints = Der.seq(
                Der.oid("2.5.29.19"),
                Der.octet(Der.seq(Der.TRUE))
            )
            val tbs = Der.seq(
                Der.explicit(0, Der.integer(BigInteger.valueOf(2))), // v3
                Der.integer(serial),
                sigAlg,
                name,
                Der.seq(Der.time(notBefore), Der.time(notAfter)),
                name,
                pair.public.encoded, // SubjectPublicKeyInfo
                Der.explicit(3, Der.seq(basicConstraints))
            )
            val signer = Signature.getInstance("SHA256withRSA")
            signer.initSign(pair.private)
            signer.update(tbs)
            val certDer = Der.seq(tbs, sigAlg, Der.bitString(signer.sign()))

            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
            return ClientIdentity(pair.private, cert)
        }
    }
}

/** Minimal DER encoder, just enough for a self-signed X.509 certificate. */
internal object Der {
    val NULL = byteArrayOf(0x05, 0x00)
    val TRUE = byteArrayOf(0x01, 0x01, 0xFF.toByte())

    fun tlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> { out.write(0x81); out.write(len) }
            len <= 0xFFFF -> { out.write(0x82); out.write(len shr 8); out.write(len and 0xFF) }
            else -> { out.write(0x83); out.write(len shr 16); out.write((len shr 8) and 0xFF); out.write(len and 0xFF) }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun concat(items: Array<out ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return out.toByteArray()
    }

    fun seq(vararg items: ByteArray) = tlv(0x30, concat(items))
    fun set(vararg items: ByteArray) = tlv(0x31, concat(items))
    fun integer(v: BigInteger) = tlv(0x02, v.toByteArray())
    fun utf8(s: String) = tlv(0x0C, s.toByteArray(Charsets.UTF_8))
    fun octet(b: ByteArray) = tlv(0x04, b)
    fun bitString(b: ByteArray) = tlv(0x03, byteArrayOf(0) + b)
    fun explicit(tagNumber: Int, content: ByteArray) = tlv(0xA0 or tagNumber, content)

    fun oid(dotted: String): ByteArray {
        val parts = dotted.split('.').map { it.toLong() }
        val out = ByteArrayOutputStream()
        out.write((parts[0] * 40 + parts[1]).toInt())
        for (p in parts.drop(2)) {
            val stack = ArrayList<Int>()
            var v = p
            stack.add((v and 0x7F).toInt())
            v = v ushr 7
            while (v > 0) { stack.add(((v and 0x7F) or 0x80).toInt()); v = v ushr 7 }
            stack.reversed().forEach { out.write(it) }
        }
        return tlv(0x06, out.toByteArray())
    }

    /** UTCTime before 2050, GeneralizedTime from 2050 on (RFC 5280). */
    fun time(date: Date): ByteArray {
        val utc = TimeZone.getTimeZone("UTC")
        val year = java.util.Calendar.getInstance(utc).apply { time = date }.get(java.util.Calendar.YEAR)
        return if (year < 2050) {
            val f = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply { timeZone = utc }
            tlv(0x17, f.format(date).toByteArray(Charsets.US_ASCII))
        } else {
            val f = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = utc }
            tlv(0x18, f.format(date).toByteArray(Charsets.US_ASCII))
        }
    }
}
