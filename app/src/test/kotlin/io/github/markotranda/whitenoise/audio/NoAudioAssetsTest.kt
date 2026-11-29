package io.github.markotranda.whitenoise.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** F-0001.4: the noise is generated; the app ships no audio sample files. */
class NoAudioAssetsTest {

    companion object {
        val AUDIO_EXTENSIONS = setOf(
            "wav", "mp3", "ogg", "oga", "opus", "flac", "m4a", "aac", "amr", "awb", "mid", "midi",
            "xmf", "mxmf", "rtttl", "rtx", "ota", "imy", "3gp", "mp4", "mkv", "webm",
        )

        fun hasAudioExtension(name: String): Boolean =
            name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

        private fun ByteArray.startsWithAscii(at: Int, s: String): Boolean =
            size >= at + s.length && s.indices.all { this[at + it] == s[it].code.toByte() }

        /** True if [head] (the first bytes of a file) starts with a known audio container signature. */
        fun hasAudioSignature(head: ByteArray): Boolean =
            (head.startsWithAscii(0, "RIFF") && head.startsWithAscii(8, "WAVE")) ||
                head.startsWithAscii(0, "ID3") ||
                head.startsWithAscii(0, "OggS") ||
                head.startsWithAscii(0, "fLaC") ||
                head.startsWithAscii(0, "MThd") ||
                head.startsWithAscii(4, "ftyp")

        /** [relPath] is relative to a source set directory, '/'-separated. */
        fun isInAudioDir(relPath: String): Boolean {
            val dirs = relPath.split('/').dropLast(1)
            return "assets" in dirs ||
                dirs.zipWithNext().any { (parent, child) -> parent == "res" && child.startsWith("raw") }
        }

        fun isAudio(relPath: String, head: ByteArray): Boolean =
            hasAudioExtension(relPath.substringAfterLast('/')) ||
                (isInAudioDir(relPath) && hasAudioSignature(head))

        private fun readHead(f: File): ByteArray = f.inputStream().use { input ->
            val buf = ByteArray(12)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        }
    }

    private fun srcDir(): File {
        val candidates = listOf(File("src"), File("app/src"))
        return candidates.firstOrNull { File(it, "main").isDirectory }
            ?: throw AssertionError("no source directory found: tried ${candidates.map { it.absolutePath }} " +
                "(working directory ${File("").absolutePath})")
    }

    @Test
    fun `F-0001_4 no audio files in any non-test source set, res raw or assets`() {
        val src = srcDir()
        val sourceSets = src.listFiles { f -> f.isDirectory && f.name != "test" && f.name != "androidTest" }
            .orEmpty()
        assertTrue("no source sets under ${src.absolutePath}", sourceSets.any { it.name == "main" })
        val offenders = mutableListOf<String>()
        var checked = 0
        for (set in sourceSets) {
            set.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(set).invariantSeparatorsPath
                checked++
                if (isAudio(rel, readHead(f))) offenders += "${set.name}/$rel"
            }
        }
        println("checked $checked files in ${sourceSets.map { it.name }}")
        assertTrue("audio files found (F-0001.4):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `F-0001_4 detector self-test - WAV and other audio headers and extensions are detected, PNG is not`() {
        val wav = "RIFF".toByteArray() + byteArrayOf(0x24, 0, 0, 0) + "WAVEfmt ".toByteArray()
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
            0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        val mp4 = byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray()
        assertTrue(hasAudioSignature(wav))
        assertTrue(hasAudioSignature("ID3\u0004\u0000".toByteArray()))
        assertTrue(hasAudioSignature("OggS\u0000".toByteArray()))
        assertTrue(hasAudioSignature("fLaC".toByteArray()))
        assertTrue(hasAudioSignature("MThd\u0000\u0000\u0000\u0006".toByteArray()))
        assertTrue(hasAudioSignature(mp4))
        assertFalse(hasAudioSignature(png))
        assertFalse(hasAudioSignature("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()))
        assertFalse(hasAudioSignature(ByteArray(0)))

        assertTrue(hasAudioExtension("rain.WAV"))
        assertTrue(hasAudioExtension("x.Mp3"))
        assertTrue(hasAudioExtension("tone.3gp"))
        assertFalse(hasAudioExtension("icon.png"))
        assertFalse(hasAudioExtension("wav"))

        // Disguised audio is caught only where Android loads raw data from.
        assertTrue(isAudio("res/raw/noise.bin", wav))
        assertTrue(isAudio("res/raw-v26/noise", wav))
        assertTrue(isAudio("assets/sounds/noise.dat", wav))
        assertFalse(isAudio("res/raw/logo.bin", png))
        assertFalse(isAudio("res/drawable/noise.bin", wav))
        assertTrue(isAudio("res/drawable/noise.ogg", png))
    }
}
