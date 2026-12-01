#!/usr/bin/env bash
# Verifikasi operasional: chain live api.cloudflareclient.com harus memuat
# minimal satu CA yang SPKI SHA-256-nya ada di network_security_config.xml.
# Membutuhkan jaringan dan openssl; tidak dijalankan di CI.
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
host="api.cloudflareclient.com"
config="$root/app/src/main/res/xml/network_security_config.xml"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

timeout 30 openssl s_client -connect "$host:443" -servername "$host" -showcerts </dev/null 2>/dev/null \
  | sed -n '/BEGIN CERTIFICATE/,/END CERTIFICATE/p' > "$work/chain.pem"
if [ ! -s "$work/chain.pem" ]; then
  echo "pin chain: FAIL (tidak ada chain dari $host)"
  exit 1
fi

awk -v dir="$work" 'BEGIN { n=0 } /BEGIN CERTIFICATE/ { n++; f=sprintf("%s/cert%02d.pem", dir, n) } { print > f }' "$work/chain.pem"
grep -oE '<pin digest="SHA-256">[^<]+' "$config" | sed 's/.*>//' | sort -u > "$work/pins.txt"
if [ ! -s "$work/pins.txt" ]; then
  echo "pin chain: FAIL (tidak ada pin SHA-256 di config)"
  exit 1
fi

found=0
for cert in "$work"/cert*.pem; do
  pin=$(openssl x509 -in "$cert" -pubkey -noout \
    | openssl pkey -pubin -outform DER \
    | openssl dgst -sha256 -binary \
    | openssl base64 -A)
  subject=$(openssl x509 -in "$cert" -noout -subject -nameopt RFC2253 2>/dev/null | sed 's/^subject=//')
  if grep -qxF "$pin" "$work/pins.txt"; then
    echo "pin chain: PASS ($subject)"
    found=1
  fi
done

if [ "$found" -eq 0 ]; then
  echo "pin chain: FAIL (tidak ada pin CA yang cocok dengan chain live)"
  exit 1
fi
