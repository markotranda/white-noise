---
id: W-0002
title: Create the public GitHub repo and prove signed CI builds
type: explore
status: done
effort: medium
priority: normal
sprint: sprint-0001
covers: [Q-0004]
from_notes: []
depends_on: []
files: [.github/workflows/release.yml]
---

Answer Q-0004: how the release workflow signs the APK so that updates install over the previous version (DL-0001, DL-0002). The user agreed to create the repo now, and to prove signing in GitHub Actions.

## Steps
- Create a **public** repo `markotranda/white-noise` with `gh` (the user approved this when planning the sprint), add it as `origin` in the main checkout, and push `main`. Pushing is the only change to the main checkout this item makes, apart from its own item file.
- Generate a release keystore **outside the repo**, e.g. `~/.config/white-noise-signing/`. Put the keystore (base64) and its passwords in GitHub repository secrets. Record where the keystore lives, and that the user must back it up: losing it means updates can no longer install over the old app.
- In the scratch worktree, write a minimal Actions workflow that, on a scratch tag pushed from a scratch branch, decodes the keystore and builds a signed APK of a trivial Android app. Use W-0001's toolchain findings if they exist; otherwise use the standard `setup-java` plus Android SDK setup.
- Prove it:
  - two consecutive tagged builds are signed with the same certificate (`apksigner verify --print-certs`) (DL-0002.2)
  - removing or misnaming the secrets makes the workflow fail, rather than producing an unsigned or debug-signed APK (DL-0002.3)
  - the version name comes from the tag, and the version code increases (DL-0001 behavior 2)
- Afterwards, delete the scratch tags, branches and releases from the remote. Keep the secrets.

## Acceptance criteria
- `## Findings` describes the chosen signing approach, the secret names, where the keystore is kept, and the exact workflow steps (with a working workflow YAML), so that W-0003 and M-0002's release workflow can reuse it.
- Findings record the evidence for each "Prove it" point above (run URLs, certificate digests).
- The repo contains no keystore or passwords (DL-0002.1).

## Plan

### Approach
The repo, `origin` and the push of `main` were done by the orchestrator; this item checks they're in place and does the rest. Everything else happens in the scratch worktree on branch `explore/W-0002-ci`, which holds a copy of W-0001's `spike/` (the `compose/` module dropped from `settings.gradle.kts`) and a workflow `.github/workflows/release.yml`. A tag push runs the workflow file *at the tagged commit*, so scratch tags pushed from the scratch branch exercise it without touching `main`.

**Signing approach (answers Q-0004):** a PKCS12 release keystore generated with `keytool` in `~/.config/white-noise-signing/` (mode 700 folder, 600 files), with its passwords and alias kept in the same folder so that one folder is the whole backup. The keystore (base64) and its passwords go into four repository secrets. The workflow decodes the keystore into `$RUNNER_TEMP`, exports the `WN_*` env vars the W-0001 skeleton already reads, and runs `assembleRelease`. Three guards make a bad signature impossible to publish: (1) an explicit step that fails if any secret is empty; (2) AGP's own `validateSigningRelease` (W-0001 §7); (3) after the build, `apksigner verify --print-certs` must report exactly one signer whose SHA-256 equals the certificate digest pinned in the workflow (the digest is public, so it lives in the YAML). Only then is the GitHub release created with `gh release create` (preinstalled on runners; no third-party release action).

