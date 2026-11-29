---
id: W-0012
title: Main screen with type picker, play button, static timer, volume slider and fade-in toggle, wired to playback and settings
type: build
status: done
effort: medium
priority: normal
sprint: sprint-0003
covers: [S-0001.1, S-0001.2, S-0001.3, S-0001.4, S-0001.5, S-0001.7, F-0007.1, F-0007.3, F-0008.3, F-0013.1, NF-0001.3, NF-0007.1]
from_notes: []
depends_on: [W-0010, W-0011]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/ui/, app/src/main/kotlin/io/github/markotranda/whitenoise/playback/Playback.kt, app/src/main/res/layout/, app/src/main/res/values/, app/src/main/res/color/, app/src/main/res/drawable/, app/src/test/kotlin/io/github/markotranda/whitenoise/MainActivityTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/ui/, app/src/androidTest/]
---

The real S-0001 screen, in platform Views, replacing the empty skeleton screen. It's wired to the playback service (W-0011) and the settings store (W-0010).

## Requirements
- **Controls, top to bottom:**
  - **Type picker:** white, pink and brown, with the selected one clearly marked.
  - **Play/pause button:** big and round, centered, with a play or pause icon.
  - **Timer display:** shows a static "Off" for now. It's non-interactive; the timer comes in M-0004.
  - **Volume slider:** 1–100%, can't go below 1.
  - **Fade-in toggle:** a labeled switch, "1-minute fade-in".
- **Look (S-0001):**
  - near-black navy background and soft blues; no element above 75% HSL lightness, including text (set text colours explicitly, because `Theme.Material` defaults to white);
  - rounded shapes;
  - no animations while playing;
  - always dark, portrait, edge-to-edge.
- **Behavior:**
  - The controls reflect and drive the service: type, volume, toggle, play/pause.
  - The button always reflects the actual state, including pauses from the notification.
  - Settings load at start and save on every change (F-0013).
  - Reopening while playing shows the pause icon and the current type (F-0008.3; time left comes in M-0004).
- **Notification permission:** asked once on the first play, without delaying playback (I-0001 errors).
- **Phone volume:** the slider only changes the set volume and never touches the phone's media volume (F-0007.3).
- **TalkBack (NF-0007.1):** meaningful labels and state for every control, e.g. "Play", "Pink noise, selected", "Volume, 50 percent", "Timer, off", "One-minute fade-in, off".
- **Redraws (NF-0001.3):** nothing redraws while playing, apart from state changes.

## Acceptance criteria
- Robolectric tests:
  - all five controls are present on the one screen (S-0001.1);
  - the colour lightness limits hold (S-0001.2);
  - the screen stays dark under the light system theme (S-0001.4);
  - the orientation is locked to portrait (S-0001.5);
  - the play button is at least 96 dp and the largest element, and other touch targets are at least 48 dp (S-0001.7);
  - the slider's minimum is 1 (F-0007.1);
  - controls carry content descriptions and state (NF-0007.1);
  - saved settings show at start (F-0013.1, UI part);
  - the playing state shows the pause icon and the current type (F-0008.3, logic part).
- The CI emulator launch test still passes (update it for the new screen).
- Manual checks at the review:
  - nothing moves while playing (S-0001.3, NF-0001.3);
  - the phone's volume keys work and the slider doesn't move (F-0007.3);
  - force-stop and reopen keeps the settings (F-0013.1);
  - TalkBack reads every control.

## Plan

