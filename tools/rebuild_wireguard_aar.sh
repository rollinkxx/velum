#!/usr/bin/env bash
# Rebuild the vendored WireGuard tunnel AAR from its immutable upstream source.
# This script is intentionally read-only: it never replaces the checked-in AAR.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM_URL="https://github.com/WireGuard/wireguard-android.git"
UPSTREAM_COMMIT="09b75c2bd37f749e2a8c85876394854113c74be7"
PATCH="$ROOT/third_party/wireguard-tunnel/foreground-service.patch"
EXPECTED_AAR="$ROOT/app/libs/tunnel-1.0.20260102-velum1.aar"
EXPECTED_SUMS="$ROOT/third_party/wireguard-tunnel/SHA256SUMS"

for command in git sha256sum; do
  command -v "$command" >/dev/null 2>&1 || {
    echo "ERROR: perintah wajib tidak tersedia: $command" >&2
    exit 2
  }
done

WORKDIR="$(mktemp -d "${TMPDIR:-/tmp}/velum-wireguard-rebuild.XXXXXX")"
trap 'rm -rf "$WORKDIR"' EXIT

echo "[1/5] Clone upstream pada commit tetap"
git clone --quiet --no-checkout --recurse-submodules "$UPSTREAM_URL" "$WORKDIR/upstream"
git -C "$WORKDIR/upstream" checkout --quiet --detach "$UPSTREAM_COMMIT"
git -C "$WORKDIR/upstream" submodule update --init --recursive --quiet
actual_commit="$(git -C "$WORKDIR/upstream" rev-parse HEAD)"
[[ "$actual_commit" == "$UPSTREAM_COMMIT" ]] || {
  echo "ERROR: commit upstream tidak cocok: $actual_commit" >&2
  exit 1
}

echo "[2/5] Verifikasi patch dapat diterapkan tanpa konflik"
git -C "$WORKDIR/upstream" apply --check "$PATCH"
git -C "$WORKDIR/upstream" apply "$PATCH"

echo "[3/5] Build AAR release dari source"
(
  cd "$WORKDIR/upstream"
  ./gradlew --no-daemon --stacktrace :tunnel:assembleRelease
)

BUILT_AAR="$WORKDIR/upstream/tunnel/build/outputs/aar/tunnel-release.aar"
[[ -s "$BUILT_AAR" ]] || {
  echo "ERROR: AAR hasil build tidak ditemukan: $BUILT_AAR" >&2
  exit 1
}

echo "[4/5] Bandingkan checksum dan byte artifact"
expected="$(awk -v path="app/libs/tunnel-1.0.20260102-velum1.aar" '$2 == path { print $1 }' "$EXPECTED_SUMS")"
actual="$(sha256sum "$BUILT_AAR" | awk '{print $1}')"
[[ -n "$expected" ]] || {
  echo "ERROR: checksum AAR tidak tercantum dalam $EXPECTED_SUMS" >&2
  exit 1
}
if [[ "$actual" != "$expected" ]]; then
  echo "MISMATCH: source rebuild=$actual, vendored=$expected" >&2
  echo "Rincian checksum per entry AAR (source vs vendored):" >&2
  if ! command -v unzip >/dev/null 2>&1; then
    echo "ERROR: unzip diperlukan untuk diagnosis entry AAR." >&2
    exit 1
  fi
  mapfile -t entries < <(unzip -Z1 "$EXPECTED_AAR" | sort)
  mapfile -t rebuilt_entries < <(unzip -Z1 "$BUILT_AAR" | sort)
  if [[ "${entries[*]}" != "${rebuilt_entries[*]}" ]]; then
    echo "Daftar entry AAR berbeda:" >&2
    diff -u <(printf '%s\\n' "${entries[@]}") <(printf '%s\\n' "${rebuilt_entries[@]}") || true
  fi
  for entry in "${entries[@]}"; do
    old_hash="$(unzip -p "$EXPECTED_AAR" "$entry" | sha256sum | awk '{print $1}')"
    new_hash="$(unzip -p "$BUILT_AAR" "$entry" | sha256sum | awk '{print $1}')"
    if [[ "$old_hash" != "$new_hash" ]]; then
      printf '  DIFF %-64s vendored=%s rebuilt=%s\\n' "$entry" "$old_hash" "$new_hash" >&2
    fi
  done
  echo "Jangan menimpa AAR otomatis; selidiki toolchain/build metadata terlebih dahulu." >&2
  exit 1
fi
cmp --silent "$BUILT_AAR" "$EXPECTED_AAR" || {
  echo "ERROR: checksum cocok tetapi byte artifact berbeda; periksa file dan path." >&2
  exit 1
}

echo "[5/5] PASS"
echo "Upstream commit : $actual_commit"
echo "AAR SHA-256     : $actual"
echo "Vendored AAR    : $EXPECTED_AAR"
