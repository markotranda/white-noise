package io.github.markotranda.whitenoise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.text.SimpleDateFormat
import java.util.Locale

class EventLogTest {
    @get:Rule val tmp = TemporaryFolder()

    private val t0 = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).parse("2026-11-29 23:05:07.042")!!.time

    @Test fun formatsLineWithLocalTimestamp() {
        val log = EventLog(tmp.newFile("log.txt"), clock = { t0 })
        log.add("playback start")
        assertEquals(listOf("2026-11-29 23:05:07.042  playback start"), log.lines())
    }

    @Test fun persistsAcrossInstances() {
        val f = tmp.newFile("log.txt")
        EventLog(f, clock = { t0 }).apply { add("a"); add("b") }
        val again = EventLog(f, clock = { t0 })
        assertEquals(2, again.lines().size)
        assertTrue(again.lines()[1].endsWith("  b"))
        assertTrue(again.text().contains("  a"))
    }

    @Test fun trimKeepsLastLines() {
        val f = tmp.newFile("log.txt")
        val log = EventLog(f, clock = { t0 }, maxLines = 3)
        (1..5).forEach { log.add("e$it") }
        log.trim()
        assertEquals(listOf("e3", "e4", "e5"), log.lines().map { it.substringAfter("  ") })
        assertEquals(3, EventLog(f, clock = { t0 }).lines().size)
    }

    @Test fun clearEmptiesTheFile() {
        val f = tmp.newFile("log.txt")
        val log = EventLog(f, clock = { t0 })
        log.add("x"); log.clear()
        assertEquals(emptyList<String>(), log.lines())
        assertEquals(emptyList<String>(), EventLog(f, clock = { t0 }).lines())
    }

    @Test fun listenersGetTheFormattedLine() {
        val log = EventLog(tmp.newFile("log.txt"), clock = { t0 })
        val seen = mutableListOf<String>()
        val l: (String) -> Unit = { seen += it }
        log.addListener(l)
        log.add("hello")
        log.removeListener(l)
        log.add("ignored")
        assertEquals(listOf("2026-11-29 23:05:07.042  hello"), seen)
    }

    @Test fun missingFileIsEmpty() {
        val log = EventLog(java.io.File(tmp.root, "none/log.txt"), clock = { t0 })
        assertEquals(emptyList<String>(), log.lines())
        log.add("first")
        assertEquals(1, log.lines().size)
    }
}