### Approach
The screen is one XML layout (`res/layout/activity_main.xml`) of platform widgets, with no new libraries (NF-0003.2). The root stays a `FrameLayout` with id `root`, the navy background and the inset padding from W-0004. Inside it, a vertical `LinearLayout` centred on the screen holds the five controls, top to bottom:
- **Type picker:** a `RadioGroup` (`type_picker`) of three `RadioButton`s (`type_white`, `type_pink`, `type_brown`) drawn as rounded pills (no radio circle). The checked pill is filled with the accent and has navy text; the others are a dark surface with muted text. Visible text is "White", "Pink" and "Brown"; the content description is the full label from `PlaybackNotifications.typeLabel` ("Pink noise"), and TalkBack adds the checked state.
- **Play/pause button:** an `ImageButton` (`play_pause`), a 144 dp circle (oval shape drawable) with our own play and pause vector icons. Its content description is "Play" or "Pause" (existing strings).
- **Timer display:** a `TextView` (`timer`) laid out as the future tappable timer pill: 48 dp tall, rounded, a clock icon (drawableStart) and the text "Off". It's not clickable or focusable for touch, but it's `screenReaderFocusable`, with content description "Timer" and state description "Off", so TalkBack reads "Timer, Off".
- **Volume slider:** a `SeekBar` (`volume`), `min` 1, `max` 100, 48 dp tall, with a decorative speaker icon beside it. Content description "Volume"; state description "<n> percent", updated with every change.
- **Fade-in toggle:** a `Switch` (`fade_in`) with the text "1-minute fade-in", content description "One-minute fade-in"; TalkBack adds on/off.

**Sizes** are explicit so they hold on any device and in Robolectric: each pill is 48 dp tall with `minWidth` 48 dp, `play_pause` is 144 × 144 dp, the timer pill is 48 dp tall, the slider is 48 dp tall, and the switch has `minHeight` 48 dp. The content column has 32 dp side padding, so on a 411 dp phone the slider row is about 310 × 48 dp, and the play button is the largest element by area as well as by height.

**Palette** (`values/colors.xml`, HSL lightness in brackets): `background` #0A1020 (8%), `accent` #7F9CC9 (64%), `surface` #16213A (16%; unselected pills, timer pill), `play_button` #1E2E50 (22%), `track` #2A3A5C (26%), `track_on` #3E5683 (38%), `text_primary` and `icon` #9FB0CF (72%), `text_secondary` #6F82A6 (54%), `on_accent` #0A1020, and `ripple` #337F9CC9 (the accent at 20% alpha). **Every drawable takes its colours from `@color/…` resources, never hex literals**, except the existing launcher and notification icons, which aren't drawn on the screen. The play button's background is a `<ripple>` around the oval, so taps get the platform feedback; the pills are ripples too.

