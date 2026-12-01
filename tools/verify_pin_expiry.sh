#!/usr/bin/env bash
# Gerbang offline: pin yang mendekati expiration harus terlihat sebelum fail-open.
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
config="$root/app/src/main/res/xml/network_security_config.xml"
warn_days=120
fail_days=90

while [ "$#" -gt 0 ]; do
    case "$1" in
        --config)
            config="${2:?--config membutuhkan path}"
            shift 2
            ;;
        --warn-days)
            warn_days="${2:?--warn-days membutuhkan angka}"
            shift 2
            ;;
        --fail-days)
            fail_days="${2:?--fail-days membutuhkan angka}"
            shift 2
            ;;
        *)
            echo "penggunaan: $0 [--warn-days N] [--fail-days N]" >&2
            exit 2
            ;;
    esac
done

expiration=$(grep -oE 'expiration="[0-9]{4}-[0-9]{2}-[0-9]{2}"' "$config" | head -1 | cut -d'"' -f2 || true)
if [ -z "$expiration" ]; then
    echo "::error::pin-set expiration tidak ditemukan di $config"
    exit 1
fi

if ! expiration_epoch=$(date -u -d "$expiration" +%s 2>/dev/null); then
    echo "::error::tanggal expiration tidak valid: $expiration"
    exit 1
fi
now_epoch=$(date -u +%s)
days_left=$(( (expiration_epoch - now_epoch + 86399) / 86400 ))

echo "pin expiry: $expiration (sisa $days_left hari; warn<=$warn_days, fail<=$fail_days)"

if [ "$days_left" -le "$fail_days" ]; then
    echo "::error::pin-set tinggal $days_left hari; rotasi pin sekarang"
    exit 1
fi
if [ "$days_left" -le "$warn_days" ]; then
    echo "::warning::pin-set tinggal $days_left hari; jadwalkan rotasi pin"
fi
