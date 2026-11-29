package io.github.markotranda.whitenoise

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.BatteryManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Owns the event log. Log calls go through one background thread, never the caller's (audio) thread. */
class SpikeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        events = EventLog(File(filesDir, "events.log"))
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Synchronous on purpose: the process is about to die.
            events.add("CRASH in thread ${t.name}: $e @ ${e.stackTrace.take(4).joinToString(" < ")}")
            previous?.uncaughtException(t, e)
        }
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        executor.execute {
            events.trim()
            events.add("process start: pid ${android.os.Process.myPid()}, $packageName $version, battery ${batteryPercent(this)}%")
            logExitReasons()
        }
    }

    /** Exit reasons the platform recorded for earlier processes, only those not logged before. */
    private fun logExitReasons() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val lastSeen = prefs.getLong("lastExitTs", 0L)
        val infos = runCatching {
            getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(packageName, 0, 16)
        }.getOrElse { events.add("exit reasons unavailable: $it"); return }
        val fresh = infos.filter { it.timestamp > lastSeen }.sortedBy { it.timestamp }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        for (i in fresh) {
            events.add(
                "previous process ended at ${fmt.format(Date(i.timestamp))}: reason ${reasonName(i.reason)}, " +
                    "importance ${importanceName(i.importance)}, status ${i.status}, " +
                    "pss ${i.pss / 1024} MB, description '${i.description ?: ""}'"
            )
        }
        if (fresh.isNotEmpty()) prefs.edit().putLong("lastExitTs", fresh.last().timestamp).apply()
    }

    companion object {
        const val PREFS = "spike"
        lateinit var events: EventLog
            private set
        private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "eventlog") }

        fun log(message: String) {
            executor.execute { events.add(message) }
        }

        fun batteryPercent(ctx: Context): Int =
            ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

        fun reasonName(r: Int): String = when (r) {
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_OTHER -> "OTHER"
            ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
            ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
            else -> "UNKNOWN($r)"
        }

        fun importanceName(i: Int): String = when (i) {
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "FOREGROUND"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FOREGROUND_SERVICE"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "VISIBLE"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "PERCEPTIBLE"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "SERVICE"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "CACHED"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE -> "GONE"
            else -> "$i"
        }
    }
}