### Questions, how each is answered, when to stop
1. **Same certificate across builds (DL-0002.2):** push two tags from the scratch branch; each run prints `apksigner verify --print-certs` and passes the pinned-digest check. Download both APKs from their releases and compare the digests locally with `apksigner`. Stop when both match the keystore's own `keytool -list` SHA-256.
2. **Missing or misnamed secrets fail (DL-0002.3):** a scratch commit that references a misnamed secret (`secrets.WN_KEYSTORE_BASE64_MISSING`, which evaluates to empty, exactly like a removed secret), tagged and pushed: the run must fail, and no release/APK must exist for that tag. Plus one run with the guard step bypassed (env var `WN_SKIP_SECRET_CHECK` only in that scratch commit) to show AGP's `validateSigningRelease` also fails on its own. Real secrets are never deleted, so they can't be lost.
3. **Version from tag, increasing code (DL-0001 behavior 2):** the workflow parses the tag (`v<X.Y.Z>` or `spike-v<X.Y.Z>`, anything else fails), passes `-PversionName=X.Y.Z -PversionCode=X*1000000+Y*1000+Z`. Check with `aapt2 dump badging` on the downloaded APKs: names match the tags, codes increase.
4. **Pre-release path for W-0003:** one `spike-v*` tag must produce a release marked pre-release; `v*` tags a normal release.
5. **No secrets in the repo (DL-0002.1):** `git grep` the scratch branch and main for `.jks`/`.p12`/password values (checked without printing them), and `.gitignore` covers `*.jks`, `*.p12`.

Stop when all five have evidence (run URLs, digests). Then delete scratch tags, releases and the remote scratch branch; keep the secrets.

### Interface (what W-0003 / M-0002 reuse)
- Triggers: `push: tags: ['v*', 'spike-v*']`.
- Secrets: `WN_KEYSTORE_BASE64`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_ALIAS`, `WN_KEY_PASSWORD`.
- Workflow env: `PROJECT_DIR` (Gradle project folder, `spike` here, `.` later), `WN_CERT_SHA256` (pinned signer digest).
- Gradle contract (from W-0001): `-PversionName`, `-PversionCode`, env `WN_KEYSTORE_FILE`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_ALIAS`, `WN_KEY_PASSWORD`.
- Output: release named after the tag, asset `white-noise-<X.Y.Z>.apk` (spike: `white-noise-spike-<X.Y.Z>.apk`); `--prerelease` for `spike-v*`.

