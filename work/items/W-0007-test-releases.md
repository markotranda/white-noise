---
id: W-0007
title: Publish test releases v0.0.1 and v0.0.2 and verify them
type: build
status: todo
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
