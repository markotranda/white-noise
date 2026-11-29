---
id: sprint-0002
title: Walking skeleton
status: done
focus: run items in parallel, 3 at a time
items: [W-0004, W-0005, W-0006, W-0007]
end_commit: a66e203c2336db084139dda8e9c74b7ed7e9b1cf
---

## Goal
M-0002 Walking skeleton: an empty dark-screen app on main. Pushing a `v*` tag builds a signed APK and attaches it to a GitHub release, the app has no network permission, and a newer release installs over an older one. The order:
- W-0004 builds the app project.
- W-0005 adds the release workflow and W-0006 the CI with an Android 13 emulator test. Both depend on W-0004 and can run in parallel.
- W-0007 publishes test releases v0.0.1 and v0.0.2, which the user installs one over the other at the review.

Agreed when planning:
- The app ID is `io.github.markotranda.whitenoise` (N-0005).
- Test releases v0.0.1 and v0.0.2 are pushed during the sprint.
- The agent-drafted notes N-0001, N-0002, N-0006 to N-0010 are used as written.
- N-0003 is dismissed. N-0004 waits for M-0003. N-0011 (the user's phone checks) stays open.

## Carry-over
None: every sprint-0001 item is done.

## Review

### How to run it
- **Build locally:** see README "Building": JDK 21 and the Android SDK, then `./gradlew testDebugUnitTest lint assembleDebug`.
- **CI:** https://github.com/markotranda/white-noise/actions runs on every push.
- **Releases:**
  - https://github.com/markotranda/white-noise/releases/tag/v0.0.1
  - https://github.com/markotranda/white-noise/releases/tag/v0.0.2

Manual checks on the S24 FE:
- [ ] Open the v0.0.1 release on the phone → download `white-noise-0.0.1.apk` → Install. The app opens to an empty dark navy screen, in portrait (DL-0003.1, NF-0004.2, NF-0004.1).
- [ ] Settings > Apps > White Noise → version **0.0.1**. Permissions: none, no network (DL-0001.2, NF-0003.1).
- [ ] Without uninstalling, download `white-noise-0.0.2.apk` from v0.0.2 → **Update**. It installs over 0.0.1 with no signature conflict (DL-0003.2).
- [ ] App info → version **0.0.2** (DL-0001.2).
- [ ] The launcher icon shows three blue waves on navy.

On GitHub, already verified by W-0005 and W-0007:
- [x] A `v*` tag on main produces a release with the APK and `.sha256` (DL-0001.1)
- [x] Both APKs carry certificate `b9dea39e…1ad907` (DL-0002.2)
- [x] A misnamed secret fails the run without publishing (DL-0001.3, DL-0002.3)
- [x] A tag not on main fails the run

### Summary
- **W-0004** (build, done): Android project at the repo root, Kotlin and platform Views, an empty navy screen, ID `io.github.markotranda.whitenoise`. No permissions, no runtime libraries; the release APK is about 25 KB. The signing env contract, lint with warnings as errors, 12 JVM/Robolectric tests, and the README.
- **W-0005** (build, done): `release.yml`. `v*` tags make releases, `spike-v*` tags make pre-releases. It checks:
  - signing secrets and the pinned certificate
  - application ID and version against the tag
  - no network permissions
  - `v*` tags are on main
  - unit tests and lint

  The README has a "Releasing" section.
- **W-0006** (build, done): `ci.yml` on every push and pull request. Unit tests, lint, a debug build, and an API 33 emulator launch test. The red check was proven.
- **W-0007** (build, done): public releases v0.0.1 and v0.0.2 from main, verified (same certificate, versions 1 and 2, no permissions).

**Notes filed:**
- N-0012 Portrait lock: the definition says portrait only, but N-0009 asked to remove the lock (question)
- N-0013 CI and the release workflow should run lint; it treats warnings as errors (handled by W-0005/W-0006)
- N-0014 Split the release workflow so signing secrets don't share a write-permission job (low)
- N-0015 The v* tag guard protects against mistakes, not against someone with push access (low)
- N-0016 The key alias secret masks every "white-noise" in run logs (low)
- N-0017 The signer check depends on build-tools 36's apksigner output format (low)
- N-0018 The README could mention that gh release needs -R outside the repo (low)

**Framework notes:**
- FW-0002, seen again in W-0006 and W-0007 (4 of 7 item runs couldn't write their item file in main)
- FW-0003, new: the worktree guard refuses commands that merely contain "git" or "github"

**Files outside declared `files`:** W-0006 changed `app/build.gradle.kts` and `gradle/libs.versions.toml` (instrumented-test runner and deps; allowed by the item).

**Unfinished:** none.

### Decisions
No `L-` records were created this sprint.

### Definition check
Diff `1f8d9ac..a66e203`, excluding `work/`. Each finding needs a verdict:
1. **NF-0005.1:**
   - The Android SDK platform and build-tools are free, but under the Android SDK License, not open-source. This is true of any Android app; the definition probably needs a wording exception.
   - `gradle/actions/setup-gradle@v6` may use a closed-source caching component (unverified).
2. **NF-0006.1:** the release workflow prints the APK size but doesn't enforce the 10 MB limit.
3. **DL-0001: the workflow does more than the definition says:**
   - `v*` tags must be on main
   - a strict tag format (no leading zeros, Y/Z ≤ 999)
   - a `.sha256` asset
   - generated release notes
   - pinned-certificate and ID/version checks
4. **DL-0001 behavior 3:** "uses the release if it exists" doesn't cover draft releases. A re-run replaces the assets and resets the pre-release flag.
5. **S-0001:** the portrait lock matches the definition (see N-0012). Note for later: `Theme.Material`'s default text is pure white, so controls must set their own colours (S-0001.2).

No mismatches: NF-0003.1, NF-0003.2, NF-0004.1, NF-0005.2, DL-0002, and the S-0001 colours, dark theme and bars. NF-0004.3 is partly covered (launch only; "plays" comes with audio). DL-0003 needs the device check above.

### Prototypes
None.

### Open questions answered
None this sprint. Q-0002, Q-0003 and Q-0005 wait on N-0011 (the spike's phone checks).

### Verdicts
- **Device check:** passed. v0.0.1 installed; v0.0.2 installed over it without uninstalling; App info showed the right versions (DL-0003.1, DL-0003.2 apart from settings, NF-0004.2).
- **W-0004, W-0005, W-0006, W-0007:** accepted.
- **Definition check:**
  1. Change note N-0019 (NF-0005.1 Android SDK exception) and bug note N-0020 (setup-gradle license).
  2. Bug note N-0021 (enforce 10 MB).
  3. Change note N-0022 (DL-0001 guarantees).
  4. Draft-release reuse: accepted as is.
- **N-0012:** portrait kept; the note is dismissed.
- **Draft notes N-0013 to N-0018:** interviews left for later.
