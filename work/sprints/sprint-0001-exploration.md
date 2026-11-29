---
id: sprint-0001
title: "Exploration: stack, audio, signing, device behavior"
status: review
items: [W-0001, W-0002, W-0003]
end_commit: 1f8d9ac6c72f297479c3f81da36b40c81771c947
---

## Goal
Settle the stack, the audio approach, the test strategy and APK signing, and answer every open question (Q-0001 to Q-0005), as milestone M-0001 describes. W-0001 picks the stack and audio path (Q-0001). W-0002 creates the public GitHub repo and proves signed CI builds (Q-0004). W-0003 is a throwaway spike APK, published as a CI pre-release. The user runs it on the S24 FE to answer the on-device questions: 8-hour stability and battery (Q-0002), alarm audibility and the focus the alarm requests (Q-0003), and the notification with permission denied (Q-0005).

Agreed when planning: the JDK and Android SDK are installed under the user's home folder (no sudo). The repo is public at `markotranda/white-noise`, and the spike reaches the phone as a GitHub pre-release built by CI.

## Carry-over
None: this is the first sprint.
