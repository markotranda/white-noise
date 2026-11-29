package io.github.markotranda.whitenoise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class EventLogTest {
    @get:Rule val tmp = TemporaryFolder()

    private val utc: ZoneId = ZoneOffset.UTC
    private val t0 = LocalDateTime.of(2026, 11, 29, 23, 5, 7, 42_000_000).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun formatsLineWithLocalTimestamp() {
        val log = EventLog(tmp.newFile("log.txt"), clock = { t0 }, zone = utc)
        log.add("playback start")
        assertEquals(listOf("2026-11-29 23:05:07.042  playback start"), log.lines())
    }

    @Test fun persistsAcrossInstances() {
        val f = tmp.newFile("log.txt")
        EventLog(f, clock = { t0 }, zone = utc).apply { add("a"); add("b") }
        val again = EventLog(f, clock = { t0 }, zone = utc)
        assertEquals(2, again.lines().size)
        assertTrue(again.lines()[1].endsWith("  b"))
        assertTrue(again.text().contains("  a"))
    }

    @Test fun trimKeepsLastLines() {
        val f = tmp.newFile("log.txt")
        val log = EventLog(f, clock = { t0 }, zone = utc, maxLines = 3)
        (1..5).forEach { log.add("e$it") }
        log.trim()
        assertEquals(listOf("e3", "e4", "e5"), log.lines().map { it.substringAfter("  ") })
        assertEquals(3, EventLog(f, clock = { t0 }, zone = utc).lines().size)
    }

    @Test fun clearEmptiesTheFile() {
        val f = tmp.newFile("log.txt")
        val log = EventLog(f, clock = { t0 }, zone = utc)
        log.add("x"); log.clear()
        assertEquals(emptyList<String>(), log.lines())
        assertEquals(emptyList<String>(), EventLog(f, clock = { t0 }, zone = utc).lines())
    }

    @Test fun listenersGetTheFormattedLine() {
        val log = EventLog(tmp.newFile("log.txt"), clock = { t0 }, zone = utc)
        val seen = mutableListOf<String>()
        val l: (String) -> Unit = { seen += it }
        log.addListener(l)
        log.add("hello")
        log.removeListener(l)
        log.add("ignored")
        assertEquals(listOf("2026-11-29 23:05:07.042  hello"), seen)
    }

    @Test fun missingFileIsEmpty() {
        val log = EventLog(java.io.File(tmp.root, "none/log.txt"), clock = { t0 }, zone = utc)
        assertEquals(emptyList<String>(), log.lines())
        log.add("first")
        assertEquals(1, log.lines().size)
    }
}
