# Velum v1.0.3 Reliability Design

## Intent
Complete the approved fixed dashboard and UDP 2408-only behavior with bounded alternate-host failover.

## Goals
- Fixed dashboard without scrolling in portrait and landscape.
- Complete connection diagnostics remain readable.
- Button/status colors: neutral disconnected, gold connecting, green connected, red disconnecting.
- Only UDP 2408 is used; alternate hosts remain allowed.
- A failed primary handshake advances to alternate hosts within a bounded time.
- Ship v1.0.3 / versionCode 38 as a signed APK after all required checks.

## Non-goals
- No reintroduction of deferred settings/actions.
- No port fallback, protocol redesign, or new dependency without evidence.
- No claim of OEM physical-device coverage from emulator tests.

## Approaches
Dashboard: (1) compact landscape resource plus wrapped diagnostics — selected; (2) force portrait — rejected because it avoids rather than solves landscape; (3) scroll view — rejected because it violates no-scroll.
Handshake: (1) bound primary handshake wait then try ranked alternate hosts on 2408 — selected; (2) wait entire caller timeout — rejected because a dead primary blocks failover; (3) restore alternate ports — rejected by user decision.

## Design
- Add compact layout-land/activity_main.xml with same view IDs; no ScrollView.
- Allow message text to wrap and remain complete; balance compact message area against graph height.
- Bound primary handshake wait to min(overall timeout, 12 seconds); keep alternate host verification at 7 seconds.
- Add regression tests for landscape bounds, long messages, long-timeout primary failover, cancellation, and port normalization.
- Keep versionName=1.0.3 and versionCode=38 unless release policy requires change.

## Acceptance
- Unit, instrumentation, lint, compatibility, CodeQL, infrastructure and VPN integration checks all pass on final PR head.
- VPN evidence confirms fresh handshake, dual-stack routing, WARP egress and no DNS canary leak.
- Review findings resolved; merge; publish v1.0.3 through signed-release workflow; verify APK signature and unchanged certificate fingerprint.