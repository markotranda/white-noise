---
id: W-0005
title: Release workflow that publishes a signed APK for each version tag
type: build
status: done
effort: medium
priority: normal
sprint: sprint-0002
covers: [DL-0001, DL-0002, NF-0005.2]
from_notes: [N-0006, N-0007, N-0010]
depends_on: [W-0004]
files: [.github/workflows/release.yml, README.md, app/build.gradle.kts]
---

The real release workflow, based on the one W-0002 tested (Findings §6) and the version on `proto/W-0003-noise-spike`.

## Requirements
- **`v<X.Y.Z>` tags:**
  - Build a signed release APK; the version name comes from the tag, and the version code is X*1000000 + Y*1000 + Z.
  - Create the GitHub release (or reuse an existing one) and attach the APK plus a `.sha256` file.
- **`spike-v<X.Y.Z>` tags:** build the same way with `-PappIdSuffix=.spike`, and create a pre-release (DL-0001 behavior 5).
- **Guards, all before anything is published:**
  - a signing secret is missing or blank
  - Gradle signing validation fails
  - the APK's signer isn't the single pinned certificate (`b9dea39e…1ad907`)
  - the version doesn't match the tag
  - the APK requests `INTERNET` or `ACCESS_NETWORK_STATE` (N-0010)
  - a `v*` tag's commit isn't reachable from `origin/main` (N-0007); `spike-v*` tags are exempt
- **Unit tests** run in the workflow before the release build.
- **README, "Releasing" section:**
  - push each tag on its own with `git push origin v<X.Y.Z>`, never `--tags`, because GitHub ignores pushes of more than three tags (N-0006)
  - where the keystore lives, and that it must be backed up
  - the secret names

## Acceptance criteria
- Pushing a `v<X.Y.Z>` tag produces a GitHub release with the APK attached, with no manual step (DL-0001.1). Proven in this item with a `spike-v*` tag from the item branch; the real `v*` releases come in W-0007.
- The APK's version name and code match the tag (DL-0001.2).
- A failing build publishes no APK (DL-0001.3).
- The repo contains no keystore or passwords (DL-0002.1).
- Releases are signed with the pinned certificate, and the workflow refuses any other (DL-0002.2).
- Missing signing secrets make the workflow fail (DL-0002.3). Proven with a scratch `spike-v*` run, then cleaned up.
- No paid service is used (NF-0005.2).
- Clean up every scratch tag and pre-release from the remote afterwards.

## Plan

### Approach
Start from the workflow on `proto/W-0003-noise-spike` (W-0002 Findings §6 plus the network-permission guard), set `PROJECT_DIR` to `.` (Gradle runs from the repo root), and add what the item asks for on top:

