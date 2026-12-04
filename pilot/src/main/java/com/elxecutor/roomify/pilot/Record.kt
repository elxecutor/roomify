package com.elxecutor.roomify.pilot

import org.json.JSONObject
import java.util.Locale

internal data class Record(
    val matric: String,
    val classId: String,
    val deviceId: String,
    val timestamp: Long,
) {
    fun json(): String = JSONObject().put("matric", matric).put("classId", classId)
        .put("deviceId", deviceId).put("timestamp", timestamp).toString()

    companion object {
        private val matricPattern = Regex("^[A-Z]{2,10}/[0-9]{4}/[0-9]{3,10}$")
        private val classPattern = Regex("^[A-Z0-9_-]{1,24}$")
        fun matric(value: String) = value.trim().uppercase(Locale.ROOT)
        fun classId(value: String) = value.trim().uppercase(Locale.ROOT)
        fun validMatric(value: String) = matricPattern.matches(value)
        fun validClass(value: String) = classPattern.matches(value)
        fun parse(value: String): Record? = try {
            val json = JSONObject(value)
            require(json.keys().asSequence().toSet() == setOf("matric", "classId", "deviceId", "timestamp"))
            val result = Record(json.getString("matric"), json.getString("classId"),
                json.getString("deviceId"), json.getLong("timestamp"))
            result.takeIf {
                validMatric(it.matric) && validClass(it.classId) &&
                    it.deviceId.matches(Regex("^[0-9a-f]{32}$")) &&
                    it.timestamp > 0
            }
        } catch (_: Exception) { null }
    }
}
