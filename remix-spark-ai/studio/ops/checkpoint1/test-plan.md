# Checkpoint 1 verification

## Local checks

Build the supplied root with JDK 21 and the Android SDK specified by app/build.gradle.kts. Run `./gradlew :app:assembleDebug` and the Android host tests listed in the checkpoint report. Use the Firebase Auth and Firestore emulators with demo project IDs on loopback only. In studio with Node 24 and locked dependencies run `node --test --test-concurrency=1 test/*.test.mjs`. Run the two standalone emulator scripts in studio/test with the local emulator hosts configured. No service account, real user or provider key is needed.

Expect separate results for a missing API route, HTML with 200, sign-in redirect, stale session, missing invitation, denied Code policy, rate limits, disconnected provider and disabled worker. The client must not follow a redirect. No test task should upload a private repository or require a real model request.

## Physical device gate

Use the same device and the same release-like profileable variant for both revisions. Record the model, OS, active display mode, power settings, temperature, battery state, font scale, keyboard, connectivity, build and data volume. Use a test account and non-personal conversations. Keep identity, data and provider permissions unchanged. Separate offline UI runs from authorized staging. Capture a cold start, then warm starts. Repeat each scenario at least three times after warm-up and compare matching runs.

* Record idle home, drawer open/close and predictive back commit/cancel, tab switches, Hub and Projects scrolling, long cached history, keyboard, attachments, input while streaming and the share sheet. Repeat with reduced motion and TalkBack. Use 320 and 360 dp configurations with Hindi and English. Leave future Aera scenarios deferred.
* Run `node studio/ops/device-profile.mjs` with exactly one authorized device for one scenario per invocation. Redirect stdout to a local JSON file. Prompts use stderr. Optional --cold requires explicit confirmation and stops the app. Save work first. The helper reads gfxinfo and meminfo, never raw conversations. Frame stats are a finite window. Snapshot PSS is not peak memory.
* Use Macrobenchmark FrameTimingMetric and Perfetto FrameTimeline to confirm actual presentation times, active display mode, GC, main-thread stalls, memory peaks and deadline misses. Compare p50/p95/p99 and jank. Compute delivered FPS only from presented frames in continuous motion windows. Report each scenario independently. A 60 Hz cap must be reported. A 70+ result needs a measured 90/120 Hz active mode and sustained delivery. Do not infer phone FPS from software draw samples, request timing or refresh preferences.
* Save matched captures at rest, half drag, cancel and commit, with the same gesture and a recording on both builds. Host captures are useful regression evidence only. No physical phone was attached in this workspace.

## Unpaid staging gate

Follow OWNER-CONFIG.md. Verify the activated API host and the actual UID in a private staging project. Do not send credentials to a download site or follow sign-in redirects. Pair each sanitized mobile request ID with the server event. Exercise empty and non-empty authorized history, error states and denied access. Model completion, real staging, live GitHub, deployment and any operation requiring additional spend remain outside this test.
