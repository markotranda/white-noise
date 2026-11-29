---
id: sprint-0002
title: Walking skeleton
status: review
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
