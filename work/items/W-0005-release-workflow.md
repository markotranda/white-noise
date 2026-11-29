---
id: W-0005
title: Release workflow that publishes a signed APK for each version tag
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0002
covers: [DL-0001, DL-0002, NF-0005.2]
from_notes: [N-0006, N-0007, N-0010]
depends_on: [W-0004]
files: [.github/workflows/release.yml, README.md]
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
