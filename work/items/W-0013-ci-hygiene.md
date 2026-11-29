---
id: W-0013
title: CI hygiene for setup-gradle's license, the 10 MB guard, apksigner formats and a README tip
type: build
status: done
effort: low
priority: normal
sprint: sprint-0003
covers: [NF-0005.1, NF-0006.1]
from_notes: [N-0017, N-0018, N-0020, N-0021]
depends_on: []
files: [.github/workflows/ci.yml, .github/workflows/release.yml, README.md]
---

Small fixes to the two workflows and the README, from the sprint-0002 review and W-0005's notes.

## Requirements
- **N-0020:** check the license of `gradle/actions/setup-gradle@v6`, including its caching component. If any part is not open-source, replace it with `actions/cache` for the Gradle caches (or an open-source alternative) in both workflows. Record what you found, with links, in the Result.
- **N-0021:** `release.yml` fails before publishing if the APK is larger than 10 MB.
- **N-0017:** the signer check in `release.yml` accepts both apksigner output formats: `Signer #1 certificate SHA-256 digest:` (build-tools 36) and `V2 Signer: certificate SHA-256 digest:` (37). It still requires exactly one signer.
- **N-0018:** the README's "Releasing" section notes that `gh release` needs `-R markotranda/white-noise` outside the checkout.

## Acceptance criteria
- Every action and tool used in CI is free and open-source, apart from the Android SDK exception (NF-0005.1).
- The release workflow refuses an APK over 10 MB (NF-0006.1). Prove it by a local harness or a scratch `spike-v*` run with the limit temporarily lowered, then clean up the tag and pre-release.
- A green CI run on the item branch, and a green `spike-v*` release run with the final workflow (cleaned up afterwards).
- Push tags one at a time; never push `v*` tags.

## Plan

### Approach
**N-0020, license.** Checked at plan time. `gradle/actions` is MIT except for the bundled `gradle-actions-caching` component, which is proprietary under the Gradle Technologies Terms of Use. That component is the default `enhanced` cache provider of `setup-gradle@v6`. `cache-provider: basic` avoids loading it, but the action still ships the proprietary code and its default stays proprietary. The item asks for replacement when any part isn't open-source, so `setup-gradle` goes away in both workflows. In its place:
- Gradle caching with `actions/cache` (MIT), on `~/.gradle/caches` and `~/.gradle/wrapper`, keyed by the OS plus a hash of the wrapper properties, `gradle/libs.versions.toml` and every `*.gradle.kts`, with an OS-prefix restore key. The old write policy stays the same: `ci.yml`'s `check` job restores the cache, and saves it only on `refs/heads/main` when there was no exact hit (`actions/cache/restore` + `actions/cache/save`). Lock files are removed before the save. The `emulator` job and `release.yml` only restore (`actions/cache/restore`), so the release job, which holds the signing secrets, never writes a cache.
- Wrapper validation, which `setup-gradle` used to do by default, becomes a small `Validate Gradle wrapper` step in all three jobs. It reads the version from `distributionUrl` in `gradle/wrapper/gradle-wrapper.properties`, fetches `https://services.gradle.org/distributions/gradle-<ver>-wrapper.jar.sha256`, and fails unless it equals `sha256sum gradle/wrapper/gradle-wrapper.jar`. This matches today: 9.9.3 gives `621008af…cdaf8` both ways.

**N-0021, size.** A new `MAX_APK_BYTES: 10000000` env in `release.yml`. The verify step (renamed `Verify signer, package, version, permissions and size`) reads `stat -c %s "$ASSET"`. Above the limit it fails with `::error::APK is <n> bytes, over the <MAX_APK_BYTES>-byte limit (NF-0006.1)`. That happens before `Publish GitHub release`.

**N-0017, signer.** apksigner output, as observed locally:
- build-tools 36: `Signer #1 certificate SHA-256 digest: …`
- build-tools 37: `V2 Signer: …`, `V3.0 Signer: …`, and `V2 Signer #1: … / V2 Signer #2: …` when there are several signers.

The new pattern is `^(Signer #[0-9]+|V[0-9]+(\.[0-9]+)? Signer( #[0-9]+)?): certificate SHA-256 digest:` in extended regex, with the colon optional after `Signer #n`. Exactly one signer means both of these hold:
- the line `Number of signers: 1` is present (both versions print it);
- the unique set of matched digests is exactly the pinned one.

The unique set matters because 37 may print one line per scheme for the same signer. The error messages stay explicit: "Signer count …" and "Signer digest(s) … != pinned …".

