# Velum 0.1.7 Async Connection Implementation Plan

> **For agentic workers:** Execute task-by-task, preserving each task's tests and intent-generation semantics.

**Goal:** Build an asynchronous, cancellable connection flow for Velum 0.1.7 from `v0.1.1` without changing its network policy.

**Architecture:** Inject worker and scheduler executors into a coordinator. It performs blocking registration/probing/GoBackend state transitions on the worker, schedules handshake checks without sleeping, and hands one terminal result to callers. The main UI only submits/cancels operations and renders callback results after posting to the main looper. Global intent generations remain the authority for stale-work rejection.

**Tech Stack:** Kotlin, Android Handler/Looper, Java ExecutorService/ScheduledExecutorService, WireGuard GoBackend, JUnit.

**Spec:** `docs/specs/0.1.7-async-connection.md`

## Global Constraints

- Branch base is exactly tag `v0.1.1`; preserve its `8_000 ms` primary wait and its port/host fallback policies.
- Do not execute blocking registration, endpoint probe, GoBackend transition, disk commit, or handshake polling on the main thread.
- Do not interrupt an in-flight `VelumTunnel.up/down/restart`; cancellation is cooperative at operation boundaries.
- Success requires tunnel UP, a fresh handshake, and current intent; terminal callback is exactly once.
- Do not modify the original `/home/ubuntu/velum` preview worktree.

---

### Task 1: Baseline contract and version

**Files:**
- Modify: `version.properties`
- Create: `docs/specs/0.1.7-async-connection.md`
- Create: `docs/superpowers/plans/2026-12-04-velum-async-connection.md`
- Test: existing version/config tests if present

**Interfaces:**
- Keep default network policy values from `v0.1.1`; version name becomes `0.1.7` and version code increases exactly once.

- [ ] Confirm HEAD equals tag `v0.1.1`.
- [ ] Update `version.properties` to 0.1.7 using the repository's version convention.
- [ ] Check diff for unrelated configuration or dependency changes.

### Task 2: Scheduled handshake watcher

**Files:**
- Create: `app/src/main/java/com/rollinkxx/velum/VelumHandshakeWatcher.kt`
- Test: `app/src/test/java/com/rollinkxx/velum/VelumHandshakeWatcherTest.kt`

**Interfaces:**
- `await(context, maxWaitMs, baselineHandshakeMs, externallyCancelled, onComplete): Operation`
- `Operation.cancel()` is idempotent and suppresses later callback delivery.
- Inject a scheduler, monotonic clock, and handshake probe in tests.

- [ ] Test fresh vs stale handshake, timeout, external cancellation, cancellation before first probe, and callback exactly once.
- [ ] Implement scheduled one-shot polling (250 ms default); no `Thread.sleep` or blocking wait in watcher.
- [ ] Run focused watcher tests.

### Task 3: Async orchestration of v0.1.1 connection policy

**Files:**
- Create: `app/src/main/java/com/rollinkxx/velum/VelumAsyncConnection.kt`
- Modify: `app/src/main/java/com/rollinkxx/velum/VelumConnectionContract.kt` only for shared pure rules if necessary
- Test: `app/src/test/java/com/rollinkxx/velum/VelumAsyncConnectionTest.kt`

**Interfaces:**
- `connect(context, prefs, maxWaitMs, cancelled, callback): Operation`
- Worker executor handles each establish/probe stage; watcher performs handshake timing; callback gets one success/failure/cancel result.
- Stage progression preserves v0.1.1 order: primary → port fallbacks → verified host fallbacks (confirm exact order against v0.1.1 call site before implementation).

- [ ] Build fake stage/watchers and test stage order, timeout fallback, exception progression, cancellation, stale success, and exactly-once terminal callback.
- [ ] Implement explicit operation state with atomic terminal/cancel state and owned scheduled operation handle.
- [ ] Promote/discard pending candidates only while operation still owns the current intent.
- [ ] Run focused async coordinator tests and all contract tests.

### Task 4: Main UI integration

**Files:**
- Modify: `app/src/main/java/com/rollinkxx/velum/VelumController.kt`
- Test: controller policy tests or instrumentation tests where existing seams allow

**Interfaces:**
- Controller retains an async operation handle, cancels it on newer intent/destroy, and only updates UI from main Handler.
- Connect busy state is cleared only by the owning generation.

- [ ] Submit the connection sequence without blocking controller caller.
- [ ] Move post-connect success/failure bookkeeping into generation-guarded callback handling.
- [ ] On cancel/destroy, invalidate generation and cancel watcher; do not interrupt GoBackend mid-transition.
- [ ] Add tests for old completion not clearing new busy state or modifying UI/memo.

### Task 5: Automatic entry-point integration

**Files:**
- Modify: `app/src/main/java/com/rollinkxx/velum/BootReceiver.kt`
- Modify: `app/src/main/java/com/rollinkxx/velum/VelumTileService.kt`
- Modify: `app/src/main/java/com/rollinkxx/velum/ReconnectMonitor.kt`
- Test: existing receiver/tile/recovery tests

**Interfaces:**
- Each caller uses the shared async coordinator and keeps its own lifecycle token/claim until terminal completion.
- Boot calls `PendingResult.finish()` only after final callback and durable boot diagnostic write.

- [ ] Adapt boot and tile callbacks to their respective lifecycle and prevent service shutdown from abandoning owned completion work.
- [ ] Adapt recovery claims so the claim is released on every terminal path, including cancellation and executor rejection.
- [ ] Confirm manual disconnect/new generation prevents late completion from promoting endpoints, marking wasUp, or restarting monitor.

### Task 6: Verification and branch summary

**Files:**
- Update: `CHANGELOG.md` for the 0.1.7 behavior summary if appropriate
- Inspect: full branch diff

- [ ] Run unit tests and debug build (plus device/instrumentation tests if an emulator is available).
- [ ] Verify tag ancestry, clean diff, preserved upstream constants/fallback order, version metadata, APK package metadata if built.
- [ ] Summarize unresolved device-only lifecycle checks; do not claim real connectivity without device verification.
