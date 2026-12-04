package com.elxecutor.roomify

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Process-local diagnostic history. It is not attendance storage. */
object SessionLog {
    private const val MAX_ENTRIES = 300
    private val entries = ArrayDeque<String>()

    @Synchronized fun add(message: String) {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        if (entries.size >= MAX_ENTRIES) entries.removeFirst()
        entries.addLast("$time  $message")
    }

    @Synchronized fun snapshot(): String = entries.joinToString("\n")

    @Synchronized fun latest(): String? = entries.lastOrNull()

    @Synchronized fun clear() = entries.clear()
}
