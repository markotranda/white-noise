---
updated: 2026-11-29
---

# White Noise: Roadmap

## Where we are
sprint-0003 built M-0003 Bedtime noise: real-time white, pink and brown noise with fade-in, pause fade, crossfade and the volume slider. It plays in the background with a lock-screen control, and the main screen remembers its settings. Test release v0.0.3 is out for the on-device checks (N-0035); M-0003 is done once they pass. Next is M-0004 Sleep timer and interruptions. M-0001 still waits on the phone checks (N-0011) for Q-0002, Q-0003 and Q-0005.

## Milestones

### M-0001 Exploration  ·  waiting on device checks
**Outcome:** the public GitHub repo exists and signed CI builds are proven (pulled forward from M-0002 at sprint-0001 planning). The stack, audio approach, test strategy and APK signing are settled, and every open question has an answer: battery-light generation, 8-hour stability on One UI, alarm audibility, notification behavior.
**Covers:** Q-0001, Q-0002, Q-0003, Q-0004, Q-0005
**Sprints:** sprint-0001

### M-0002 Walking skeleton  ·  done
**Outcome:** pushing a version tag builds a signed APK of an empty dark-screen app and attaches it to a GitHub release. It sideloads onto the S24 FE, and the next release installs over it. The app has no network permission.
**Covers:** DL-0001, DL-0002, DL-0003, NF-0003, NF-0004, NF-0005
**Sprints:** sprint-0002

### M-0003 Bedtime noise  ·  current
**Outcome:** open the app, pick white, pink or brown and a volume, and press play: it fades in, keeps playing with the screen locked, can be paused from the lock screen, and remembers your settings.
**Covers:** F-0001, F-0002, F-0003, F-0004, F-0007, F-0008, F-0013, S-0001, I-0001, D-0001
**Sprints:** sprint-0003

### M-0004 Sleep timer and interruptions  ·  later
**Outcome:** set a timer and the noise fades out and stops on time. Phone calls pause and resume it, the alarm is audible over it, other apps' audio and disconnecting headphones pause it. This completes the first usable version.
**Covers:** F-0005, F-0006, F-0009, F-0010, F-0011, F-0012, I-0002
**Estimate:** ~2 sprints

### M-0005 All-night proof  ·  later
**Outcome:** a real 8-hour night plays without glitches and uses ≤5% battery, the APK is ≤10 MB, and every control works with TalkBack.
**Covers:** NF-0001, NF-0002, NF-0006, NF-0007
**Estimate:** ~1 sprint

## Not on the roadmap yet
Nothing yet.