**Lint (warnings are errors):**
- All visible and spoken text comes from string resources, including "Off" and "%1$d percent".
- `play_pause` has an `android:contentDescription` in the XML ("Play"), updated in code.
- The decorative speaker icon has `importantForAccessibility="no"`.
- The root keeps its XML navy background (the tests and the CI test check it's a `ColorDrawable`), which duplicates the theme's `windowBackground`. So it carries `tools:ignore="Overdraw"` with a comment. Moving the background into code would trigger `MergeRootFrame` instead.
- `onRequestPermissionsResult` is deliberately not overridden.

**Restored view state.** The controls have `android:saveEnabled="false"`. The controller is the one source of truth, and the platform's restore after a configuration change (font scale, locale, system theme) would otherwise fire the views' listeners after the render in `onStart`.

Every colour is set explicitly: text colours, the switch's thumb and track tints, and the slider's progress, track and thumb tints. The theme also sets `colorAccent`, `colorControlNormal`, `colorControlActivated`, `colorControlHighlight`, `textColorPrimary` and `textColorSecondary` to the palette, so no default from `Theme.Material` (white text, white switch thumb, teal accent) leaks through. Colours live in `values/colors.xml`, and the two-state colours in `res/color/` selectors. Nothing is animated: no animated drawables, and only the platform's own tap feedback (ripple, switch thumb, radio check), which S-0001 allows.

**Wiring.** `MainActivity` gets the controller (`Playback.controller(this)`) and a `SettingsStore`. A small `ui/MainScreen` class owns the views: `render(state: PlayerState)` sets the checked type, the play/pause icon and description, the slider position and its state description, and the switch. It changes a view only when its value differs, so a repeated state redraws nothing (NF-0001.3). Each property is compared on its own: the slider's `stateDescription` is checked separately from `progress`, because a drag has already moved `progress` by the time the controller notifies. While rendering, a guard flag stops the views' own listeners from echoing changes back. `MainScreen` reports user actions through callbacks (`onTypePicked`, `onPlayPausePressed`, `onVolumeChanged`, `onLongFadeInChanged`), and `MainActivity` handles each one:
- **Type:** `controller.setType(t)`, then save `controller.state.type` with `SettingsStore.setNoiseType`.
- **Volume:** called only for user moves (`fromUser`). `controller.setVolume(p)`, then save `controller.state.volumePercent` with `SettingsStore.setVolume`, on every step of a drag.
- **Toggle:** `controller.setLongFadeIn(on)`, then save it.
- **Play/pause:** `controller.toggle()`, then the notification permission check (below).

The activity adds its listener in `onStart` and removes it in `onStop`, rendering `controller.state` right after adding (a listener isn't called when added). So reopening while playing shows the pause icon and the current type (F-0008.3), a pause from the notification or the lock screen shows up at once, and a refused play flips the button back. Settings come from `SettingsStore` through the controller, which loads them when it's created; the screen never reads the store directly, so the screen and the audio can't disagree. The SeekBar only calls `setVolume` and never touches `AudioManager`, so the phone's volume keys keep working and don't move the slider (F-0007.3).

**Notification permission (I-0001 errors).** After `toggle()`, if the controller is now playing, the permission isn't granted (`checkSelfPermission(POST_NOTIFICATIONS)`), and the app hasn't asked before, the activity calls `requestPermissions(arrayOf(POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)` and records that it asked. Playback has already started by then, so nothing waits for the answer, and the result is ignored. The "asked" flag is kept in its own private SharedPreferences file, `ui` (key `notificationPermissionAsked`), not in `SettingsStore`: it isn't one of the D-0001 settings. A play that was refused (focus denied) doesn't ask.

### Interface
Tests call the screen through the activity and the view IDs below. Resource names are the contract.

- **View IDs** (in `activity_main.xml`): `root` (FrameLayout), `type_picker` (RadioGroup), `type_white`, `type_pink`, `type_brown` (RadioButton), `play_pause` (ImageButton), `timer` (TextView), `volume` (SeekBar), `fade_in` (Switch).
- **Strings:**
  - existing: `noise_white` "White noise", `noise_pink` "Pink noise", `noise_brown` "Brown noise", `action_play` "Play", `action_pause` "Pause";
  - new: `type_white_short` "White", `type_pink_short` "Pink", `type_brown_short` "Brown", `timer_label` "Timer", `timer_off` "Off", `volume_label` "Volume", `volume_percent` "%1$d percent", `fade_in_label` "1-minute fade-in", `fade_in_description` "One-minute fade-in".
- **View state per `PlayerState`:**
  - `play_pause.contentDescription` is "Pause" when `isPlaying`, else "Play". The drawable is `R.drawable.ic_pause` or `R.drawable.ic_play`, and `play_pause.tag` holds that resource id as an `Int`, so tests can tell the icons apart without relying on `createdFromResId`.
  - Exactly one of the type buttons is checked, the one for `state.type`. Their content descriptions are "White noise", "Pink noise" and "Brown noise".
  - `volume.min == 1`, `volume.max == 100`, `volume.progress == volumePercent`, `volume.contentDescription == "Volume"`, `volume.stateDescription == "<volumePercent> percent"`.
  - `fade_in.isChecked == longFadeIn`, `fade_in.contentDescription == "One-minute fade-in"`.
  - `timer.text == "Off"`, `timer.contentDescription == "Timer"`, `timer.stateDescription == "Off"`, `timer.isClickable == false`.
- **Actions:**
  - Clicking `play_pause` calls `toggle()`.
  - Checking a type button calls `setType` and saves the type.
  - A user change of the SeekBar (`onProgressChanged(…, fromUser = true)`) calls `setVolume` and saves. Tests can trigger it with `shadowOf(seekBar).onSeekBarChangeListener.onProgressChanged(seekBar, 70, true)` after `seekBar.progress = 70`.
  - Toggling `fade_in` calls `setLongFadeIn` and saves.
- **Permission:** `MainActivity.REQUEST_NOTIFICATIONS` (internal const, value 1; tests needn't assert it). The flag lives in the SharedPreferences file `MainActivity.UI_PREFS = "ui"`, key `MainActivity.KEY_NOTIFICATION_PERMISSION_ASKED = "notificationPermissionAsked"`.
- **Mapping:** `internal fun NoiseType.toStored(): StoredNoiseType` in `Playback`, next to the existing `StoredNoiseType.toNoiseType()`.
- **Test seam:**
  - Tests install a fake-port controller before launching the activity: `Playback.install(PlaybackController(NoiseType.PINK, 50, false, FakeFocusPort(), FakeWakeLock(), FakeForeground(), FakeSinkFactory(), FakeLoopRunner()), null)`. The fakes in `test/…/playback/FakePorts.kt` are `internal`, so the whole test source set can see them.
  - `Playback` is a process singleton that outlives a single test. So **every test class that launches `MainActivity` calls `Playback.reset()` in both `@Before` and `@After`**, `MainActivityTest` included, which moves its activity construction from the property initializer into `@Before`.
  - Idle the main looper (`shadowOf(Looper.getMainLooper()).idle()`) after `setup()` before measuring views. Never pause or unPause the main looper.

### Files
- `app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt`: inflate the layout, insets, wiring, saving, permission request.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/ui/MainScreen.kt`: the view holder, with `render` and the callbacks.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/playback/Playback.kt`: add `NoiseType.toStored()`.
- `app/src/main/res/layout/activity_main.xml`: new.
- `app/src/main/res/values/colors.xml`, `strings.xml`, `themes.xml`, `dimens.xml` (new); remove `ids.xml` (`root` moves to the layout as `@+id/root`).
- `app/src/main/res/color/`: selectors for the pill text and background, and the switch thumb and track.
- `app/src/main/res/drawable/`: `ic_play.xml`, `ic_pause.xml`, `ic_timer.xml`, `ic_volume.xml`, `bg_play_button.xml`, `bg_type_pill.xml`, `bg_timer_pill.xml`.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/MainActivityTest.kt`: keep the manifest and app tests, and update the root test to the new layout.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/ui/MainScreenTest.kt`: new; the acceptance tests below.
- `app/src/androidTest/kotlin/io/github/markotranda/whitenoise/MainActivityLaunchTest.kt`: also check that the five controls are shown.

### Tests
Robolectric, `@Config(sdk = [37], qualifiers = "w411dp-h891dp-xxhdpi")`, a fake-port controller installed. Mapped to the acceptance criteria:
- **S-0001.1:** all five controls exist and are shown on the one content view. There's no action bar or options menu (`activity.actionBar == null`).
- **S-0001.2:**
  - every colour resource in `R.color` is ≤ 0.75 HSL lightness, and `background` is ≤ 0.10. The selectors in `res/color/` are read with `getColorStateList`, and each is checked in the checked, unchecked, pressed and disabled states;
  - every `TextView` on screen (including the buttons and the switch), in each of those states, has text colours ≤ 0.75;
  - the switch's thumb and track tints and the SeekBar's progress, track and thumb tints are set (non-null) and ≤ 0.75;
  - no drawable the screen uses has a hex colour literal: the test scans `src/main/res/drawable/*.xml` (the unit-test working directory is the `app` module) for `#` colour values, excluding `ic_launcher_*` and `ic_notification`.
- **S-0001.4:** under `qualifiers = "+notnight"` (appended, so the size qualifiers stay), the root background is still `background`, the theme's `windowBackground` resolves to `background`, and the text colours are the same as under `"+night"`.
- **S-0001.5:** `MainActivity`'s `screenOrientation` is `SCREEN_ORIENTATION_PORTRAIT`.
- **S-0001.7:** at w411dp, after layout, `play_pause` is ≥ 96 dp in both dimensions. Its area is larger than every other control's, and its height is larger than every other control's height. Every type button, the timer, the slider and the switch are ≥ 48 dp tall and wide.
- **F-0007.1:** `volume.min == 1`. Setting progress 0 leaves it at 1.
- **NF-0007.1:** the content and state descriptions listed under Interface, including "Pause" after play and "Volume, 70 percent" after a change.
- **F-0013.1 (UI part):** write brown, 70 and long fade-in through `SettingsStore`, `Playback.reset()`, then launch: the screen shows brown checked, progress 70 and the switch on. This uses the real `Playback.controller`, which only builds its ports and opens no audio.
- **Saving:** picking a type, moving the slider and toggling each update the controller and are saved (`SettingsStore.load()` returns the new values).
- **F-0008.3 (logic part):** play on the controller, then launch the activity: the pause icon, "Pause" and the current type are shown.
- **Live state:** while the activity is open, `controller.pause()` (as from the notification) turns the button back to play. A refused play (`FakeFocusPort.grant = false`), pressed on the button, leaves it showing play.
- **Permission:** the first play that starts requests `POST_NOTIFICATIONS` (`shadowOf(activity).lastRequestedPermission`), and the controller is already playing at that moment. A second play, or a new activity instance, doesn't ask again. There's no request when the permission is already granted, or when the play is refused.
- **Existing `MainActivityTest`:** keep it, updated for the new layout.
- **Emulator test:** launches, `root` is shown with the navy background, and the five controls are shown. It doesn't press play: that would start the foreground service and possibly the permission dialog on the emulator.

### Decisions
- **Platform widgets** (`RadioGroup` pills, `ImageButton`, `TextView`, `SeekBar`, `Switch`) and an XML layout, since the app has no libraries: *convention* (NF-0003.2, the item says platform Views).
- **"Largest element" (S-0001.7)** is checked by area and by height on a 411 dp-wide phone (the Galaxy class). The full-width slider is wider than the button but only 48 dp tall. On much wider screens the slider's area could grow past the button's: *convention*.
- **Pill text vs. TalkBack:** the pills show "White", "Pink" and "Brown", and TalkBack says "White noise" and so on. The pills look the same whether playing or paused, since a type can be picked in both states (F-0002): *convention*.
- **Permission from the notification:** a play from the notification or the lock screen never asks. That can't come before the first in-app play, because the notification only exists after one: *convention*.
- **The screen renders the controller's state** and never reads `SettingsStore` itself; the controller loads the settings when it's created. Each change is saved right after the controller command, using the controller's clamped value: *convention* (the W-0011 handover).
- **The volume is saved on every step of a drag** (`apply()` is asynchronous and cheap). This follows F-0013 behavior 1 literally: *convention*.
- **The notification permission is asked only after a play that started**, and only if it isn't granted yet. The "asked" flag lives in its own `ui` preferences file, not in D-0001: *convention*. It's app state, not a user setting, and it's cheap to move.
- **TalkBack wording:** the type buttons use their checked state (TalkBack says "selected" or "checked", depending on its version). The volume and the timer use `stateDescription`. The switch uses a content description that spells out "One-minute": *convention*.
- **Timer:** always shows "Off", whatever `timerMinutes` is stored (nothing can set it yet), laid out as the future tappable pill: agreed at sprint planning.
- **The listener lives from `onStart` to `onStop`**, with a fresh render on every `onStart`: *convention*.
- **Build deviation: the volume state is a plural.** `volume_percent` is a `<plurals>` resource (one/other, both "%1$d percent") rather than a `<string>`, because lint's `PluralsCandidate` fails the build: *convention*.
- **Build deviation: type labels.** The type buttons take their TalkBack labels from the same `noise_*` strings that `PlaybackNotifications.typeLabel` uses, set in the XML, not from a call to `typeLabel`: *convention*.

### Risks
- Robolectric's layout of a `Switch` and a `SeekBar` might not apply `minHeight` the way a device does. The size test then relies on explicit 48 dp layout heights.
- The timer part of F-0013.1's manual check ("1 h 30 min") can't be done before M-0004. It's deferred, not failed.
- The CI emulator test now builds the real controller (AudioManager, a wake lock) at launch. Construction opens no audio, so this should be harmless.

## Result

Branch `w/W-0012-main-screen` (4 commits, code only). CI passes on the final commit, including the API 33 emulator test.

**What was built:**
- **`res/layout/activity_main.xml`:** the S-0001 screen on platform widgets, top to bottom:
  - the type picker: a `RadioGroup` of three rounded pills, the selected one filled with the accent;
  - a 144 dp round play/pause `ImageButton`, with its own play and pause vector icons;
  - a static "Off" timer pill, laid out as the future tappable timer;
  - a 1–100 `SeekBar` beside a decorative speaker icon;
  - the "1-minute fade-in" `Switch`.
- **Look:**
  - The palette (`colors.xml`, plus selectors in `res/color/`) stays at or under 72% HSL lightness everywhere.
  - The theme sets the accent, control and text colours, so no `Theme.Material` white or teal leaks through.
  - Every drawable uses `@color/…` resources.
  - The controls have `saveEnabled="false"`, so the controller stays the single source of truth across configuration changes.
- **`ui/MainScreen`:** binds the views. `render(PlayerState)` changes a view only when its value differs (NF-0001.3), and a `rendering` guard stops the views echoing changes back. User actions go out through callbacks. TalkBack gets descriptions and state:
  - "Play" or "Pause";
  - "Pink noise" plus the checked state;
  - "Volume" plus "<n> percent";
  - "Timer" plus "Off";
  - "One-minute fade-in" plus on/off.
- **`MainActivity`:**
  - Inflates the layout and keeps W-0004's inset padding.
  - Wires the screen to `Playback.controller`, saving each change with `SettingsStore` using the controller's clamped value.
  - Listens from `onStart` to `onStop`, with a fresh render on every start.
  - Asks for `POST_NOTIFICATIONS` once, only after a play that actually started and only if it isn't granted yet. The "asked" flag is in a separate `ui` preferences file.
- **`Playback.toStored()`:** the `NoiseType` → `StoredNoiseType` mapping.
- `ids.xml` is gone; `root` is now `@+id/root` in the layout.

**Checks (all run):**
- **Local:** `./gradlew testDebugUnitTest lint assembleDebug compileDebugAndroidTestKotlin` passes. That's 219 tests (41 new, 2 slow ones skipped as before), lint finds "No issues found" with warnings as errors, and there are no Kotlin warnings.
- **Red check:** a separate test writer wrote 39 tests from the Interface and the Tests sections against signature stubs. 33 failed.
  - The 6 that already passed check criteria the stub already met: portrait lock, no action bar, the colour resource sweep, no hex literals in drawables, and the window and root background under the light theme.
- **Plan review:** one reviewer. Its fixes were folded into the plan: the Playback singleton reset in tests, the drawable colour rule and test, the lint pitfalls, `saveEnabled`, explicit sizes, and the icon `tag`.
- **Build review:** one reviewer approved with no must-fixes. On its suggestion, two tests were added: one shows outside changes on screen without the screen saving them (the echo guard), and one checks that a pause made while the app is in the background shows on return.
- **CI:** the "Unit tests, lint, debug build" job and the "Android 13 emulator smoke test" job pass. The emulator test also checks that the five controls are shown, and it doesn't press play.

**Deviations from the plan:**
- `volume_percent` is a plural, not a string (lint).
- The type buttons' TalkBack labels come from the `noise_*` strings in the XML, not from a call to `typeLabel`.
- `MainScreenTest` also has a `toStored` mapping test and the two tests added after review.

**Known limits (for the review):**
- **Manual checks still due:**
  - nothing moves while playing (S-0001.3, NF-0001.3);
  - the volume keys work and the slider doesn't move (F-0007.3);
  - force-stop and reopen keeps the settings (F-0013.1, the timer part waits for M-0004);
  - TalkBack reads every control, with "selected" or "checked" for the pills depending on the TalkBack version.
- **No scrolling:** the column is about 464 dp tall, so in split-screen or a pop-up window under about 470 dp tall, the top or bottom controls would be clipped.
- **"Largest element" (S-0001.7)** is tested by area at 411 dp wide; on much wider screens the full-width slider's area could pass the button's.
- **The permission test** checks that the controller is playing after the click, not at the moment of the request; the code orders it correctly.
- **Stray directory:** a literal `app/src/main/kotlin/io/*/markotranda/whitenoise/ui/` (empty directories only) was created in the worktree by a mis-globbed `mkdir`. It's untracked and invisible to git and the build, and a safety check blocked removing it.
- The `stateDescription` and checked-state wording TalkBack speaks can only be heard on the device (a manual check at the review).
- Measuring the colours in each state through `ColorStateList` needs explicit state sets in the test; drawables that reference colour resources are covered by the `R.color` sweep.
