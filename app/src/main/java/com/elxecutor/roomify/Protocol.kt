package com.elxecutor.roomify

import android.os.ParcelUuid
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The 21-byte Roomify record: ID, timestamp, latitude, longitude, hop, TOTP hash. */
object Protocol {
    const val PACKET_SIZE = 21
    private const val TIME_STEP_SECONDS = 30L

    // These Bluetooth-base UUIDs are compactly encoded as 16-bit service-data UUIDs by Android.
    val ATTENDANCE_UUID: ParcelUuid = ParcelUuid.fromString("0000ff00-0000-1000-8000-00805f9b34fb")
    val RANK_UUID: ParcelUuid = ParcelUuid.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
    val RECEIPT_UUID: ParcelUuid = ParcelUuid.fromString("0000ff02-0000-1000-8000-00805f9b34fb")

    // Prototype shared class secret. QR provisioning replaces this before real deployment.
    private val testSecret = "roomify-prototype-key".toByteArray()

    enum class Kind(val uuid: ParcelUuid) {
        ATTENDANCE(ATTENDANCE_UUID), RANK(RANK_UUID), RECEIPT(RECEIPT_UUID)
    }

    data class Packet(
        val studentId: Int,
        val timestamp: Int,
        val latitudeE5: Int,
        val longitudeE5: Int,
        val hopScore: Int,
    )

    fun create(studentId: Int, latitudeE5: Int = 0, longitudeE5: Int = 0, hopScore: Int = 0): Packet =
        Packet(studentId, (System.currentTimeMillis() / 1000).toInt(), latitudeE5, longitudeE5, hopScore)

    fun encode(packet: Packet): ByteArray {
        val body = ByteBuffer.allocate(17)
            .putInt(packet.studentId)
            .putInt(packet.timestamp)
            .putInt(packet.latitudeE5)
            .putInt(packet.longitudeE5)
            .put(packet.hopScore.toByte())
            .array()
        return body + totpHash(packet.timestamp)
    }

    fun decode(bytes: ByteArray): Packet? {
        if (bytes.size != PACKET_SIZE) return null
        val body = bytes.copyOfRange(0, 17)
        val input = ByteBuffer.wrap(body)
        val packet = Packet(input.int, input.int, input.int, input.int, input.get().toInt() and 0xff)
        val receivedTag = bytes.copyOfRange(17, PACKET_SIZE)
        if (!receivedTag.contentEquals(totpHash(packet.timestamp))) return null
        val age = kotlin.math.abs((System.currentTimeMillis() / 1000) - packet.timestamp.toLong())
        return packet.takeIf { age <= TIME_STEP_SECONDS }
    }

    private fun totpHash(timestamp: Int): ByteArray {
        val counter = timestamp.toLong() / TIME_STEP_SECONDS
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(testSecret, "HmacSHA1"))
        val digest = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val offset = digest.last().toInt() and 0x0f
        return digest.copyOfRange(offset, offset + 4)
    }
}