**N-0018, README.** A short "Check a release" subsection under "Releasing" shows `gh release view`/`download` with `-R markotranda/white-noise`, and notes that `-R` is needed outside the checkout. The "What the workflow checks" list gains item 9 (APK ≤ 10 MB). Item 6 is updated to say both apksigner formats are accepted.

### Interface
- `release.yml` env: `MAX_APK_BYTES: 10000000` (decimal 10 MB). `BUILD_TOOLS` stays `36.0.0`.
- Verify step: name `Verify signer, package, version, permissions and size`. It fails with `APK is <n> bytes, over the 10000000-byte limit (NF-0006.1)`. Signer errors: `Expected exactly one signer, apksigner reports '<n>'` and `Signer digest(s) '<d>' != pinned <pin>`.
- Step `Validate Gradle wrapper` in `ci.yml` (`check`, `emulator`) and `release.yml`. It fails with `Gradle wrapper jar checksum <got> != official <want> for Gradle <ver>`.
- No step uses `gradle/actions/*`.

### Files
- `.github/workflows/ci.yml`: drop `setup-gradle`. Add the wrapper validation and cache restore to both jobs, and the main-only cache save to `check`.
- `.github/workflows/release.yml`: drop `setup-gradle`. Add the wrapper validation and cache restore, the size guard and the new signer parsing.
- `README.md`: the "Releasing" section (check list, `-R` tip).

### Tests
Local harness from W-0005, in the scratchpad: run it on the new `release.yml`, update its step-name list and env expectations, and add these cases:
- Size: with `MAX_APK_BYTES=1000` the step fails with the size error. With `MAX_APK_BYTES` equal to the APK's size it passes (the boundary is inclusive).
- Signer with `BUILD_TOOLS=37.0.0`: the throwaway-signed APK passes, a wrong pin fails, and a two-signer APK fails. The two-signer APK is re-signed from `normal.apk` with `apksigner --next-signer` and a second throwaway key.
- Signer with `BUILD_TOOLS=36.0.0`: the two-signer APK fails, and a v3-signed APK passes.
- W-0005's existing cases still pass.

Red check: the old verify step must fail the 37-format pass case and the size case. Running the old `release.yml` through the new cases shows this.

On Actions:
- A green CI run on `w/W-0013-ci-hygiene` (both jobs).
- A scratch `spike-v*` run on a dangling commit with `MAX_APK_BYTES` lowered to 1000 fails at the verify step and creates no release.
- A green `spike-v*` run on the final branch commit; the downloaded APK passes `sha256sum -c` and is signed with the pinned certificate.
- Afterwards the scratch tags and pre-releases are deleted (`spike-v0.0.1` stays). Tags are pushed one at a time.

