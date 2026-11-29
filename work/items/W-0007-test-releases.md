---
id: W-0007
title: Publish test releases v0.0.1 and v0.0.2 and verify them
type: build
status: done
effort: low
priority: normal
sprint: sprint-0002
covers: [DL-0001.1, DL-0001.2, DL-0002.2, DL-0003.1, DL-0003.2, NF-0004.2]
from_notes: []
depends_on: [W-0005]
files: []
---

Prove the walking skeleton's delivery path end to end with two real releases from main. The user approved pushing these public test releases when planning the sprint.

## Steps
- From main as merged (which carries W-0004 and W-0005), push tag `v0.0.1` on its own, then wait for its release.
- Tag `v0.0.2` on the same or a later main commit, and push it on its own.
- Download both APKs from the releases, and check:
  - the same certificate (`apksigner verify --print-certs`, digest `b9dea39e…1ad907`)
  - version name and code 0.0.1 / 1 and 0.0.2 / 2
  - no permissions
  - checksums

## Acceptance criteria
- Both releases exist, with signed APKs and checksums attached (DL-0001.1).
- The version names match the tags (DL-0001.2). The App info part is checked by the user at the review.
- Both APKs carry the same certificate (DL-0002.2).
- The Result gives the user the review steps on the S24 FE:
  - install v0.0.1 from its release page (DL-0003.1, NF-0004.2)
  - App info shows 0.0.1
  - install v0.0.2 over it without uninstalling (DL-0003.2); App info shows 0.0.2
- The skeleton has no settings yet, so DL-0003.2's "keeps the settings" part is re-checked when F-0013 lands (M-0003).

## Plan

### Approach
No code changes. Use the release workflow from W-0005 as it stands on `origin/main`:
1. Fetch origin; confirm the latest `ci` run on main, for the commit to be tagged, is `success`.
2. Tag `v0.0.1` (lightweight, as the README shows) on the `origin/main` head, push it alone with `git push origin v0.0.1`, and watch the `release` run to completion.
3. Tag `v0.0.2` on the same commit (there is no later code commit to use), push it alone, and watch its run.
4. Download both releases' assets into the scratchpad and verify them locally with build-tools 36.0.0 and JDK 21.

### Interface
Checks per release (`<V>` = 0.0.1 / 0.0.2, expected version code 1 / 2):
- `gh release view v<V>`: not a draft, not a pre-release, assets `white-noise-<V>.apk` and `white-noise-<V>.apk.sha256`.
- `sha256sum -c white-noise-<V>.apk.sha256` is OK.
- `apksigner verify --print-certs -v`: verifies, one signer, certificate SHA-256 `b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907`.
- `aapt2 dump badging`: package `io.github.markotranda.whitenoise`, versionName `<V>`, versionCode 1 / 2, and no `uses-permission` lines.

### Files
- None. Only this item file (Plan, Result).

### Tests
None new. The checks above are the evidence. The App info and upgrade-install parts are review steps for the user on the S24 FE.

### Decisions
- Both tags on the same `origin/main` commit: *convention* (the item allows it, and there is no later code commit).
- Lightweight tags, as in the README: *convention*.

### Risks
- This is the first real run of the `v*` path on Actions (W-0005 proved only the spike path there). If it fails, no release is created. That would be reported as `BLOCKED:` and not fixed here, because this item changes no code.

## Result

No branch and no code changes. Both test releases were published from `origin/main` at `a13f2fc`. Before tagging, the `ci` run on that commit succeeded (run 46302869261).

**Releases:**
- `v0.0.1`: https://github.com/markotranda/white-noise/releases/tag/v0.0.1. Release run https://github.com/markotranda/white-noise/actions/runs/46303133632 succeeded.
- `v0.0.2`: https://github.com/markotranda/white-noise/releases/tag/v0.0.2. Release run https://github.com/markotranda/white-noise/actions/runs/46303344508 succeeded.
- Each tag was pushed on its own (`git push origin v0.0.X`). `v0.0.2` was pushed only after the `v0.0.1` run had finished. Both tags point to the same commit.
- This is the first passing run of the `v*` path on Actions, which W-0005 had left unproven.

**Verification** (assets downloaded with `gh release download`, checked with build-tools 36.0.0 and JDK 21):
- **Both releases (DL-0001.1):** not drafts and not pre-releases. Each has two assets, `white-noise-<V>.apk` (24,822 bytes) and `white-noise-<V>.apk.sha256`. `sha256sum -c` is OK for both.
- **Signing (DL-0002.2):** `apksigner verify --print-certs -v` passes for both. Each uses the v2 scheme, has 1 signer `CN=White Noise`, and its certificate SHA-256 is `b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907`. That is the same certificate for both, and it matches the pinned one.
- **Package and version (DL-0001.2):** from `aapt2 dump badging`, both are package `io.github.markotranda.whitenoise`. v0.0.1 has versionName `0.0.1` and versionCode `1`. v0.0.2 has versionName `0.0.2` and versionCode `2`.
- **Permissions:** 0 `uses-permission` entries in both.

**Review steps for the user on the S24 FE:**
1. On the phone, open https://github.com/markotranda/white-noise/releases/tag/v0.0.1 and tap `white-noise-0.0.1.apk` under Assets to download it.
2. Open the downloaded file. If Android asks, allow the browser to install unknown apps, then tap Install (DL-0003.1, NF-0004.2).
3. Go to Settings > Apps > White Noise (or long-press the icon > App info) and check that the version shows **0.0.1**.
4. Don't uninstall. Open https://github.com/markotranda/white-noise/releases/tag/v0.0.2, download `white-noise-0.0.2.apk`, open it and tap **Update**. It should install over 0.0.1 with no signature conflict (DL-0003.2).
5. Open App info again and check that the version now shows **0.0.2**.
6. DL-0003.2's "keeps the settings" part can't be checked yet, because the skeleton has no settings. It is re-checked when F-0013 lands (M-0003).

**Deviations from the plan:** none. The local `v0.0.1` and `v0.0.2` tags exist in the shared repo, matching the remote.
