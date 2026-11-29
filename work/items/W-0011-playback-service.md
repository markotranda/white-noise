---
id: W-0011
title: Playback service with AudioTrack output, foreground media service, MediaSession notification, audio focus and wake lock
type: build
status: done
effort: high
priority: normal
sprint: sprint-0003
covers: [F-0001.1, F-0002.1, F-0003.1, F-0003.4, F-0003.5, F-0008.1, F-0008.2, F-0008.4, I-0001.1, I-0001.3, I-0001.5, NF-0001.2, NF-0003.3]
from_notes: []
depends_on: [W-0008, W-0009]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/playback/, app/src/main/AndroidManifest.xml, app/src/main/res/values/strings.xml, app/src/main/res/drawable/ic_notification.xml, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/, app/src/test/kotlin/io/github/markotranda/whitenoise/MainActivityTest.kt]
---

The playback core. Combine W-0008's generators and W-0009's level engine into continuous audio, in a foreground media service. Follow W-0001's findings (§2, §4) and the spike on local branch `proto/W-0003-noise-spike`.

## Requirements
- **Output:**
  - `AudioTrack` with `PERFORMANCE_MODE_POWER_SAVING`, float stereo at the native rate, about 1 s of buffer filled in 250 ms blocking writes, on a dedicated thread.
  - Allocation-free render loop: generators × level-engine gains, mixed for crossfades.
- **Playback state machine (F-0003):** paused or playing.
  - Play starts a fade-in.
  - Pause runs the 1 s pause fade, then stops the track and releases audio resources.
  - Play during the pause fade fades in from the current level.
  - Rapid commands always end consistent, and the state is exposed for the UI and the notification.
- **Commands** from the UI: play, pause, toggle, set type, set volume, set long fade-in.
- **Foreground service:** type `mediaPlayback`, started on play.
  - The platform `MediaSession` and a `Notification.MediaStyle` notification (I-0001) show the app name and noise type, with one play/pause action.
  - The notification can't be swiped away while playing; it stays in its paused state after a pause and can then be swiped away.
  - Tapping it opens `MainActivity`.
  - No timer text yet (M-0004).
- **Audio focus:** request `AUDIOFOCUS_GAIN` (`USAGE_MEDIA`) with `setWillPauseWhenDucked(true)` before starting.
  - If focus is refused, don't start, and report paused (F-0003 edge case, F-0003.5).
  - Abandon focus on pause.
  - Focus loss handling (calls, alarms, other apps, I-0002) is M-0004. For now, a permanent loss pauses, and transient losses are logged and ignored.
- **Wake lock:** a partial wake lock only while playing, released on pause (NF-0001.2). No screen wake lock (F-0008 behavior 3).
- **Output can't open (F-0001 edge case):**
  - don't start, stay or return to paused;
  - release focus;
  - show no new notification;
  - don't crash.
- **Permissions:** only `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS` and `WAKE_LOCK` (NF-0003.3). The no-network guard stays green.
- **Notification permission:** this item declares it. The first-play request is made by the UI (W-0012). Playback must work with it denied (I-0001.5).
- **State on reopen:** the service's state (playing, type) can be read by a newly started activity (F-0008.3 is checked in W-0012).

## Acceptance criteria
- Robolectric or JVM tests for the state machine:
  - play, then fade-in;
  - pause, then fade, then stop and release;
  - play during the pause fade;
  - 10 rapid toggles end consistent (F-0003.4);
  - focus refused means no start (F-0003.5);
  - an AudioTrack failure leaves it paused, with focus released and no crash;
  - the wake lock is held only while playing (NF-0001.2, logic part).
- The merged manifest has exactly the four permissions above (NF-0003.3).
- Manual checks at the review, on the S24 FE:
  - each type plays and is distinguishable (F-0001.1);
  - the selected type plays (F-0002.1);
  - play fades in (F-0003.1);
  - 30 min with the screen locked (F-0008.1);
  - swiping it away from recents keeps playing (F-0008.2);
  - the screen times out normally (F-0008.4);
  - the lock-screen control shows the type, and pauses and resumes with a fade-in (I-0001.1, I-0001.3);
  - with notifications denied, it still plays locked (I-0001.5).

## Plan

### Approach
Three layers, so that all the playback logic runs in plain JVM tests and the Android code stays thin:

