---
id: W-0013
title: CI hygiene for setup-gradle's license, the 10 MB guard, apksigner formats and a README tip
type: build
status: todo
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
