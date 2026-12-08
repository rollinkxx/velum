#!/usr/bin/env bash
# Gerbang kebijakan certificate pinning.
#
# Dua mode, dipilih dari ada/tidaknya atribut `expiration` pada <pin-set>:
#
# 1. Tanpa `expiration` (kebijakan sejak 2026-12-08): pin berlaku tanpa batas
#    (fail-closed). Tidak ada tanggal untuk diperiksa, jadi gate memeriksa bahwa
#    pin benar-benar ada dan berbentuk SHA-256 Base64 yang sah. Rotasi menjadi
#    tugas operasional: `tools/verify_pin_chain.sh` dijalankan mingguan oleh
#    `.github/workflows/pin-rotation.yml`.
# 2. Dengan `expiration`: perilaku lama dipertahankan (warn <=120 hari, fail
#    <=90 hari) agar cabang lama/percobaan tidak kehilangan pengamanannya.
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
            echo "penggunaan: $0 [--config PATH] [--warn-days N] [--fail-days N]" >&2
            exit 2
            ;;
    esac
done

if [ ! -f "$config" ]; then
    echo "::error::config tidak ditemukan: $config"
    exit 1
fi

pins=$(grep -oE '<pin digest="SHA-256">[^<]+</pin>' "$config" | sed -E 's/.*>([^<]+)<.*/\1/' || true)
pin_count=$(printf '%s\n' "$pins" | grep -c . || true)
if [ "${pin_count:-0}" -lt 1 ]; then
    echo "::error::pin-set tidak memuat pin SHA-256 di $config"
    exit 1
fi

# SHA-256 = 32 byte -> Base64 selalu 44 karakter dan berakhir dengan '='.
invalid=$(printf '%s\n' "$pins" | awk 'length($0) != 44 || $0 !~ /=$/ {print}')
if [ -n "$invalid" ]; then
    echo "::error::pin SHA-256 tidak berbentuk Base64 32-byte: $invalid"
    exit 1
fi

expiration=$(grep -oE 'expiration="[0-9]{4}-[0-9]{2}-[0-9]{2}"' "$config" | head -1 | cut -d'"' -f2 || true)
if [ -z "$expiration" ]; then
    echo "pin policy: tanpa expiration -> pin berlaku tanpa batas (fail-closed)"
    echo "pin policy: $pin_count pin SHA-256 terpasang; rotasi operasional via pin-rotation.yml"
    exit 0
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
