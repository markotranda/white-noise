---
id: W-0002
title: Create the public GitHub repo and prove signed CI builds
type: explore
status: todo
effort: medium
priority: normal
sprint: sprint-0001
covers: [Q-0004]
from_notes: []
depends_on: []
files: []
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
