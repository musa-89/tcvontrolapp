package com.bluedesign.tvremote.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import java.util.concurrent.Executors

/**
 * Sends Hisense remote codes through the phone's IR blaster (Redmi/Xiaomi phones have one).
 * Used for keys the Wi-Fi protocol can't send (Input, Settings, Menu) and for Power when the TV
 * is in deep standby and no longer answers on Wi-Fi. Point the top of the phone at the TV.
 */
class IrBlaster(context: Context) {
    private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ir").apply { isDaemon = true } }

    val available: Boolean = runCatching { ir?.hasIrEmitter() == true }.getOrDefault(false)

    /** Sends one key press; with [holdMs] it keeps "holding" the key like a finger on the real remote. */
    fun send(command: Int, holdMs: Int = 0) {
        val manager = ir ?: return
        if (!available) return
        val pattern = Nec.pattern(HisenseIr.ADDRESS, command, repeats = holdMs / Nec.FRAME_US.div(1000))
        worker.execute { runCatching { manager.transmit(Nec.CARRIER_HZ, pattern) } }
    }
}

/** Hisense Google TV remote (NEC protocol, address 0x04). */
object HisenseIr {
    const val ADDRESS = 0x04
    const val POWER = 0x08
    const val INPUT = 0x0B
    const val SETTINGS = 0xE4
    const val MENU = 0x43
}

/** NEC infrared timing, as an on/off pattern in microseconds for ConsumerIrManager. */
object Nec {
    const val CARRIER_HZ = 38_000
    const val FRAME_US = 108_000
    private const val BIT_ON = 560
    private const val ZERO_OFF = 560
    private const val ONE_OFF = 1690

    fun pattern(address: Int, command: Int, repeats: Int = 0): IntArray {
        val out = ArrayList<Int>()
        out += 9000; out += 4500
        val bytes = intArrayOf(address and 0xFF, address.inv() and 0xFF, command and 0xFF, command.inv() and 0xFF)
        for (b in bytes) {
            for (bit in 0 until 8) { // least significant bit first
                out += BIT_ON
                out += if ((b shr bit) and 1 == 1) ONE_OFF else ZERO_OFF
            }
        }
        out += BIT_ON
        var frameUsed = out.sum()
        repeat(repeats.coerceIn(0, 18)) { // stays under the 2 s limit of most IR drivers
            out += FRAME_US - frameUsed // gap until the next frame starts
            out += 9000; out += 2250; out += BIT_ON
            frameUsed = 9000 + 2250 + BIT_ON
        }
        return out.toIntArray()
    }
}