1. **`PlaybackController`** (pure Kotlin, main thread only): the paused/playing state machine. It owns the app's `isPlaying` flag (never derived from `LevelEngine.State`, per N-0027), the current settings (type, volume, long fade-in), the current `LevelEngine` and the current `RenderLoop`. It reaches the platform only through small ports (audio focus, wake lock, foreground start, PCM sink factory, loop runner), which tests replace with fakes. Controller tests run the **real** `RenderLoop` on a fake sink, stepped synchronously by a fake runner, so the drain and the play-during-tail race are tested for real, not through a second copy of the loop.
2. **`RenderLoop`** (pure Kotlin, with a private `NoiseMixer` helper in the same file): one step = `engine.render(frames, gains)` first, then each *active* type's generator into a scratch buffer, multiplied by its per-frame gain and summed (allocation-free), then a blocking write to a `PcmSink`. It also decides when a paused output has drained.
3. **Android:** `AudioTrackSink` (+ its factory), `ThreadLoopRunner` (the render thread and the screen-state receiver), `AndroidAudioFocus`, `AndroidWakeLock`, `ServiceForegroundPort`, `PlaybackService` (the foreground anchor), `MediaSessionBridge` (the platform `MediaSession`, owned by the process singleton), `PlaybackNotifications`, and **`Playback`**, the process singleton that wires it all from `applicationContext` and hands the controller to the activity (W-0012) and to the service.

**"Active"** = `isPlaying || a loop is open` (playing, or the pause fade and its silent tail still draining). The wake lock and the foreground service both follow "active": acquired/started when play starts, released/left only when the loop has drained after a pause, or on a hard stop. Focus follows `isPlaying` (I-0002: released when the app becomes paused).

**Who calls `play()`, and the Android 15 focus rule.** From targetSdk 35, `requestAudioFocus` is refused unless the app is the top app or runs a foreground service. So:
- The activity (W-0012) calls the controller directly: it is the top app.
- Plays from outside the app always go through the service, which calls `startForeground` before it calls the controller: the notification's play/pause action is `PendingIntent.getForegroundService(ACTION_TOGGLE)`, and the session's `onPlay` calls `startForegroundService(ACTION_PLAY)` (allowed from a media-session callback) instead of `controller.play()`. The session's `onPause` calls `controller.pause()` directly.
- A play during the pause fade from outside the app also works, because the service stays in the foreground while active.

