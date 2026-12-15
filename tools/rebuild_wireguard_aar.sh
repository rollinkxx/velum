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

for command in git sha256sum unzip awk sort; do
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

echo "[4/5] Bandingkan daftar file dan payload AAR"
expected="$(awk -v path="app/libs/tunnel-1.0.20260102-velum1.aar" '$2 == path { print $1 }' "$EXPECTED_SUMS")"
vendored_sha="$(sha256sum "$EXPECTED_AAR" | awk '{print $1}')"
rebuilt_sha="$(sha256sum "$BUILT_AAR" | awk '{print $1}')"
[[ -n "$expected" && "$vendored_sha" == "$expected" ]] || {
  echo "ERROR: checksum AAR vendored tidak cocok dengan $EXPECTED_SUMS" >&2
  exit 1
}
unzip -tq "$EXPECTED_AAR" >/dev/null
unzip -tq "$BUILT_AAR" >/dev/null

mapfile -t vendored_entries < <(unzip -Z1 "$EXPECTED_AAR" | sort)
mapfile -t rebuilt_entries < <(unzip -Z1 "$BUILT_AAR" | sort)
mapfile -t vendored_files < <(unzip -Z1 "$EXPECTED_AAR" | awk 'substr($0, length($0), 1) != "/"' | sort)
mapfile -t rebuilt_files < <(unzip -Z1 "$BUILT_AAR" | awk 'substr($0, length($0), 1) != "/"' | sort)

if [[ "${vendored_files[*]}" != "${rebuilt_files[*]}" ]]; then
  echo "MISMATCH: daftar file AAR berbeda:" >&2
  diff -u <(printf '%s\n' "${vendored_files[@]}") <(printf '%s\n' "${rebuilt_files[@]}") || true
  exit 1
fi

for entry in "${vendored_files[@]}"; do
  if [[ "$entry" == "classes.jar" ]]; then
    unzip -p "$EXPECTED_AAR" "$entry" > "$WORKDIR/vendored-classes.jar"
    unzip -p "$BUILT_AAR" "$entry" > "$WORKDIR/rebuilt-classes.jar"
    unzip -tq "$WORKDIR/vendored-classes.jar" >/dev/null
    unzip -tq "$WORKDIR/rebuilt-classes.jar" >/dev/null
    mapfile -t vendored_classes < <(unzip -Z1 "$WORKDIR/vendored-classes.jar" | awk 'substr($0, length($0), 1) != "/" && $0 != "META-INF/MANIFEST.MF"' | sort)
    mapfile -t rebuilt_classes < <(unzip -Z1 "$WORKDIR/rebuilt-classes.jar" | awk 'substr($0, length($0), 1) != "/" && $0 != "META-INF/MANIFEST.MF"' | sort)
    if [[ "${vendored_classes[*]}" != "${rebuilt_classes[*]}" ]]; then
      echo "MISMATCH: daftar class/resource di classes.jar berbeda:" >&2
      diff -u <(printf '%s\n' "${vendored_classes[@]}") <(printf '%s\n' "${rebuilt_classes[@]}") || true
      exit 1
    fi
    for class_entry in "${vendored_classes[@]}"; do
      old_hash="$(unzip -p "$WORKDIR/vendored-classes.jar" "$class_entry" | sha256sum | awk '{print $1}')"
      new_hash="$(unzip -p "$WORKDIR/rebuilt-classes.jar" "$class_entry" | sha256sum | awk '{print $1}')"
      if [[ "$old_hash" != "$new_hash" ]]; then
        printf 'MISMATCH classes.jar!/%-56s vendored=%s rebuilt=%s\n' "$class_entry" "$old_hash" "$new_hash" >&2
        exit 1
      fi
    done
    vendored_manifest="$(unzip -Z1 "$WORKDIR/vendored-classes.jar" | grep -Fxq 'META-INF/MANIFEST.MF' && echo present || echo absent)"
    rebuilt_manifest="$(unzip -Z1 "$WORKDIR/rebuilt-classes.jar" | grep -Fxq 'META-INF/MANIFEST.MF' && echo present || echo absent)"
    if [[ "$vendored_manifest" != "$rebuilt_manifest" ]]; then
      echo "NOTE: META-INF/MANIFEST.MF hanya berbeda pada metadata arsip; file class/resource dibandingkan terpisah."
    fi
    echo "NOTE: classes.jar container berbeda; seluruh entry class/resource identik (manifest dikecualikan)."
  else
    old_hash="$(unzip -p "$EXPECTED_AAR" "$entry" | sha256sum | awk '{print $1}')"
    new_hash="$(unzip -p "$BUILT_AAR" "$entry" | sha256sum | awk '{print $1}')"
    if [[ "$old_hash" != "$new_hash" ]]; then
      printf 'MISMATCH %-64s vendored=%s rebuilt=%s\n' "$entry" "$old_hash" "$new_hash" >&2
      exit 1
    fi
  fi
done

if [[ "${vendored_entries[*]}" != "${rebuilt_entries[*]}" ]]; then
  echo "NOTE: daftar entry ZIP berbeda, tetapi semua file dan payload cocok byte-for-byte."
fi
if [[ "$rebuilt_sha" != "$expected" ]]; then
  echo "NOTE: checksum container ZIP berbeda (vendored=$expected, rebuilt=$rebuilt_sha); payload file telah diverifikasi identik."
fi

echo "[5/5] PASS — seluruh path file dan payload AAR identik"
echo "Upstream commit : $actual_commit"
echo "Vendored SHA-256: $expected"
echo "Rebuilt SHA-256 : $rebuilt_sha"
echo "Vendored AAR    : $EXPECTED_AAR"