### Decisions
- Replace `setup-gradle` entirely, rather than keep it with `cache-provider: basic`: the item asks for replacement if any part is proprietary, and the action still bundles the proprietary code. *convention* (the item's own instruction)
- Write the cache only from main, from one job, and never from release builds. This keeps W-0002/W-0006's policy and avoids two jobs racing for the same key. *convention*
- Replace the wrapper validation that `setup-gradle` gave with a checksum step against services.gradle.org (the same host `gradlew` downloads from). This keeps an existing protection. *convention*
- 10 MB means 10,000,000 bytes. It is the stricter reading, and also meets 10 MiB. *convention*
- "Exactly one signer" is checked with `Number of signers: 1` plus one unique pinned digest, so 37's per-scheme lines don't count as extra signers. *convention*
- The proof of the size guard uses both the local harness and a lowered-limit spike run on a dangling commit, as W-0005 did. *convention*

### Risks
- The first runs miss the Gradle cache (new key format) and are slower. The cache is written only after a run on main, so the branch runs stay cold.
- services.gradle.org being down fails the wrapper check, but `gradlew` would then fail to download Gradle anyway.

## Result

Branch `w/W-0013-ci-hygiene` has 2 commits that change only `.github/workflows/ci.yml`, `.github/workflows/release.yml` and `README.md`.

**N-0020, license findings:**
- `gradle/actions` is MIT except for the bundled **`gradle-actions-caching`** component. That component is proprietary and covered by the Gradle Technologies Terms of Use. It is the **default** (`enhanced`) cache provider of `setup-gradle@v6`. `cache-provider: basic` is MIT, but the action still ships the proprietary code.
- Sources:
  - https://github.com/gradle/actions/blob/main/LICENSE ("vendor-included component, 'gradle-actions-caching', which is Proprietary")
  - https://github.com/gradle/actions/blob/main/DISTRIBUTION.md (component map: Enhanced Caching = Proprietary, Closed)
  - https://github.com/gradle/actions/blob/main/docs/setup-gradle.md#selecting-a-cache-provider
  - https://gradle.com/legal/gradle-technologies-terms-of-use/
- So `setup-gradle` is removed from both workflows. In its place:
  - Gradle caching uses `actions/cache` (MIT) on `~/.gradle/caches` and `~/.gradle/wrapper`, with one key in both files. Only `ci.yml`'s check job on `main` saves the cache (`actions/cache/save`, after stopping the daemon and removing lock files). The emulator job and `release.yml` only restore it.
  - A new `Validate Gradle wrapper` step in all three jobs replaces setup-gradle's wrapper validation. It compares `gradle-wrapper.jar` with `services.gradle.org/.../gradle-<ver>-wrapper.jar.sha256`. It passes for 9.9.3 and fails for a tampered copy (tested locally).
- No action in CI is non-free now. The only non-OSS parts are the SDK platform and build-tools, which NF-0005.1 allows.

**N-0021, size:** `MAX_APK_BYTES: 10000000`. The verify step, renamed `Verify signer, package, version, permissions and size`, fails with `APK is <n> bytes, over the <limit>-byte limit (NF-0006.1)` before anything is published. The APK is 24,838 bytes today.

**N-0017, signer:**
- The digest pattern matches `Signer #n certificate …` (build-tools 36) as well as `V2 Signer: …`, `V3.0 Signer: …` and `V2 Signer #n: …` (37, as observed locally).
- Exactly one signer means `Number of signers: 1` and a single unique digest equal to the pin. Unique, because 37 may print one line per scheme.

**N-0018, README:** item 6 of the check list mentions both formats. A new item 9 covers the 10 MB limit. A new "Check a release" subsection shows `gh release view`/`download` with `-R markotranda/white-noise`, and why the flag is needed.

**Evidence:**
- **Local harness** (W-0005's harness, in the scratchpad, not committed): 49 passed, 0 failed, 1 skipped, on the new `release.yml`. It has 11 new cases:
  - size at 1000, at the APK size (passes, inclusive) and at the APK size minus 1;
  - for both build-tools 36.0.0 and 37.0.0: correct APK, v3-signed APK, wrong pin, and a two-signer APK (`apksigner --next-signer`);
  - no `gradle/actions/*` step, and `MAX_APK_BYTES` present.
- **Red check:** the old workflow fails 9 of these cases (37-format pass, size, two-signer count, structure).
- **Size guard on Actions:** `spike-v0.0.505` ran on a dangling commit with `MAX_APK_BYTES: 1000`. It failed at the verify step with `APK is 24834 bytes, over the 1000-byte limit (NF-0006.1)`, and created no release: https://github.com/markotranda/white-noise/actions/runs/46305895556
- **Green CI** on the final commit `48d87fa` (both jobs): https://github.com/markotranda/white-noise/actions/runs/46306178327. An earlier green run on `0e24ba2`: https://github.com/markotranda/white-noise/actions/runs/46305873282
- **Green release** `spike-v0.0.506` on `48d87fa`: https://github.com/markotranda/white-noise/actions/runs/46306181147
  - It published a pre-release with the APK and its `.sha256`.
  - The downloaded APK passes `sha256sum -c` and has one signer, `b9dea39e…1ad907`, read with build-tools 37's apksigner.
  - It is `io.github.markotranda.whitenoise.spike` 0.0.506 / 506, 24,838 bytes.
- **Cleanup:** the tags `spike-v0.0.505` and `spike-v0.0.506` and the 506 pre-release are deleted from the remote and locally. 505 never had a release. `spike-v0.0.1` stays. No `v*` tag was pushed.
- **Review** (one reviewer, low effort): no must-fix findings. Two of its suggestions were applied: comments saying the Gradle cache keys assume the project is at the workspace root, and that the "restore only" rule applies to the Gradle cache only (the AVD cache still saves from any branch, as before).

**Deviations from the plan:**
- The new harness cases were written by me, not by a separate test agent. They live in the scratch harness, not in the repo suite.
- The final `ls -l` in the verify step was replaced by an `APK size:` line.
- The path that saves the Gradle cache runs only on `main`. It hasn't run yet: the first CI run on `main` after the merge will write the cache. Until then every run is cold, as the branch runs were (the cache was "not found").