**Play** (`play()`, no-op while playing):
1. Request focus. Refused: stay paused, notify listeners (so a UI that flipped optimistically flips back), nothing else (F-0003.5). If a pause fade is running, it just continues.
2. If a loop is open: `loop.keepAlive { engine.play() }`, atomically with the loop's finish check, so the engine fades in from the current level (F-0003 behavior 4) and the loop stays. If the loop has already finished (its queue holds only silence), stop it via the runner and fall through.
3. Otherwise create `LevelEngine(sinks.sampleRate, NoiseType.entries.size, type.ordinal, volume, longFade)`, call `engine.play()` (so the first block isn't silence), create a sink. No sink (F-0001 edge case): abandon focus, stay paused, notify, and **don't** start the service, so no new notification appears. Otherwise build the `RenderLoop` and `runner.start` it.
4. `isPlaying = true`, acquire the wake lock, then `foreground.start()`. If that fails (a background-start restriction), hard stop.

**Pause** (no-op while paused): `isPlaying = false`, `engine.pause()` (1 s fade from the current level), abandon focus, notify. The service posts the paused notification (not ongoing) at once but stays in the foreground. When the loop reports `FINISHED`, the controller stops it via the runner (sink released, thread joined), releases the wake lock and tells its active-listeners; the service then calls `stopForeground(STOP_FOREGROUND_DETACH)` and `stopSelfResult(lastStartId)`, so the paused notification stays (I-0001).

**Hard stop** (`stopNow()`: loop failure, foreground start failure, a `FINISHED` while playing): `engine.stop()` (N-0027), stop the loop, abandon focus if playing, `isPlaying = false`, release the wake lock, notify listeners if `isPlaying` changed, tell active-listeners. A `FINISHED` while playing can't happen in W-0011; it is handled as a hard stop so M-0004 (calls, timer end) must decide deliberately.

**Stale callbacks are ignored:** loop ends are checked against the current loop (`loop === this.loop`); a `FAILED` from the current loop during a drain releases it without a listener call (state is already paused). Focus callbacks are tied to the request that produced them: the focus port builds a fresh `AudioFocusRequest` per `request()` and drops events from any request that is no longer current, so a queued `AUDIOFOCUS_LOSS` from before a pause can't pause the next play.

**Draining without `flush()`.** While the engine is stopped, every block is silence. The loop counts silent frames written, where a block counts as silent only if `engine.isStopped` was true **both before and after** rendering it (checked under the loop lock), and the count resets to 0 after any other block. Once the count reaches the sink's actual `capacityFrames` (`getBufferCapacityInFrames()`), the whole queue is silence: the loop marks itself finished and returns `FINISHED`. Releasing a track whose queue is silence can't click. `keepAlive` and the finish check share the loop lock, so a play during the tail is never lost. N-0027 said "`stop()`, not `flush()`"; the intent (never cut off the fade) is kept, without polling the play head.

**Lock scope and order.** The loop lock covers only the finish check, the silent-block bookkeeping and `keepAlive`; never `render` or the blocking `write`, so a play tap never waits on the render thread for more than a few microseconds. Order: loop lock, then the engine's monitor (`keepAlive` calls `engine.play()`; the finish check reads `engine.isStopped`). The render call takes only the engine's monitor.

**Latency (N-0027).** Commands are heard after whatever is already queued. The **deep** setting (the whole capacity, about 1 s, in 0.25 s writes, about 4 wakeups/s, W-0001 §2) is used only when the screen is off and the engine is steady. Otherwise the loop uses the **interactive** setting: effective buffer 0.2 s via `setBufferSizeInFrames`, 0.04 s writes. With the screen on, a pause tap starts the fade within about 0.25 s (F-0003.2) and slider moves follow within about 0.25 s (F-0007 behavior 4). Lowering the effective size never discards queued audio; later writes just wait. The screen state comes from `ACTION_SCREEN_ON`/`OFF`: the runner registers a receiver on the main thread (`RECEIVER_NOT_EXPORTED`; protected system broadcasts still arrive) when it starts a loop, seeds `interactive` from `PowerManager.isInteractive`, and unregisters it when it stops the loop.

**Output errors.** A negative `write()` fails the loop, except `ERROR_DEAD_OBJECT` (an audioserver restart, NF-0002): the loop releases the sink and creates a new one, unless it already did so within the last 60 s of written audio, in which case it fails. An exception on the render thread fails the loop. `FAILED` reaches the controller on the main thread, which hard-stops. The runner's `stop` sets a stop flag, unblocks a blocked write with `pause()` + `flush()` (only on a hard stop or on a finished loop whose queue is silence), joins the thread, then releases the sink: never while another thread is inside `write()`.

**Service.** `onStartCommand` always calls `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` first, from the controller's current state (so a start can never time out, and a cold start from the notification in a fresh process works: everything comes from `Playback.controller(applicationContext)`). It remembers the `startId`, then handles its action (`ACTION_TOGGLE` → `toggle()`, `ACTION_PLAY` → `play()`, none = "a play started"). Then, if the controller isn't active, it leaves the foreground (detach, `stopSelfResult(lastStartId)`). `stopSelfResult` with the latest start ID means a play-pause-play whose second start is still pending never stops the service under it. A `startForeground` exception makes the controller hard-stop. While running, it re-posts the notification only when `isPlaying` or `type` changes (not on volume drags), and leaves the foreground when an active-listener says the controller went inactive. Returns `START_NOT_STICKY`. `onDestroy` removes its listeners and doesn't touch playback.

**Notification** (`PlaybackNotifications.build`): channel "Playback" at `IMPORTANCE_LOW`; small icon `ic_notification`; content title the noise type ("Pink noise"; the header shows the app name); `MediaStyle` with the session token; one action, play/pause (`getForegroundService` with `ACTION_PAUSE` while playing and `ACTION_PLAY` while paused, so a stale or double tap can't do the opposite; `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`), in compact view; `setOngoing(isPlaying)`; content intent `getActivity` (`FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`) for `MainActivity` with `ACTION_MAIN` + `CATEGORY_LAUNCHER` and `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_RESET_TASK_IF_NEEDED`, so an existing task comes forward; delete intent `getBroadcast` (`FLAG_IMMUTABLE`) to `NotificationDismissedReceiver`. No timer text (M-0004). Updates go through `startForeground` (the service only re-posts while in the foreground); neither it nor the media-session notification needs `POST_NOTIFICATIONS` (I-0001.5). *(Build: the planned permission check was dropped, since `notify` is never called.)*

**Session** (`MediaSessionBridge`): `PlaybackState` actions only `ACTION_PLAY | ACTION_PAUSE | ACTION_PLAY_PAUSE`, state `STATE_PLAYING`/`STATE_PAUSED`; metadata title = the type label, artist = the app name; updated only when `isPlaying` or `type` changes. Active from each play start; **deactivated when the paused notification is swiped away** (the receiver calls `Playback.onNotificationDismissed()`), so a headset or car sending PLAY later can't start playback the user stopped (I-0002.2).

### Interface
Package `io.github.markotranda.whitenoise.playback`.

```kotlin
/** What the UI shows. isPlaying is the app's playing/paused state (F-0003), not the level state. */
data class PlayerState(val isPlaying: Boolean, val type: NoiseType, val volumePercent: Int, val longFadeIn: Boolean)
fun interface PlayerStateListener { fun onPlayerStateChanged(state: PlayerState) }

/** Process-wide entry point. Main thread only. */
object Playback {
    /** Created once, from context.applicationContext; initial type/volume/longFadeIn from SettingsStore.load(). */
    fun controller(context: Context): PlaybackController
    internal fun bridge(context: Context): MediaSessionBridge
    internal fun onNotificationDismissed()                       // deactivates the session if it exists
    internal fun install(controller: PlaybackController, bridge: MediaSessionBridge?)   // tests
    internal fun reset()                                          // tests
}

/**
 * Main thread only. Commands take effect at once; listeners are called synchronously.
 * The controller never writes settings: the caller (W-0012) saves type/volume/longFadeIn.
 * Its clamped volume is the source of truth.
 */
class PlaybackController internal constructor(
    initialType: NoiseType, initialVolumePercent: Int, initialLongFadeIn: Boolean,
    focus: AudioFocusPort, wakeLock: WakeLockPort, foreground: ForegroundPort,
    sinks: PcmSinkFactory, runner: LoopRunner,
) {
    val state: PlayerState
    fun addListener(listener: PlayerStateListener)      // not called on add; read `state` first
    fun removeListener(listener: PlayerStateListener)
    fun play(); fun pause(); fun toggle()
    fun setType(type: NoiseType)            // paused: the next play uses it; playing: 1 s crossfade; same type: no-op, no listener call
    fun setVolume(percent: Int)             // clamped to 1..100; unchanged value: no listener call
    fun setLongFadeIn(on: Boolean)          // applies from the next play (F-0004 behavior 4)
    internal val isActive: Boolean          // isPlaying || a loop is open
    internal fun addActiveListener(listener: () -> Unit)   // called when isActive turns false
    internal fun removeActiveListener(listener: () -> Unit)
    internal fun stopNow()                  // hard stop
}
```
`PlayerStateListener`s are called after every change of `state`, and also after a `play()` that didn't start (refused focus, no sink, foreground failure).

Ports (internal; tests fake them):
```kotlin
/** Focus events, main thread. W-0011 acts on onLoss only; M-0004 (I-0002) fills in the rest. */
internal interface FocusListener { fun onLoss(); fun onTransientLoss() {}; fun onDuck() {}; fun onGain() {} }
internal interface AudioFocusPort {
    /** AUDIOFOCUS_GAIN, USAGE_MEDIA, willPauseWhenDucked. True if granted. Events of a request no longer current are dropped. */
    fun request(listener: FocusListener): Boolean
    fun abandon()
}
internal interface WakeLockPort { val isHeld: Boolean; fun acquire(); fun release() }
internal fun interface ForegroundPort { /** startForegroundService(PlaybackService); false if refused. */ fun start(): Boolean }
internal interface PcmSink {
    val capacityFrames: Int                 // actual capacity
    fun setBufferFrames(frames: Int)
    /** Blocking write of interleaved stereo; frames written, or a negative AudioTrack error code. */
    fun write(data: FloatArray, frames: Int): Int
    fun play()
    fun release()
}
internal interface PcmSinkFactory {
    val sampleRate: Int                     // native output rate; 48 000 if unknown or outside NoiseGenerator's range
    fun create(): PcmSink?                  // null if the output can't be opened
}
/** Runs a loop on its own thread; onEnd (FINISHED or FAILED) runs on the main thread. stop: stops at once, joins, releases the sink; idempotent. */
internal interface LoopRunner {
    fun start(loop: RenderLoop, onEnd: (RenderLoop, RenderLoop.Step) -> Unit)
    fun stop(loop: RenderLoop)
}

internal class RenderLoop(engine: LevelEngine, sinks: PcmSinkFactory, firstSink: PcmSink) {
    enum class Step { CONTINUE, FINISHED, FAILED }
    @Volatile var interactive: Boolean      // screen on; default true
    val sink: PcmSink                       // current sink (changes after a dead-object re-create)
    val lastChunkFrames: Int                // frames in the last block written
    val isFinished: Boolean
    fun step(): Step                        // renders and writes one block; play() after the first good write to a sink
    fun keepAlive(action: () -> Unit): Boolean   // false (action not run) once finished
    companion object {
        const val DEEP_CHUNK_SECONDS = 0.25; const val INTERACTIVE_CHUNK_SECONDS = 0.04
        const val INTERACTIVE_BUFFER_SECONDS = 0.2; const val DEAD_OBJECT_WINDOW_SECONDS = 60.0
        const val ERROR_DEAD_OBJECT = -6     // AudioTrack.ERROR_DEAD_OBJECT
    }
}
```
`step()` in detail: (1) under the lock: finished → `FINISHED`; if `engine.isStopped` and silent frames ≥ `sink.capacityFrames` → mark finished, `FINISHED`; remember `stoppedBefore = engine.isStopped`. (2) Deep if `!interactive && engine.isSteady` (chunk 0.25 s × rate, buffer = capacity), else interactive (chunk 0.04 s, buffer 0.2 s); `setBufferFrames` only when the setting changes, and once on each new sink. (3) Render, write. Negative: dead object with no re-create in the last 60 s of written audio → release the sink, create a new one (null → `FAILED`); otherwise `FAILED`. (4) After the first good write to a sink, `play()` it. (5) Under the lock: if `stoppedBefore && engine.isStopped`, add the block to the silent count, else reset it to 0.

Android side:
- `PlaybackService : Service`: `ACTION_TOGGLE = "io.github.markotranda.whitenoise.action.TOGGLE"`, `ACTION_PLAY = "io.github.markotranda.whitenoise.action.PLAY"`, `NOTIFICATION_ID = 1`; `onBind` null; `START_NOT_STICKY`. Manifest: `exported="false"`, `foregroundServiceType="mediaPlayback"`.
- `NotificationDismissedReceiver : BroadcastReceiver`, manifest `exported="false"`.
- `PlaybackNotifications`: `CHANNEL_ID = "playback"`, `ensureChannel(context)`, `build(context, state, token): Notification`, `typeLabel(context, type)`.
- `MediaSessionBridge(context, controller, startPlay: () -> Unit)`: `val token`, `val isActive`, `deactivate()`; `startPlay` defaults to starting the service with `ACTION_PLAY`.
- Strings: `noise_white` "White noise", `noise_pink` "Pink noise", `noise_brown` "Brown noise", `channel_playback` "Playback", `action_play` "Play", `action_pause` "Pause".

### Files
- `playback/PlayerState.kt`, `playback/Ports.kt`, `playback/PlaybackController.kt`, `playback/RenderLoop.kt` (with the private mixer).
- `playback/AudioTrackOutput.kt`: `AudioTrackSink` + factory, `ThreadLoopRunner`.
- `playback/AndroidPorts.kt`: `AndroidAudioFocus`, `AndroidWakeLock` (`PARTIAL_WAKE_LOCK`, tag `whitenoise:playback`, not reference counted), `ServiceForegroundPort`.
- `playback/MediaSessionBridge.kt`, `playback/PlaybackNotifications.kt`, `playback/PlaybackService.kt` (with `NotificationDismissedReceiver`), `playback/Playback.kt` (singleton, `StoredNoiseType` to `NoiseType` mapping).
- `AndroidManifest.xml`: the four `<uses-permission>`, the `<service>`, the `<receiver>`; the "no uses-permission" comment updated.
- `res/values/strings.xml`, `res/drawable/ic_notification.xml` (white 24 dp vector).
- Tests in `app/src/test/.../playback/`: `FakePorts.kt`, `PlaybackControllerTest.kt`, `RenderLoopTest.kt`, `PlaybackServiceTest.kt`, `MediaSessionBridgeTest.kt`, `AndroidAudioFocusTest.kt`, `ManifestTest.kt`.

### Tests
JVM, `PlaybackControllerTest` (fakes; real `RenderLoop` on a fake sink; the fake runner steps loops on demand and delivers `FINISHED`/`FAILED` like the real one):
- play → focus requested, a sink created, engine fading in with gains rising from 0, wake lock held, foreground started, `isPlaying`, listener called (F-0003.1).
- pause → `isPlaying` false at once, focus abandoned, loop still open, wake lock still held, `isActive`; after stepping until `FINISHED` → loop stopped, sink released, wake lock released, active-listener called, `!isActive`.
- play during the pause fade → no new sink, focus re-requested, the first written block non-silent and quieter than full (fades from the current level).
- play during the silent tail (not yet finished) → same loop kept; play after `FINISHED` but before `onEnd` is delivered → old loop stopped, new sink created; the late `onEnd` is ignored.
- focus refused during the pause fade → stays paused, the fade continues, loop still draining.
- 10 rapid toggles (without steps, with steps between, and with finishes interleaved) → `isPlaying` matches the engine (fading in/playing iff playing), focus held iff playing, wake lock held iff active, at most one loop open (F-0003.4).
- focus refused from paused → no sink, no foreground, no wake lock, paused, listener called (F-0003.5).
- sink can't be created → focus abandoned, no foreground start, no wake lock, paused, no exception.
- loop `FAILED` while playing → paused, engine stopped, loop stopped, focus abandoned, wake lock released, no exception; `FAILED` during a drain → released, no listener call; stale `FAILED` from an old loop → ignored.
- `FINISHED` while playing (forced) → hard stop.
- foreground start fails → hard stop.
- focus `onLoss` → pause; `onLoss` from a listener of an earlier request (after pause and play again) → ignored (via the fake port's per-request listeners).
- wake lock: never held while fully paused; held from play until the loop is released (NF-0001.2 logic part).
- `setType`/`setVolume` (clamped)/`setLongFadeIn` update `state` and the engine (crossfade while playing; while paused the next play renders the new type; long fade gives a 60 s fade on the next play); unchanged values make no listener call.

JVM, `RenderLoopTest` (fake sink recording writes, `play()` and buffer-size calls):
- the first write comes before `play()`; `play()` once per sink.
- deep chunk and buffer = capacity when not interactive and steady; interactive chunk and 0.2 s buffer when interactive or during a fade; `setBufferFrames` only on change.
- after a pause, `FINISHED` only after ≥ capacity frames of silence, all of them zero; pause, drain partway, `keepAlive { play }`, pause again → `FINISHED` again needs a full capacity of new silence.
- after `FINISHED`, `keepAlive` returns false without running the action.
- write error → `FAILED`; dead object → new sink, continues; a second dead object soon after → `FAILED`; factory returning null → `FAILED`.
- mixer: with a steady engine, the output equals the selected type's generator (same seed) × the gain; peak ≤ 1 during a white-to-brown crossfade at 100 %; no allocation over 400 steps (ThreadMXBean, as in W-0008's test).

Robolectric (`@Config(sdk = [37])`; fake-port controller installed via `Playback.install`):
- `PlaybackServiceTest`: start while playing → foreground with a `MediaStyle` notification, title "Pink noise", ongoing, one action, content intent for `MainActivity`, immutable pending intents; pause → the notification not ongoing, still foreground until the loop finishes, then foreground stopped with the notification kept and the service stopped; a type change re-posts, a volume change doesn't; `ACTION_TOGGLE` toggles; start while paused with a refused focus → `startForeground` still called, then detached and stopped; play, pause, play before the second start command is delivered → the service stays in the foreground; cold start: `ACTION_TOGGLE` on a fresh service with nothing playing ends playing.
- `MediaSessionBridgeTest`: state, actions (only play, pause, play/pause), metadata; `onPause` pauses the controller; `onPlay` calls `startPlay`, not the controller; a volume change doesn't update the session; dismissal deactivates it, the next play activates it.
- `AndroidAudioFocusTest`: the request is `AUDIOFOCUS_GAIN`, `USAGE_MEDIA`, `willPauseWhenDucked`; granted/refused maps to true/false; `AUDIOFOCUS_LOSS` calls `onLoss`, transient losses don't; a loss for an abandoned request is dropped.
- `ManifestTest`: the requested permissions are exactly the four (NF-0003.3); `PlaybackService` declared, not exported, type `mediaPlayback`; the receiver not exported.

The manual checks in the acceptance criteria stay for the review, plus: pause, wait 3 s, resume from the lock screen.

### Decisions
- **Plays from outside the app go through the foreground service before focus is requested** (targetSdk 35+ focus rule). *Implementation choice.* Consequence: a lock-screen play that then fails (focus refused, output can't open) has already posted the notification; it stays in its paused state, which matches F-0001's "if one was already showing in its paused state, it stays", since such a play needs an existing session or notification.
- **Wake lock and foreground service follow "active"** (`isPlaying` or draining), so the fade finishes protected and a play during the fade from the lock screen still has a foreground service. They're released about 1–2 s after a pause tap; NF-0001.2's paused checks see nothing once drained. This also survives M-0004, where playing can continue with no output (call). *Convention* (W-0001 §4).
- **Focus** is abandoned at the pause tap and re-requested on a play during the fade (I-0002). *Convention.*
- **Screen-on interactive buffering** (0.2 s / 0.04 s writes while the screen is on or the engine isn't steady; W-0001's 1 s / 0.25 s when the screen is off and steady). Deviates from the item's "1 s in 250 ms writes" while the screen is on, to meet F-0003.2 and F-0007 behavior 4 (N-0027); battery matters with the screen off (NF-0001.1), where the W-0001 setting holds. Constants, cheap to tune. *Implementation choice*, raised in the result.
- **Drain by writing a capacity's worth of silence**, not `stop()` plus polling. *Implementation choice.*
- **A fresh `LevelEngine` per play from fully paused**, with the current settings; it keeps the engine's rate equal to the sink's. *Implementation choice.*
- **Native rate, 48 kHz fallback** when the property is missing or outside `NoiseGenerator`'s range. *Convention* (W-0001 §2).
- **Dead-object re-create** once per 60 s of audio: robustness against an audioserver restart in an all-night session (NF-0002, beyond `covers`, cheap). *Implementation choice.*
- **Settings:** `Playback.controller` reads the initial type, volume and long fade-in once; the controller never writes settings; W-0012 saves on each user change. *Convention* (W-0010: types are mapped where the app is wired up).
- **API shape:** a process singleton controller with plain listeners (no AndroidX, coroutines or binding; NF-0003.2). *Convention.*
- **Session owned by the singleton**, active from a play until the paused notification is dismissed (I-0002.2: a later headset/car PLAY can't start playback). *Implementation choice.*
- **Notification and session update only on `isPlaying`/`type` changes**, never per volume step. *Convention.*
- **`START_NOT_STICKY`**: after a kill nothing restarts (F-0005 edge case: nothing resumes on its own). **`stopSelfResult(lastStartId)`** avoids stopping under a pending foreground start. *Convention.*
- **Focus port shaped for M-0004** (`FocusListener` with loss, transient loss, duck, gain); only `onLoss` acts now. Transient losses are logged and ignored (item text). *Convention.*
- **Generator seeds:** every type uses `NoiseGenerator.DEFAULT_SEED` (changed in the build from `DEFAULT_SEED + ordinal`, because the mixer test pins the default seed). The types' streams aren't sample-aligned anyway (an inactive generator isn't advanced) and a crossfade lasts 1 s, so there's no audible correlation. *Convention.*
- **Build review changes:** the render thread releases its own sink when it exits (never while a write runs); the runner's `stop` aborts, joins for up to 1 s and leaves the release to the thread if it's still running; a stopping loop doesn't re-create its sink; short writes count only the frames written; the render thread catches `Throwable`, so it always reports an end; `NoiseType.toStored` was dropped (W-0012 adds what it needs). *Implementation choices.*
- **L-0002** (Lead Developer, implementation): the focus test's main-looper `pause()`/`unPause()` lines were wrong (`unPause()` always throws in Robolectric's paused looper mode) and were deleted by a fresh test writer; the code stays as it is.
- **Wake-lock lint:** `acquire()` without a timeout is intentional (all night with the timer off); suppressed with a comment. *Convention.*
- **Extension points for M-0004** (not built): a pause reason can later pick `STOP_FOREGROUND_REMOVE` (timer end) over detach; `PlayerState` can take timer and call-interrupted fields.

### Risks
- **Background starts on the S24 FE:** the session's `onPlay` → `startForegroundService` relies on the media-session exemption. Only the device shows it (I-0001.3). If refused, nothing plays and nothing crashes.
- **Interactive buffer:** a 0.2 s effective buffer on the power-saving (deep-buffer) path could underrun if the HAL period is long. The 10-minute screen-on listen would show it; the fix is a larger constant.
- **Pause with the screen off** (a headset button) still has about 1.25 s queued in the deep setting, so silence comes about 2 s after the press, against F-0003.2's "about 1 s". Accepted: the in-app button and the lock-screen control have the screen on.
- **A write failure after the service started** leaves the notification in its paused state (F-0001's "no notification" holds only for the open failure). Known limit.
- **Media controls with notifications denied** (Q-0005) are only checked on the device.
- Robolectric's shadows for `MediaSession` and foreground services may not cover everything at SDK 37; fall back to `sdk = [36]` for those tests if needed (W-0001 §5).

## Result

Branch `w/W-0011-playback-service` (4 commits, code only).

**What was built:** in `playback/`:
- **`PlaybackController`:** a pure-Kotlin state machine with the app's own `isPlaying` flag. Focus is held iff playing; the wake lock and the foreground service are held while active (playing, or a pause fade still draining).
- **`RenderLoop`:** the level engine renders first, then each active generator × its gain is mixed, allocation-free. The buffering is deep (1 s in 0.25 s writes) only with the screen off and a steady engine, and interactive (0.2 s, 0.04 s writes) otherwise. The drain writes a capacity's worth of silence instead of `flush()`. There is one dead-object re-create per 60 s.
- **Android side:**
  - `AudioTrackSink` (W-0001 §2 settings);
  - `ThreadLoopRunner` (`THREAD_PRIORITY_AUDIO`, screen receiver);
  - `AndroidAudioFocus` (a fresh request per play; stale events dropped);
  - `AndroidWakeLock` (partial);
  - `PlaybackService` (`startForeground` first on every start, detach plus `stopSelfResult(lastStartId)`, `START_NOT_STICKY`);
  - `MediaSessionBridge` (owned by the process; a lock-screen play goes through the service because of the targetSdk 35+ focus rule; deactivated when the paused notification is swiped away);
  - `PlaybackNotifications` (MediaStyle, one play/pause action, ongoing only while playing, opens `MainActivity`);
  - `NotificationDismissedReceiver`.
- **`Playback`:** the process singleton. W-0012's entry point is `Playback.controller(context)`, with `state`, `addListener` and the commands. The initial type, volume and long fade-in come from `SettingsStore`, and the controller never writes them back.
- **Manifest:** exactly `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS` and `WAKE_LOCK`, plus the service and the receiver. Strings and `ic_notification` were added too.

**Checks (all run):**
- `./gradlew testDebugUnitTest lint assembleDebug` passes: 178 tests (86 new), 2 slow ones skipped. Lint is clean with warnings as errors, and the compiler gives no warnings.
- **Red check:** a separate test writer wrote all 85 first-round tests against signature stubs, and all 85 failed.
- **Build review:** three fresh reviewers. Correctness and architecture approved. The tests reviewer asked for one must-fix test (a sink failure after a finished drain releases the wake lock), which was added, plus the fixes listed under Decisions.

**Deviations from the plan:**
- **L-0002:** a test bug (main-looper `unPause()`); the test writer removed the two lines.
- All generators use the default seed (the mixer test pins it).
- The notification action is play or pause by state, not toggle (`ACTION_TOGGLE` is still handled).
- The planned `POST_NOTIFICATIONS` check was dropped.
- `MainActivityTest.packageRequestsNoPermissions` became a no-network-permission check, because the app now declares four permissions. `ManifestTest` checks the exact set. This file is outside the planned `files`.

**Known limits (for the review):**
- A type change while paused, after the service has stopped, updates the session (the lock-screen control) but not the detached notification's title.
- There is no drain watchdog: if the output stopped accepting data during a pause fade, the wake lock and the foreground service would stay held.
- Untested in JVM tests: `ThreadLoopRunner`, `AudioTrackSink`, a `startForeground` exception in the service, the denied notification permission, and the notification action's play or pause by state (`ACTION_PAUSE`). `FakeLoopRunner.stop` releases the sink, while the real runner leaves that to the render thread; this makes no difference to what the controller tests check.
- With the screen off (a headset pause), silence comes about 2 s after the press, against F-0003.2's "about 1 s".
- Background starts from the lock screen, interactive-buffer underruns and Q-0005 can only be checked on the S24 FE. Manual check to add: pause, wait 3 s, resume from the lock screen.

## Merge note
Touched `MainActivityTest.kt` outside its planned `files` (the no-permissions assertion became no-network-permission; `ManifestTest` checks the exact set). Listed for the sprint review.