### Files
Scratch only: `spike/` (copy of W-0001's: compose module removed, `.gitignore` gains `*.p12` and `*.keystore`, `app/build.gradle.kts` gains blank-as-missing signing env and `appIdSuffix`), `.github/workflows/release.yml`. Outside the repo: `~/.config/white-noise-signing/` (keystore, passwords, README). GitHub: four repository secrets. Item file: Plan and `## Findings`.

### Tests
The "Prove it" runs above are the tests; the existing spike unit tests are not run in this workflow (a release workflow builds; a test workflow is later work).

### Decisions
- Repo creation and push: done by the orchestrator before this item ran. *given*
- Keystore: PKCS12, RSA 4096, validity 10000 days (about 27 years), alias `white-noise`, DN `CN=White Noise` (no personal data). PKCS12 has one password for store and key, so both password secrets hold the same value; four secrets are kept to match the W-0001 `WN_*` contract. *convention*
- Version code: `X*1000000 + Y*1000 + Z` (Y, Z ≤ 999), derived from the tag, so it increases with every higher semver and a re-run of the same tag gives the same code. `run_number` was rejected: not tied to the tag. *convention*
- Pinned-digest check in the workflow, beyond what the item asks: cheap, and turns DL-0002.2 into a guard on every release. *convention*
- Releases created with `gh release create` instead of a marketplace action: fewer third-party dependencies. Actions pinned by major version (`actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`). *convention*
- Scratch tags use visibly throwaway versions (`v0.0.91`, `v0.0.92`, `spike-v0.0.91`, `v0.0.93` for failure runs), so the real `v0.1.0` / `spike-v0.0.1` stay unused. Immutable releases are off on the repo (checked), so deleted tags could be reused anyway. *convention*
- Workflow `permissions: contents: write` only. *convention*
- *(plan review)* Blank `WN_*` values count as missing in `app/build.gradle.kts` (`takeIf { it.isNotBlank() }`): Actions gives `""` for an absent secret, not an unset variable, so W-0001's null check alone would not trigger AGP's `validateSigningRelease`. *convention*
- *(plan review)* `spike-v*` builds pass `-PappIdSuffix=.spike` (new Gradle property → `applicationIdSuffix`), so a spike installs beside the real app and the shared version-code formula can't collide (W-0001 §8 recommended the suffix). *convention*
- *(plan review)* "Reusable" means copy the file and edit its `env:` block (`PROJECT_DIR`, `WN_CERT_SHA256`), not `workflow_call`: there is one repo and one app, so a callable workflow adds indirection for nothing. *convention*
- *(plan review)* Secret hygiene: keystore stored with `base64 -w0` (single line, masked as a whole); secrets reach scripts only via `env:`; no `set -x`; `setup-gradle` with `cache-read-only: true`; `--no-configuration-cache` on the release build so no cache entry captures `WN_*` values; decoded keystore deleted in an `if: always()` step. *convention*
- *(plan review)* Re-runs: if the tag's release already exists, the workflow uploads with `--clobber` instead of failing (DL-0001 behavior 3). The release is created together with its APK in one `gh release create`, so a failed build never leaves an empty release. *convention*

### Risks
- Nothing stops a `v*` tag on a commit that isn't on `main`; scratch tests rely on that. M-0002's real workflow may want a guard (tag commit reachable from `origin/main`). Recorded for M-0002, not enforced here.
- The runner's preinstalled SDK might lack android-37.2 / build-tools 36.0.0; installed explicitly with `sdkmanager` (N-0001).
- First CI build downloads Gradle and AGP; slow but harmless.

## Findings

Scratch work is on local branch `explore/W-0002-ci` (commit `dd2bed3`; never merged; the remote copy, all scratch tags and all scratch releases were deleted afterwards). The repo `markotranda/white-noise` (public) with `origin` and `main` was set up by the orchestrator; checked: public, default branch `main`, commits use the GitHub noreply address.

### 1. Signing approach (answers Q-0004)
A single PKCS12 release keystore, kept **outside the repo**, its base64 and passwords in GitHub repository secrets. The release workflow decodes it into `$RUNNER_TEMP` (deleted again in an `if: always()` step), passes it to Gradle through the `WN_*` env vars W-0001's skeleton reads, and refuses to publish unless the APK's signer matches a pinned certificate digest.

**Keystore**
| | |
|---|---|
| Location | `~/.config/white-noise-signing/` (folder mode 700, files mode 600) |
| Files | `white-noise-release.p12` (keystore), `keystore-password.txt`, `key-alias.txt`, `README.txt` (what each file is, which secret holds what, how to re-set the secrets) |
| Type | PKCS12, RSA 4096, SHA384withRSA, validity 10000 days (until 2054-04-16) |
| Alias / DN | `white-noise` / `CN=White Noise` (no personal data) |
| Passwords | one random 32-char password; PKCS12 uses the same password for store and key |
| **Certificate SHA-256** | `b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907` |

**The user must back up the whole folder `~/.config/white-noise-signing/`** (offline: password manager and/or USB stick). The GitHub secrets can't be read back. If the folder is lost, no future APK can install over the installed app: the user would have to uninstall and lose the settings (DL-0003.2).

**Repository secrets** (set with `gh secret set`; kept after this item):
| Secret | Holds |
|---|---|
| `WN_KEYSTORE_BASE64` | `base64 -w0 white-noise-release.p12` (single line, so GitHub masks it as a whole) |
| `WN_KEYSTORE_PASSWORD` | the password |
| `WN_KEY_PASSWORD` | the same password |
| `WN_KEY_ALIAS` | `white-noise` |

Four secrets, although two hold the same value, to keep W-0001's `WN_*` contract unchanged.

### 2. Guards: how a bad release is prevented
1. **Secret check step:** fails if any of the four secrets is empty (a missing or misnamed secret evaluates to `""` in Actions, not to an unset variable).
2. **Gradle:** `app/build.gradle.kts` treats blank `WN_*` values as missing, so AGP's `validateSigningRelease` fails ("Keystore file not set for signing config release"). A corrupt/empty keystore fails in `packageRelease` instead (`KeytoolException`).
3. **Pinned signer:** after the build, `apksigner verify --print-certs` must show exactly one signer whose SHA-256 equals `WN_CERT_SHA256` in the workflow (public value). Any other key fails the run.
4. **Version check:** `aapt2 dump badging` must show the versionName/versionCode derived from the tag.
5. The release is created only in the last step, together with its APK, so every failure above leaves **no release and no APK**.

### 3. Evidence
| Proof | Run | Result |
|---|---|---|
| Signed build, `v0.0.91` | [https://github.com/markotranda/white-noise/actions/runs/46292012789](https://github.com/markotranda/white-noise/actions/runs/46292012789) | success; versionName 0.0.91, versionCode 91 |
| Signed build, `v0.0.92` | [https://github.com/markotranda/white-noise/actions/runs/46292163758](https://github.com/markotranda/white-noise/actions/runs/46292163758) | success; 0.0.92 / 92 |
| Pre-release, `spike-v0.0.91` | [https://github.com/markotranda/white-noise/actions/runs/46292166376](https://github.com/markotranda/white-noise/actions/runs/46292166376) | success; release marked pre-release (`isPrerelease: true`); package `io.github.markotranda.whitenoise.spike`, 0.0.91 / 91 |
| Final YAML (pipefail), `v0.0.96`, plus a **re-run** of the same run | [https://github.com/markotranda/white-noise/actions/runs/46292425412](https://github.com/markotranda/white-noise/actions/runs/46292425412) | success both attempts; the re-run found the existing release and replaced the assets with `--clobber` |
| Final YAML (SIGPIPE fix), `v0.0.98` | [https://github.com/markotranda/white-noise/actions/runs/46293000422](https://github.com/markotranda/white-noise/actions/runs/46293000422) | success; 0.0.98 / 98 |
| Keystore secret misnamed (`secrets.WN_KEYSTORE_BASE64_MISSING`) | [https://github.com/markotranda/white-noise/actions/runs/46292418307](https://github.com/markotranda/white-noise/actions/runs/46292418307) | **failure** at "Check signing secrets": `Secret WN_KEYSTORE_BASE64 is missing or empty`; no release |
| Same, with the secret-check step removed | [https://github.com/markotranda/white-noise/actions/runs/46292420827](https://github.com/markotranda/white-noise/actions/runs/46292420827) | **failure** in `:app:packageRelease`: `KeytoolException: Failed to read key *** from store ".../release.p12"` (empty keystore); no release |
| Password and alias secrets misnamed, check step removed | [https://github.com/markotranda/white-noise/actions/runs/46292616505](https://github.com/markotranda/white-noise/actions/runs/46292616505) | **failure** in `:app:validateSigningRelease`: `Keystore file not set for signing config release`; no release |
| Pinned digest altered (wrong key simulated) | [https://github.com/markotranda/white-noise/actions/runs/46292422956](https://github.com/markotranda/white-noise/actions/runs/46292422956) | **failure** at "Verify signer": `Signer digest(s) 'b9de…' != pinned 00de…`; no release |

**Same certificate (DL-0002.2):** all five published APKs (0.0.91, 0.0.92, spike-0.0.91, 0.0.96, 0.0.98), downloaded from their releases and checked locally with `apksigner verify --print-certs` (build-tools 37.0.0): `V2 Signer: certificate DN: CN=White Noise`, `certificate SHA-256 digest: b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907`, identical to `keytool -list` on the keystore. v2 scheme verified; the attached `.sha256` files check out.

**Missing secrets fail (DL-0002.3):** three failure runs above, each at a different guard; none produced a release or APK.

**Version from tag (DL-0001 behavior 2):** `aapt2 dump badging` on the downloaded APKs gives versionName = tag without `v`/`spike-v`, versionCode 91 → 92 → 96 → 98, increasing.

**No secrets in the repo (DL-0002.1):** no `*.jks`/`*.p12`/`*.keystore` file on `main` or the scratch branch; the password and the keystore's base64 appear nowhere in `git log -p --all`, and nowhere in the logs of all nine runs (checked by grep, values not printed). `.gitignore` covers `*.jks`, `*.p12`, `*.keystore`. GitHub masks the alias too (`***` in logs).

### 4. Gotchas found
- **GitHub starts no workflow when more than three tags are pushed in one `git push`.** Push release tags one at a time (`git push origin v1.2.3`). The first batch of four failure-test tags triggered nothing.
- A step without an explicit `shell:` runs `bash -e` **without pipefail**; the workflow sets `defaults.run.shell: bash` (`-eo pipefail`). With pipefail, `cmd | head -1` can fail on SIGPIPE, so the badging check uses `sed -n 1p`.
- The runner's preinstalled SDK needed `platforms;android-37.2` and `build-tools;36.0.0` installed explicitly (N-0001); `sdkmanager` (semicolon syntax) works there. A whole run takes about 1.5 minutes.
- Gradle's configuration cache would store the `WN_*` values in its entries, so the release build uses `--no-configuration-cache`; `setup-gradle` runs with `cache-read-only: true` on tag builds.
- Immutable releases are off on the repo, so deleted scratch tags/releases leave no trace except the Actions run history (kept as evidence).

### 5. Gradle contract (changes to W-0001's skeleton)
W-0003 and the real app need these two changes on top of W-0001's `app/build.gradle.kts`:
```kotlin
// Spike builds (spike-v* tags) install side by side with the real app: -PappIdSuffix=.spike
val appIdSuffix = providers.gradleProperty("appIdSuffix").getOrElse("")

val signingEnv = listOf("WN_KEYSTORE_FILE", "WN_KEYSTORE_PASSWORD", "WN_KEY_ALIAS", "WN_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull?.takeIf { v -> v.isNotBlank() } } // blank = missing

defaultConfig { /* ... */ applicationIdSuffix = appIdSuffix }
```
Full Gradle inputs: `-PversionName`, `-PversionCode`, `-PappIdSuffix`; env `WN_KEYSTORE_FILE`, `WN_KEYSTORE_PASSWORD`, `WN_KEY_ALIAS`, `WN_KEY_PASSWORD`. Output: `app/build/outputs/apk/release/app-release.apk`.

**Version code:** `X*1000000 + Y*1000 + Z` from tag `v<X.Y.Z>` (Y, Z ≤ 999, X ≤ 2099; `0.0.0` rejected). Same formula for `spike-v<X.Y.Z>`; the `.spike` application ID keeps the two apart, so they never update each other.

### 6. Reusable workflow (tested as is, run 46293000422)
Copy to `.github/workflows/release.yml`. To reuse: set `PROJECT_DIR` (`spike` for W-0003's spike if it lives in `spike/`, `.` when the app is at the repo root); keep `WN_CERT_SHA256` unless the key changes. Tag `v<X.Y.Z>` → release; `spike-v<X.Y.Z>` → pre-release with `.spike` application ID. Assets: `white-noise-<X.Y.Z>.apk` or `white-noise-spike-<X.Y.Z>.apk`, each with a `.sha256` file. Release notes are GitHub's `--generate-notes` placeholder; M-0002 / `project-release` can edit them.

```yaml
name: release

# v<X.Y.Z>       -> signed APK attached to a normal GitHub release
# spike-v<X.Y.Z> -> signed APK attached to a GitHub pre-release
on:
  push:
    tags: ['v*', 'spike-v*']

permissions:
  contents: write

concurrency:
  group: release-${{ github.ref_name }}
  cancel-in-progress: false

env:
  PROJECT_DIR: spike            # Gradle project folder ("." once the app lives at the repo root)
  # SHA-256 of the release signing certificate. Public, not a secret. A signed APK with
  # any other signer fails the run, so a release can never ship with a different key.
  WN_CERT_SHA256: b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907
  BUILD_TOOLS: 36.0.0

defaults:
  run:
    shell: bash               # explicit bash = -eo pipefail (the implicit default has no pipefail)

jobs:
  release:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - name: Parse tag
        id: ver
        env:
          TAG: ${{ github.ref_name }}
        run: |
          if [[ "$TAG" =~ ^(spike-)?v([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
            major=$((10#${BASH_REMATCH[2]})); minor=$((10#${BASH_REMATCH[3]})); patch=$((10#${BASH_REMATCH[4]}))
          else
            echo "::error::Tag '$TAG' is not v<X.Y.Z> or spike-v<X.Y.Z>"; exit 1
          fi
          if (( minor > 999 || patch > 999 || major > 2099 )); then
            echo "::error::Version out of range for versionCode (X<=2099, Y,Z<=999)"; exit 1
          fi
          name="$major.$minor.$patch"
          code=$(( major * 1000000 + minor * 1000 + patch ))
          if (( code < 1 )); then echo "::error::versionCode must be >= 1 (0.0.0 is not allowed)"; exit 1; fi
          if [[ -n "${BASH_REMATCH[1]}" ]]; then
            echo "prerelease=true" >> "$GITHUB_OUTPUT"; echo "asset=white-noise-spike-$name.apk" >> "$GITHUB_OUTPUT"; echo "idsuffix=.spike" >> "$GITHUB_OUTPUT"
          else
            echo "prerelease=false" >> "$GITHUB_OUTPUT"; echo "asset=white-noise-$name.apk" >> "$GITHUB_OUTPUT"; echo "idsuffix=" >> "$GITHUB_OUTPUT"
          fi
          echo "name=$name" >> "$GITHUB_OUTPUT"
          echo "code=$code" >> "$GITHUB_OUTPUT"
          echo "versionName=$name versionCode=$code"

      - name: Check signing secrets
        env:
          WN_KEYSTORE_BASE64: ${{ secrets.WN_KEYSTORE_BASE64 }}
          WN_KEYSTORE_PASSWORD: ${{ secrets.WN_KEYSTORE_PASSWORD }}
          WN_KEY_ALIAS: ${{ secrets.WN_KEY_ALIAS }}
          WN_KEY_PASSWORD: ${{ secrets.WN_KEY_PASSWORD }}
        run: |
          missing=0
          for v in WN_KEYSTORE_BASE64 WN_KEYSTORE_PASSWORD WN_KEY_ALIAS WN_KEY_PASSWORD; do
            if [[ -z "${!v}" ]]; then echo "::error::Secret $v is missing or empty"; missing=1; fi
          done
          exit $missing

      - uses: actions/checkout@v7

      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '21'

      - uses: gradle/actions/setup-gradle@v6
        with:
          cache-read-only: true

      - name: Install Android SDK packages
        run: |
          yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
          "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-37.2" "build-tools;$BUILD_TOOLS" > /dev/null

      - name: Decode keystore
        env:
          WN_KEYSTORE_BASE64: ${{ secrets.WN_KEYSTORE_BASE64 }}
        run: |
          printf '%s' "$WN_KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/release.p12"
          chmod 600 "$RUNNER_TEMP/release.p12"

      - name: Build signed release APK
        working-directory: ${{ env.PROJECT_DIR }}
        env:
          WN_KEYSTORE_FILE: ${{ runner.temp }}/release.p12
          WN_KEYSTORE_PASSWORD: ${{ secrets.WN_KEYSTORE_PASSWORD }}
          WN_KEY_ALIAS: ${{ secrets.WN_KEY_ALIAS }}
          WN_KEY_PASSWORD: ${{ secrets.WN_KEY_PASSWORD }}
          V_NAME: ${{ steps.ver.outputs.name }}
          V_CODE: ${{ steps.ver.outputs.code }}
          ID_SUFFIX: ${{ steps.ver.outputs.idsuffix }}
        run: |
          # No configuration cache: its entries would capture the WN_* values.
          ./gradlew --no-daemon --no-configuration-cache assembleRelease \
            -PversionName="$V_NAME" -PversionCode="$V_CODE" -PappIdSuffix="$ID_SUFFIX"

      - name: Remove keystore
        if: always()
        run: rm -f "$RUNNER_TEMP/release.p12"

      - name: Verify signer, version and permissions
        env:
          APK_IN: ${{ env.PROJECT_DIR }}/app/build/outputs/apk/release/app-release.apk
          ASSET: ${{ steps.ver.outputs.asset }}
          WANT_NAME: ${{ steps.ver.outputs.name }}
          WANT_CODE: ${{ steps.ver.outputs.code }}
        run: |
          BT="$ANDROID_HOME/build-tools/$BUILD_TOOLS"
          cp "$APK_IN" "$ASSET"
          "$BT/apksigner" verify --verbose --print-certs "$ASSET" | tee verify.txt
          digests=$(grep -E '^Signer #[0-9]+ certificate SHA-256 digest:' verify.txt | awk '{print $NF}')
          if [[ "$digests" != "$WN_CERT_SHA256" ]]; then
            echo "::error::Signer digest(s) '$digests' != pinned $WN_CERT_SHA256"; exit 1
          fi
          badging=$("$BT/aapt2" dump badging "$ASSET" | sed -n 1p)   # sed reads all input: no SIGPIPE under pipefail
          echo "$badging"
          [[ "$badging" == *"versionCode='$WANT_CODE'"* && "$badging" == *"versionName='$WANT_NAME'"* ]] \
            || { echo "::error::APK version does not match the tag"; exit 1; }
          "$BT/aapt2" dump permissions "$ASSET"
          sha256sum "$ASSET" | tee "$ASSET.sha256"
          ls -l "$ASSET"

      - name: Publish GitHub release
        env:
          GH_TOKEN: ${{ github.token }}
          TAG: ${{ github.ref_name }}
          ASSET: ${{ steps.ver.outputs.asset }}
          PRERELEASE: ${{ steps.ver.outputs.prerelease }}
        run: |
          flags=()
          [[ "$PRERELEASE" == "true" ]] && flags+=(--prerelease)
          if gh release view "$TAG" > /dev/null 2>&1; then
            gh release upload "$TAG" "$ASSET" "$ASSET.sha256" --clobber
          else
            gh release create "$TAG" "$ASSET" "$ASSET.sha256" --verify-tag --title "$TAG" --generate-notes "${flags[@]}"
          fi
```

### 7. Open for later
- Nothing stops a `v*` tag on a commit that isn't on `main` (the scratch tests relied on it). M-0002's release workflow may want a guard such as `git merge-base --is-ancestor "$GITHUB_SHA" origin/main` (needs `fetch-depth: 0`).
- No tests or lint run in this workflow; a CI test workflow (and NF-0004.3's emulator job) is separate work.

## Result
Explore done. Keystore generated in `~/.config/white-noise-signing/`, four repository secrets set, and a release workflow proven on GitHub Actions: same certificate across builds, failure without secrets (at three separate guards) and with a wrong key, version from the tag, pre-release for `spike-v*`, re-run safe. Deviations from the plan: the badging check was changed to avoid SIGPIPE (one extra run, v0.0.98); one extra failure run with the password/alias secrets misnamed proved the blank-as-missing Gradle change; tags had to be pushed one at a time. All scratch tags, releases and the remote scratch branch are deleted; local scratch tags deleted too (the tag namespace is shared with the main checkout); branch `explore/W-0002-ci` kept locally.
