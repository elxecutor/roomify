package roomify

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val SERVICE_ID = "b08f0003-8dd2-4b2a-983c-cdcb39e61a00"
internal const val DATA_ID = "b08f0004-8dd2-4b2a-983c-cdcb39e61a00"
internal const val MAX_RECORD_BYTES = 1024

@Serializable
internal data class CheckIn(val matric: String, val classId: String, val deviceId: String, val timestamp: Long) {
    fun encode(): ByteArray = Json.encodeToString(serializer(), this).encodeToByteArray()

    companion object {
        val matricFormat = Regex("[A-Z]{2,10}/[0-9]{4}/[0-9]{3,10}")
        val classFormat = Regex("[A-Z0-9_-]{1,24}")
        private val deviceFormat = Regex("[0-9a-f]{32}")

        fun decode(bytes: ByteArray): CheckIn? = runCatching {
            Json.decodeFromString(serializer(), bytes.decodeToString(throwOnInvalidSequence = true))
        }.getOrNull()?.takeIf {
            matricFormat.matches(it.matric) && classFormat.matches(it.classId) &&
                deviceFormat.matches(it.deviceId) && it.timestamp > 0
        }
    }
}