- **Main-only guard (N-0007):** checkout with `fetch-depth: 0` and `persist-credentials: false`. For a `v*` tag, first `git rev-parse --verify --quiet origin/main` (fails with its own message if the ref wasn't fetched, and logs its SHA), then `git merge-base --is-ancestor HEAD origin/main`: exit 0 passes, 1 is "not on main", anything else is an internal error. `spike-v*` tags skip the check. It runs right after checkout, before any build.
- **Unit tests and lint (N-0013):** a step `./gradlew --no-daemon --no-configuration-cache testDebugUnitTest lint` before the keystore is decoded, so no secret is in the environment while tests run, and any test failure or lint warning stops the run before anything is built or published.
- **Application-ID check:** the verify step also checks that the `name='…'` field of `aapt2 dump badging` equals `$APP_ID` (plus `.spike` for spike tags) exactly, next to the existing version check.
- **Re-runs:** when the release already exists, upload with `--clobber` and also `gh release edit --prerelease=<flag>`.
- Everything else stays as tested: tag parsing and version code, the secret check, keystore decode into `$RUNNER_TEMP` and removal with `if: always()`, `--no-configuration-cache` for the signed build, pinned single signer, version check, permission guard, `.sha256`, and the publish step as the last step (create, or upload with `--clobber` to an existing release; `--prerelease` for spike tags).

Step order: parse tag → check secrets → checkout → main-only guard → JDK / Gradle / SDK setup → tests + lint → decode keystore → signed build → remove keystore → verify (signer, package, version, permissions, checksum) → publish. Every guard sits before the publish step, so any failure leaves no release and no APK.

README gets a "Releasing" section; W-0004's content stays.

### Interface
- **Trigger:** `push` of tags `v*` and `spike-v*`.
- **Tag grammar:** `^(spike-)?v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$` (no leading zeros, at most 4/3/3 digits, so no arithmetic overflow and no two tags with the same version code), then X ≤ 2099 and not `0.0.0`. versionName `X.Y.Z`, versionCode `X*1000000 + Y*1000 + Z`.
- **Step `Parse tag` (id `ver`) outputs:** `name` (`X.Y.Z`), `code`, `prerelease` (`true`/`false`), `asset` (`white-noise-X.Y.Z.apk` or `white-noise-spike-X.Y.Z.apk`), `idsuffix` (`` or `.spike`), `appid` (`io.github.markotranda.whitenoise` or `io.github.markotranda.whitenoise.spike`).
- **Steps, in order:** `Parse tag`, `Check signing secrets`, checkout, `Check tag is on main`, setup-java, setup-gradle, `Install Android SDK packages`, `Unit tests and lint`, `Decode keystore`, `Build signed release APK`, `Remove keystore`, `Verify signer, package, version and permissions`, `Publish GitHub release`.
- **Failure messages, exact (`::error::` prefix, `$VAR` = the value):**
  - `Tag '$TAG' is not v<X.Y.Z> or spike-v<X.Y.Z> (no leading zeros)`
  - `Version out of range for versionCode (X<=2099, Y,Z<=999)`
  - `versionCode must be >= 1 (0.0.0 is not allowed)`
  - `Secret $NAME is missing or empty` (one line per missing secret)
  - `origin/main was not fetched` (guard can't run; exits non-zero)
  - `Tag $TAG is not on main: commit $SHA is not reachable from origin/main`
  - `Could not check whether $SHA is on main (git merge-base exit $RC)`
  - `Signer digest(s) '$DIGESTS' != pinned $WN_CERT_SHA256`
  - `APK package '$GOT' != expected '$WANT'` (exact equality of the badging `name='…'` field)
  - `APK version does not match the tag`
  - `APK requests a network permission (NF-0003.1)`
- **Outputs on GitHub:** release `<tag>` titled `<tag>`, assets `<asset>` and `<asset>.sha256`; `--prerelease` for spike tags. If the release already exists (a re-run), its assets are replaced with `--clobber` and its pre-release flag is set to match the tag (`gh release edit --prerelease=<true|false>`).
- **Secrets used:** `WN_KEYSTORE_BASE64`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_ALIAS`, `WN_KEY_PASSWORD`. Public env: `APP_ID = io.github.markotranda.whitenoise`, `WN_CERT_SHA256 = b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907`, `BUILD_TOOLS = 36.0.0`, `PROJECT_DIR = .`.

### Files
- `.github/workflows/release.yml`: new, as above.
- `README.md`: new "Releasing" section (how to cut a release: push main first, then the tag on its own, never `--tags`; a failed main guard is fixed by pushing main and re-running; the version-code formula, spike tags, main-only rule, what the workflow checks, where the keystore lives and that it must be backed up, the secret names, what to change if the key ever changes, and that asset names appear masked in run logs).
- `app/build.gradle.kts`: only if CI lint needs version-check IDs disabled (see Decisions).

### Tests
No app code changes, so the app suite only has to stay green (`./gradlew testDebugUnitTest lint assembleDebug`). The workflow is tested by:
- **Local harness (scratchpad, not committed):** extract each `run:` script from `release.yml` with PyYAML, `bash -n` them all, then run:
  - the parse-tag script: `v1.2.3` → 1.2.3 / 1002003 / not pre-release / `white-noise-1.2.3.apk` / appid without suffix; `spike-v0.0.501` → 0.0.501 / 501 / pre-release / `white-noise-spike-0.0.501.apk` / `.spike`; `v2099.999.999` passes; failures for `v0.0.0`, `v1.2`, `v1.1000.0`, `v2100.0.0`, `v1.02.3`, `v18446744073709551617.0.0`, `x1.2.3`, `v1.2.3-rc1`;
  - the main-only guard in a scratch git repo: v tag on a main commit passes, on a side-branch commit fails with the "not on main" message, spike tag on the side branch passes, and a repo with no `origin/main` fails with "origin/main was not fetched";
  - the verify script against locally built APKs signed with a throwaway keystore: wrong signer fails (pinned digest ≠ throwaway); with `WN_CERT_SHA256` set to the throwaway digest it passes; wrong `WANT_CODE` fails; a `.spike` APK verified as a `v` tag fails the package check; an APK built from a scratch copy with `INTERNET` added fails on permissions.
- **On GitHub Actions, scratch `spike-v0.0.5xx` tags (each pushed on its own):**
  - from the branch head: success, a pre-release with the APK and `.sha256`; download and check `apksigner verify --print-certs` (pinned digest), `aapt2 dump badging` (package `.spike`, version from the tag), `sha256sum -c` (AC: DL-0001.1 via spike, DL-0001.2, DL-0002.2). Then re-run the same run: it reuses the release with `--clobber`.
  - a tag on a dangling scratch commit with a misnamed keystore secret: fails at "Check signing secrets", no release (DL-0002.3, DL-0001.3).
  - a tag on a dangling scratch commit where the main-only guard is applied to spike tags too: fails at the guard with the "not on main" message (not "not fetched"), after logging the `origin/main` SHA, no release (N-0007 proven on Actions; the real `v*` path is identical code).
  - The guard's passing path can't run on Actions without a `v*` tag on main, which is W-0007's job. It is proven by the local harness, plus the logged `origin/main` SHA on Actions.
- **Repo checks:** `git ls-files` has no keystore; grep the branch diff and the run logs for the secret values (not printed) (DL-0002.1). No paid service: only GitHub-hosted runners and free actions (NF-0005.2).
- **Cleanup:** delete every scratch tag and pre-release from the remote and locally; `spike-v0.0.1` (W-0003's prototype) stays.

### Decisions
- **`HEAD` rather than `$GITHUB_SHA` for the main-only check:** equivalent on a tag push, and `HEAD` is what was actually built. *Convention.*
- **`persist-credentials: false` on checkout**, so the write-scoped `GITHUB_TOKEN` isn't left in `.git/config` while repo code (Gradle, tests) runs; only the publish step gets `GH_TOKEN`. *Convention.*
- **Leading zeros and over-long numbers are rejected** in tags, so two tags can never map to the same version code and bash arithmetic can't overflow. Applies to `spike-v*` too. *Convention.*
- **Re-runs replace the assets** (`--clobber`) and re-set the pre-release flag: re-running a failed or flaky publish is the intended way to retry. **Draft releases aren't supported**: the workflow expects either no release or a published one for the tag. *Convention.*
- **Lint version-check IDs:** if CI lint reports `GradleDependency`, `NewerVersionAvailable` or `AndroidGradlePluginVersion` (which it may, unlike local runs), those IDs get disabled in `app/build.gradle.kts`'s `lint {}` block; that is the only change allowed to that file (N-0013). *Convention.*
- **Masked asset names in logs:** the alias secret `white-noise` is masked everywhere in logs, so asset names show as `***-X.Y.Z.apk` in the run log (not in the release). The README says so; changing the alias is out of scope. *Convention.*
- **Tests and lint run in a separate step before the keystore is decoded**, without the secrets in the environment. Lint is the default `lint` task (debug variant), the same as the README and CI. *Convention.*
- **Application-ID check added** to the verify step: cheap, and it stops a spike build from ever being published as a real release or vice versa. *Convention.*
- **Scratch failure proofs use tags on dangling commits**, so the item branch holds no scratch commits. *Convention.*
- **Wrong-signer, version, package and permission guards are proven locally** with the harness rather than with one Actions run each; W-0002 already proved the wrong-signer guard on Actions (run 46292422956), and the code is unchanged. *Convention.*
- **Scratch tag numbers `spike-v0.0.5xx`**, clear of W-0002's and W-0003's. *Convention.*

### Risks
- `actions/checkout` with `fetch-depth: 0` must bring `origin/main` along on a tag push; checked on the guard's scratch run.
- Lint in CI may report version-check warnings that it doesn't locally (N-0013). If so, those IDs get disabled in `app/build.gradle.kts` (W-0004's file, kept minimal and reported).

## Result

Branch `w/W-0005-release-workflow` (3 commits, only `.github/workflows/release.yml` and `README.md`; `app/build.gradle.kts` didn't need changing, as CI lint raised no version-check warnings).

**What was built:**
- `release.yml`, based on the `proto/W-0003-noise-spike` workflow and run from the repo root.
- New on top of the proto workflow:
  - a main-only guard for `v*` tags (`fetch-depth: 0`, `persist-credentials: false`, origin/main fetch check, exit codes handled separately);
  - a `Unit tests and lint` step that runs before the keystore is decoded;
  - stricter tag parsing (no leading zeros, bounded digits);
  - an exact application-ID check;
  - re-runs set the pre-release flag again;
  - an explicit error when apksigner shows no signer.
- README "Releasing" section: how to cut a release (push main first, then one tag per push, never `--tags`), spike builds, the eight checks, masked names in logs, where the keystore lives and that it must be backed up offline, the four secret names, and what to do if the key ever changes.

**Evidence:**
- **Local harness** (scratchpad, not committed):
  - 37 cases pass and 1 is skipped. The skipped case is the merge-base internal-error branch, which can't be reached because the commit comes from `HEAD`.
  - The cases cover tag parsing, the main guard in scratch repos, and the verify step on APKs signed with a throwaway key: wrong signer, wrong version, a `.spike` APK checked as a `v` tag, and an APK with `INTERNET`.
  - Red check: against the proto workflow, 24 of 36 cases failed.
- **App suite:** `./gradlew --no-configuration-cache testDebugUnitTest lint assembleDebug` passes.
- **Actions success runs (DL-0001.1 via a spike tag, DL-0001.2):**
  - `spike-v0.0.501` (https://github.com/markotranda/white-noise/actions/runs/46301755727) succeeded and created a pre-release with the APK and its `.sha256`.
  - Checks on the downloaded APK:
    - `sha256sum -c` OK;
    - v2 scheme, single signer `CN=White Noise`, SHA-256 `b9dea39e…1ad907` (DL-0002.2);
    - package `io.github.markotranda.whitenoise.spike`, 0.0.501 / 501;
    - no permissions, 24,834 bytes.
  - The re-run (attempt 2) succeeded, replaced the assets, and kept the pre-release flag.
  - After the review fixes, `spike-v0.0.504` (https://github.com/markotranda/white-noise/actions/runs/46302521200) succeeded on the final commit `a487c3e`: same certificate, 0.0.504 / 504.
- **Actions failure runs (DL-0002.3, DL-0001.3):** each tag was on a dangling scratch commit, and neither run created a release or an APK.
  - `spike-v0.0.502`, keystore secret misnamed (https://github.com/markotranda/white-noise/actions/runs/46301838610): failed at "Check signing secrets" with `Secret WN_KEYSTORE_BASE64 is missing or empty`.
  - `spike-v0.0.503`, main guard applied to spike tags (https://github.com/markotranda/white-noise/actions/runs/46301842280): failed at "Check tag is on main" with "not on main". The run logged `origin/main -> 996d084…`, so `fetch-depth: 0` does bring main along.
- **No secrets (DL-0002.1):** the password and the keystore base64 appear 0 times in the three run logs and in the diff (counted with grep, values not printed). No keystore file is tracked.
- **No paid service (NF-0005.2):** only GitHub-hosted runners and free actions.
- **Cleanup:** scratch tags `spike-v0.0.501` to `spike-v0.0.504` and their pre-releases are deleted from the remote and locally. `spike-v0.0.1` (W-0003's) stays.

**Not yet proven:** the passing `v*` path (a normal release from a tag on main) hasn't run on Actions. It is W-0007's job. The local harness covers it, and it is the same code as the spike path apart from the flags.

**Deviations from the plan:**
- The failure proofs were made with temporary local branches, deleted afterwards, instead of plumbing. The result is the same: dangling commits, no scratch commits on the item branch.
- Two small fixes came from the build review: the explicit no-signer error, and a comment on the publish step's fallback.
- The harness had to be run with the JDK on `PATH` so that `apksigner` would work.
