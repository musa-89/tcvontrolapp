package com.bluedesign.tvremote.atv

import java.io.Closeable
import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

open class PairingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The code typed doesn't match the one on the TV. The session stays open, so the user can retry. */
class WrongCodeException : PairingException("That code doesn't match the one on the TV. Check it and try again.")

/**
 * Pairing with an Android TV / Google TV (port 6467, "Polo" protocol).
 *
 * 1. [start] connects and asks the TV to show a 6-character code.
 * 2. [submitCode] sends the code the user typed. When it returns, the TV trusts this phone.
 *
 * Both calls block, so run them off the main thread.
 */
class PairingSession(
    private val host: String,
    private val identity: ClientIdentity,
    private val clientName: String,
    private val port: Int = DEFAULT_PORT,
) : Closeable {

    private var socket: SSLSocket? = null
    private var serverKey: RSAPublicKey? = null

    fun start() {
        val s = Tls.connect(host, port, identity, PinningTrustManager(null), TIMEOUT_MS)
        socket = s
        serverKey = s.session.peerCertificates.first().publicKey as? RSAPublicKey
            ?: throw PairingException("The TV uses an unsupported key type")

        send { message(F_PAIRING_REQUEST) { string(1, SERVICE_NAME); string(2, clientName) } }
        expect(F_PAIRING_REQUEST_ACK)

        send {
            message(F_OPTIONS) {
                message(1) { int(1, ENCODING_HEXADECIMAL); int(2, CODE_LENGTH) } // input_encodings
                int(3, ROLE_INPUT) // preferred_role
            }
        }
        expect(F_OPTIONS)

        send {
            message(F_CONFIGURATION) {
                message(1) { int(1, ENCODING_HEXADECIMAL); int(2, CODE_LENGTH) }
                int(2, ROLE_INPUT)
            }
        }
        expect(F_CONFIGURATION_ACK) // the TV now shows the code
    }

    fun submitCode(rawCode: String) {
        val code = rawCode.trim().uppercase()
        if (!CODE_REGEX.matches(code)) {
            throw PairingException("The code has 6 characters, using 0-9 and A-F.")
        }
        val server = serverKey ?: throw PairingException("Pairing has not started")
        val client = identity.certificate.publicKey as RSAPublicKey
        val secret = computeSecret(client, server, code)
        if ((secret[0].toInt() and 0xFF) != code.substring(0, 2).toInt(16)) throw WrongCodeException()

        send { message(F_SECRET) { bytes(1, secret) } }
        expect(F_SECRET_ACK)
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun send(build: ProtoWriter.() -> Unit) {
        val s = socket ?: throw PairingException("Not connected")
        val msg = ProtoWriter().int(1, PROTOCOL_VERSION).int(2, STATUS_OK).apply(build).toByteArray()
        Framing.write(s.outputStream, msg)
    }

    private fun expect(field: Int): ProtoMessage {
        val s = socket ?: throw PairingException("Not connected")
        val reply = try {
            ProtoMessage.parse(Framing.read(s.inputStream))
        } catch (e: java.net.SocketTimeoutException) {
            throw PairingException("The TV didn't answer in time.", e)
        } catch (e: java.io.IOException) {
            throw PairingException("The TV closed the pairing connection. Start again.", e)
        }
        when (val status = reply.int(2)) {
            STATUS_OK -> Unit
            STATUS_BAD_SECRET -> throw WrongCodeException()
            STATUS_BAD_CONFIGURATION -> throw PairingException("The TV rejected the pairing settings.")
            else -> throw PairingException("The TV refused pairing (status $status).")
        }
        if (!reply.has(field)) throw PairingException("Unexpected reply from the TV.")
        return reply
    }

    companion object {
        const val DEFAULT_PORT = 6467
        private const val TIMEOUT_MS = 10_000
        private const val SERVICE_NAME = "atvremote"
        private const val PROTOCOL_VERSION = 2
        private const val STATUS_OK = 200
        private const val STATUS_BAD_CONFIGURATION = 401
        private const val STATUS_BAD_SECRET = 402
        private const val ENCODING_HEXADECIMAL = 3
        private const val ROLE_INPUT = 1
        private const val CODE_LENGTH = 6
        private val CODE_REGEX = Regex("^[0-9A-F]{6}$")

        // OuterMessage field numbers (polo.proto)
        private const val F_PAIRING_REQUEST = 10
        private const val F_PAIRING_REQUEST_ACK = 11
        private const val F_OPTIONS = 20
        private const val F_CONFIGURATION = 30
        private const val F_CONFIGURATION_ACK = 31
        private const val F_SECRET = 40
        private const val F_SECRET_ACK = 41

        /** SHA-256(client modulus, client exponent, server modulus, server exponent, last 4 code chars as bytes). */
        fun computeSecret(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(unsigned(client.modulus))
            md.update(unsigned(client.publicExponent))
            md.update(unsigned(server.modulus))
            md.update(unsigned(server.publicExponent))
            md.update(hexToBytes(code.substring(2)))
            return md.digest()
        }

        private fun unsigned(v: BigInteger): ByteArray {
            val b = v.toByteArray()
            var i = 0
            while (i < b.size - 1 && b[i] == 0.toByte()) i++
            return b.copyOfRange(i, b.size)
        }

        private fun hexToBytes(hex: String): ByteArray =
            ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
