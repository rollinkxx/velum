# Velum v1.0.3 Reliability Fixes — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Complete PR #119 and deliver a verified signed v1.0.3 APK.
**Architecture:** Keep Kotlin/XML and existing WireGuard state machine; add compact landscape layout, multiline diagnostics, and a bounded primary handshake stage.
**Tech Stack:** Kotlin, Android XML, JUnit/MockK, Android instrumentation, Gradle, GitHub Actions.
**Spec:** docs/superpowers/specs/2026-12-14-velum-103-fixes-design.md

## Global Constraints
- Sole WireGuard port is UDP 2408; host failover remains; port failover stays removed.
- Dashboard must not scroll.
- Keep versionName=1.0.3 and versionCode=38 unless release policy requires change.
- Do not merge or publish while required checks fail; preserve signing identity.

## Review Focus
- Landscape/small height: controls, graph, footer stay within viewport.
- Large font/long error: full recovery guidance remains accessible.
- Unreachable primary: fallback starts within bounded time despite long overall timeout.
- Legacy cached endpoint and IPv6: normalize safely to port 2408.
- Cancellation: no next candidate starts after cancellation.

### Task 1 — Bounded host failover
Files: modify app/src/main/java/com/rollinkxx/velum/VelumAsyncConnection.kt; test app/src/test/java/com/rollinkxx/velum/VelumAsyncConnectionTest.kt.
- [ ] Add test: connect with 240000ms overall timeout; assert primary watcher receives 12000ms and primary failure starts alternate host with 7000ms.
- [ ] Run targeted test and confirm RED because current code passes 240000ms to primary watcher.
- [ ] Add PRIMARY_HANDSHAKE_WAIT_MS=12000L and use minOf(maxWaitMs, PRIMARY_HANDSHAKE_WAIT_MS) for PRIMARY stage.
- [ ] Run targeted test and full unit suite; require zero failures.
- [ ] Commit focused change.

### Task 2 — Fixed portrait and landscape dashboard
Files: modify app/src/main/res/layout/activity_main.xml; create app/src/main/res/layout-land/activity_main.xml; modify app/src/androidTest/java/com/rollinkxx/velum/MainActivityLayoutTest.kt.
- [ ] Add landscape instrumentation test asserting action, traffic cards, graph and footer remain within root bounds.
- [ ] Run test and confirm RED on current portrait-only layout.
- [ ] Add compact landscape layout with identical required view IDs and no ScrollView.
- [ ] Run portrait and landscape layout tests; require both pass.
- [ ] Commit focused change.

### Task 3 — Complete diagnostics
Files: modify both dashboard layouts and MainActivityLayoutTest.kt.
- [ ] Add instrumentation test using a long connection diagnostic; assert wrapping and no end ellipsis.
- [ ] Run test and confirm RED on current maxLines=1 behavior.
- [ ] Allow multiline message text in both layouts; allocate compact space in landscape without hiding the full message.
- [ ] Run full instrumentation suite and confirm graph/footer remain visible.
- [ ] Commit focused change.

### Task 4 — Verification and signed release
- [ ] Run unit tests, lint, debug/preview builds, instrumentation, coverage, compatibility, CodeQL and Android testing infrastructure on final PR head.
- [ ] Run VPN integration and inspect artifact evidence for registration, fresh handshake, IPv4/IPv6 routes, WARP egress and no DNS canary leak.
- [ ] Request fresh whole-branch review; resolve Critical/Important findings with regression tests.
- [ ] Confirm review threads resolved and required checks green.
- [ ] Merge PR #119 only after gates pass.
- [ ] Trigger publish-release.yml with tag v1.0.3 and publish=true.
- [ ] Verify APK version, signature, certificate fingerprint continuity, and SHA-256 manifest.
- [ ] Download all ABI APKs and deliver ZIP/direct links/checksums.