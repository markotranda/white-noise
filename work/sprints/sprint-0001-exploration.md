---
id: sprint-0001
title: "Exploration: stack, audio, signing, device behavior"
status: done
items: [W-0001, W-0002, W-0003]
end_commit: 1f8d9ac6c72f297479c3f81da36b40c81771c947
---

## Goal
Settle the stack, the audio approach, the test strategy and APK signing, and answer every open question (Q-0001 to Q-0005), as milestone M-0001 describes. W-0001 picks the stack and audio path (Q-0001). W-0002 creates the public GitHub repo and proves signed CI builds (Q-0004). W-0003 is a throwaway spike APK, published as a CI pre-release. The user runs it on the S24 FE to answer the on-device questions: 8-hour stability and battery (Q-0002), alarm audibility and the focus the alarm requests (Q-0003), and the notification with permission denied (Q-0005).

Agreed when planning: the JDK and Android SDK are installed under the user's home folder (no sudo). The repo is public at `markotranda/white-noise`, and the spike reaches the phone as a GitHub pre-release built by CI.

## Carry-over
None: this is the first sprint.

## Review

### How to run it
Nothing was merged into main: this sprint has only explore and prototype items. What you can look at:
- **Repo and CI:** https://github.com/markotranda/white-noise. Main is pushed, and there are four `WN_*` secrets (Settings > Secrets).
- **Spike app:** https://github.com/markotranda/white-noise/releases/tag/spike-v0.0.1. The demo steps are in W-0003 (see Prototypes).

Manual checks:
- [ ] `ls -la ~/.config/white-noise-signing/` → the keystore, password and alias files plus a README, mode 600. **Back this folder up off the laptop.**
- [ ] `gh secret list -R markotranda/white-noise` → `WN_KEYSTORE_BASE64`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_PASSWORD`, `WN_KEY_ALIAS`.
- [ ] `git -C ~/claude-projects/white-noise log --all --format=%ae | sort -u` → only the GitHub noreply address.

### Summary
- **W-0001** (explore, done): stack, audio path, generators, test strategy, toolchain. Answers Q-0001. The scratch code is kept on local branch `explore/W-0001-spike`.
- **W-0002** (explore, done): public repo, release keystore, signed CI builds with four failure guards. Answers Q-0004. The scratch code is on local branch `explore/W-0002-ci`; the workflow YAML is in its Findings §6.
- **W-0003** (prototype, waiting on its demo): the spike APK `spike-v0.0.1` (83 KB, signed, no network permission), on `proto/W-0003-noise-spike`, pushed and never merged. Covers Q-0002, Q-0003, Q-0005 once the demo feedback is in.

Also done during the sprint, with the user's OK: the repo's history was rewritten to the GitHub noreply email before the first public push. The local commit hashes from before that changed.

**Notes filed (all drafts):**
- N-0001 Builds need compileSdk 37.2 and build-tools 36.0.0 (confirmed on the runner)
- N-0002 Gradle gets OOM-killed on this 7 GB laptop
- N-0003 Extra logging and checks worth adding to the noise spike (applied in W-0003)
- N-0004 F-0002's crossfade must be linear to avoid clipping brown (`change`)
- N-0005 Choose the permanent applicationId before the first release (high)
- N-0006 Release tags must be pushed one at a time
- N-0007 Release workflow should refuse v* tags not on main
- N-0008 The app's Gradle setup needs W-0002's two signing contract changes
- N-0009 The real app should fix the lint warnings the spike showed
- N-0010 The release workflow should fail an APK that asks for network permissions

**Framework notes:** FW-0002, worktree-isolated item subagent can't write its item file in the main checkout (seen in W-0001 and W-0003).

**Files outside declared `files`:** none on main. W-0002 declared `.github/workflows/release.yml` during its build, but only on its scratch branch.

**Unfinished:** W-0003 is `waiting` on its demo.

### Decisions
No `L-` records were created this sprint.

### Definition check
Skipped: no code was merged into main this sprint. The diff from the start of the project to `end_commit` touches only `work/`.

### Prototypes
- **W-0003 noise spike:** install from https://github.com/markotranda/white-noise/releases/tag/spike-v0.0.1 on the S24 FE, then follow `## Demo steps` in `work/items/W-0003-noise-spike.md`: notification permission denied (Q-0005), ear checks, alarm (Q-0003), call, overnight run (Q-0002), and an optional second night without the wake lock.

### Open questions answered
- **Q-0001** (W-0001): Kotlin with platform Views and no AndroidX (31 KB release APK, against 1.46 MB with Compose).
  - Audio: AudioTrack with `PERFORMANCE_MODE_POWER_SAVING`, float stereo at the native rate, about 1 s of buffer filled in 250 ms blocking writes. AAudio/Oboe adds the NDK for no power gain.
  - Generators: pure-Kotlin xorshift white, Kellet pink, and a leaky-integrator brown with a 20 Hz corner, K-weighted level-matched at -24 LUFS. Brown is stable over 8 h.
  - Background: a `mediaPlayback` foreground service with a platform MediaSession and MediaStyle notification, and a partial wake lock only while playing (whether it's needed is checked in W-0003).
  - Tests: JVM unit tests for the DSP, Robolectric for the service, instrumented tests in CI only, and manual checks on the S24 FE.
  - Build: Gradle 9.9.3, AGP 9.5.3, JDK 21.
- **Q-0004** (W-0002): a PKCS12 keystore kept in `~/.config/white-noise-signing/` and stored as base64 in GitHub secrets (`WN_*`). The workflow decodes it to `$RUNNER_TEMP` and fails if:
  - a secret is missing or blank
  - Gradle signing validation fails
  - the APK's signer differs from the pinned certificate digest
  - the version doesn't match the tag

  The version code is X*1000000 + Y*1000 + Z. `v*` tags make releases and `spike-v*` tags make pre-releases (with an `.spike` app ID suffix). Five builds shared the certificate `b9dea39e…1ad907`.

### Verdicts
- **Q-0001, Q-0004:** resolved in the definition with the user's OK. DL-0001 behavior now states the version code formula (2) and `spike-v*` pre-releases (5).
- **W-0003 (prototype):** demo passed; feedback is in the item. It plays and the notifications work. The alarm, call, overnight and ear checks are deferred to N-0011, so Q-0002, Q-0003 and Q-0005 stay open. W-0003 is `done`.
- **Draft notes N-0001 to N-0010:** interviews left for later.
