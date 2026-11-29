package io.github.markotranda.whitenoise

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import io.github.markotranda.whitenoise.dsp.NoiseType

/** Plain platform Views: type buttons, play/pause, stop, wake-lock toggle and the event log. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var playButton: Button
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private val typeButtons = mutableMapOf<NoiseType, Button>()
    private var selected = NoiseType.PINK

    private val logListener: (String) -> Unit = { line -> runOnUiThread { appendLine(line); refresh() } }
    private val stateListener: () -> Unit = { runOnUiThread { refresh() } }

    private val fg = Color.rgb(0xd8, 0xe2, 0xf2)
    private val dim = Color.rgb(0x9f, 0xb8, 0xe0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = PlaybackService.savedType(this)
        val pad = dp(12)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(0x10, 0x18, 0x2a))
            setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left + pad, b.top + pad, b.right + pad, b.bottom + pad)
                WindowInsets.CONSUMED
            }
        }
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        root.addView(text("White Noise spike $version\n$packageName", 13f, dim))
        status = text("", 15f, fg)
        root.addView(status)

        val types = row()
        NoiseType.entries.forEach { t ->
            val b = button(PlaybackService.typeLabel(t)) { pickType(t) }
            typeButtons[t] = b
            types.addView(b, weighted())
        }
        root.addView(types)

        val controls = row()
        playButton = button("Play") { onPlayPause() }
        controls.addView(playButton, weighted())
        controls.addView(button("Stop") { send(PlaybackService.ACTION_STOP, onlyIfRunning = true) }, weighted())
        root.addView(controls)

        root.addView(Switch(this).apply {
            text = "Wake lock while playing (takes effect at next play)"
            setTextColor(fg)
            isChecked = PlaybackService.wakeLockEnabled(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                getSharedPreferences(SpikeApp.PREFS, MODE_PRIVATE).edit().putBoolean("wakeLock", on).apply()
                SpikeApp.log("wake lock toggle -> ${if (on) "on" else "off"}")
            }
        })

        logView = text("", 11f, fg).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true) }
        scroll = ScrollView(this).apply { addView(logView) }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val logRow = row()
        logRow.addView(button("Copy log") { copyLog() }, weighted())
        logRow.addView(button("Clear log") { clearLog() }, weighted())
        root.addView(logRow)
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        val lines = SpikeApp.events.lines() // before adding the listener, so no line shows twice
        logView.text = lines.takeLast(SHOWN_LINES).joinToString("\n")
        SpikeApp.events.addListener(logListener)
        PlaybackService.addListener(stateListener)
        scrollToEnd()
        refresh()
    }

    override fun onStop() {
        SpikeApp.events.removeListener(logListener)
        PlaybackService.removeListener(stateListener)
        super.onStop()
    }

    private fun onPlayPause() {
        if (PlaybackService.state == PlaybackService.State.PLAYING || PlaybackService.pausedByFocus) {
            send(PlaybackService.ACTION_PAUSE, onlyIfRunning = true)
            return
        }
        maybeAskNotificationPermission() // once, on the first play; playback doesn't wait (I-0001)
        send(PlaybackService.ACTION_PLAY)
    }

    private fun pickType(t: NoiseType) {
        selected = t
        PlaybackService.saveType(this, t)
        send(PlaybackService.ACTION_TYPE, onlyIfRunning = true)
        refresh()
    }

    private fun send(action: String, onlyIfRunning: Boolean = false) {
        if (onlyIfRunning && PlaybackService.state == PlaybackService.State.STOPPED) return
        try {
            startForegroundService(
                Intent(this, PlaybackService::class.java).setAction(action).putExtra(PlaybackService.EXTRA_TYPE, selected.name)
            )
        } catch (e: Exception) {
            SpikeApp.log("could not start service for $action: $e")
        }
    }

    private fun maybeAskNotificationPermission() {
        val prefs = getSharedPreferences(SpikeApp.PREFS, MODE_PRIVATE)
        if (PlaybackService.notificationsGranted(this) || prefs.getBoolean("askedNotif", false)) return
        prefs.edit().putBoolean("askedNotif", true).apply()
        SpikeApp.log("asking for notification permission")
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_NOTIF) return
        val result = when {
            grantResults.isEmpty() -> "dialog dismissed (not asked again; use App info > Notifications)"
            grantResults[0] == PackageManager.PERMISSION_GRANTED -> "granted by the user"
            else -> "denied by the user"
        }
        SpikeApp.log("notification permission $result")
        refresh()
    }

    private fun refresh() {
        val st = PlaybackService.state
        val notif = if (PlaybackService.notificationsGranted(this)) "granted" else "denied"
        val wl = if (PlaybackService.wakeLockEnabled(this)) "on" else "off"
        val stName = if (PlaybackService.pausedByFocus) "paused (call)" else st.name.lowercase()
        status.text = "State: $stName - ${PlaybackService.typeLabel(selected)} - underruns ${NoisePlayer.shownUnderruns}\n" +
            "Notifications: $notif - Wake lock: $wl"
        playButton.text = if (st == PlaybackService.State.PLAYING || PlaybackService.pausedByFocus) "Pause" else "Play"
        typeButtons.forEach { (t, b) -> b.alpha = if (t == selected) 1f else 0.55f }
    }

    private fun appendLine(line: String) {
        if (logView.text.isNotEmpty()) logView.append("\n")
        logView.append(line)
        scrollToEnd()
    }

    private fun scrollToEnd() = scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

    private fun copyLog() {
        val text = SpikeApp.events.text()
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("White Noise spike log", text))
        Toast.makeText(this, "Log copied (${text.lines().size} lines)", Toast.LENGTH_SHORT).show()
    }

    private fun clearLog() {
        SpikeApp.events.clear()
        logView.text = ""
        SpikeApp.log("log cleared")
    }

    private fun text(s: String, size: Float, color: Int) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4))
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { onClick() }
    }

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val REQ_NOTIF = 1
        const val SHOWN_LINES = 1000
    }
}
