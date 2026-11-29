package io.github.markotranda.whitenoise

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Append-only, timestamped text log in one file. Every line is flushed at once, so the log
 * survives the screen going off, the activity closing and the process being killed.
 * Pure Kotlin (no Android imports). Synchronous: callers on the audio thread go through an executor.
 */
class EventLog(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    zone: ZoneId = ZoneId.systemDefault(),
    private val maxLines: Int = 3000,
) {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(zone)
    private val listeners = mutableListOf<(String) -> Unit>()

    @Synchronized
    fun add(message: String) {
        val line = "${fmt.format(Instant.ofEpochMilli(clock()))}  $message"
        try {
            file.parentFile?.mkdirs()
            file.appendText(line + "\n")
        } catch (_: Exception) {
            // never throw from logging
        }
        listeners.toList().forEach { runCatching { it(line) } }
    }

    @Synchronized
    fun lines(): List<String> = try {
        if (file.exists()) file.readLines().filter { it.isNotEmpty() } else emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    fun text(): String = lines().joinToString("\n")

    @Synchronized
    fun clear() {
        runCatching { file.parentFile?.mkdirs(); file.writeText("") }
    }

    @Synchronized
    fun trim() {
        val all = lines()
        if (all.size <= maxLines) return
        runCatching { file.writeText(all.takeLast(maxLines).joinToString("\n", postfix = "\n")) }
    }

    @Synchronized
    fun addListener(l: (String) -> Unit) { listeners += l }

    @Synchronized
    fun removeListener(l: (String) -> Unit) { listeners -= l }
}
