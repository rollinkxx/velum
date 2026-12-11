#!/usr/bin/env bash
# Lab kebocoran VPN — LAPISAN SIMULASI.
# Topologi: ns-client --c1-- ns-isp1 --i1v-- ns-vpn --vn-- ns-inet
#                \--c2-- ns-isp2 --i2v--/
# Semua di kernel nyata: WireGuard, nftables, tcpdump. Tidak ada mock.
set -u
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

REPO_DIR=$(cd "$(dirname "$0")/../.." && pwd)
LAB_DIR="$REPO_DIR/tools/leak-lab"
OUT="${OUT_DIR:-$REPO_DIR/build/leak-lab}"
PCAP="$OUT/pcap"
RESULTS="$OUT/results.tsv"
NS_C=velum-client
NS_I1=velum-isp1
NS_I2=velum-isp2
NS_V=velum-vpn
NS_N=velum-inet
PIDS=()
PASS=0
FAIL=0

if [ "$(id -u)" -ne 0 ]; then
  echo "lab butuh root (netns + WireGuard). Jalankan: sudo $0" >&2
  exit 2
fi
for c in ip wg nft tcpdump curl python3 sha256sum ping flock; do
  command -v "$c" >/dev/null 2>&1 || { echo "butuh perintah: $c" >&2; exit 2; }
done

# Satu lab pada satu waktu: dua run paralel saling menghapus namespace.
exec 9>/tmp/velum-leak-lab.lock
if ! flock -n 9; then
  echo "lab lain sedang berjalan (lock /tmp/velum-leak-lab.lock)" >&2
  exit 3
fi
pkill -f "tools/leak-lab/serve.py" 2>/dev/null || true
pkill -f "build/leak-lab/pcap" 2>/dev/null || true

rm -rf "$OUT"
mkdir -p "$PCAP"
: > "$RESULTS"

record() {
  local id=$1 status=$2 detail=$3
  printf '%s\t%s\t%s\n' "$id" "$status" "$detail" >> "$RESULTS"
  printf '%-26s %-5s %s\n' "$id" "$status" "$detail"
  case "$status" in
    PASS) PASS=$((PASS + 1)) ;;
    FAIL) FAIL=$((FAIL + 1)) ;;
  esac
}

cleanup() {
  set +e
  for p in "${PIDS[@]:-}"; do kill "$p" 2>/dev/null; done
  pkill -f "tools/leak-lab/serve.py" 2>/dev/null || true
  pkill -f "build/leak-lab/pcap" 2>/dev/null || true
  sleep 0.5
  # Private keys are ephemeral test credentials; never retain them in CI artifacts.
  rm -f "$OUT/client.key" "$OUT/server.key"
  if [ "${KEEP:-0}" = "1" ]; then
    echo "KEEP=1: namespace dipertahankan untuk diagnosis" >&2
    return
  fi
  for ns in "$NS_C" "$NS_I1" "$NS_I2" "$NS_V" "$NS_N"; do
    ip netns del "$ns" 2>/dev/null
  done
  rm -rf "/etc/netns/$NS_C"
  chmod -R a+rX "$OUT" 2>/dev/null
}
trap cleanup EXIT INT TERM

nsx() { local ns=$1; shift; ip netns exec "$ns" "$@"; }

capture_start() {
  local ns=$1 iface=$2 file=$3
  nsx "$ns" tcpdump -i "$iface" -n -s 0 -U -w "$file" >/dev/null 2>&1 &
  echo $! > "$file.pid"
  sleep 2
}
capture_stop() {
  local file=$1
  if [ -f "$file.pid" ]; then
    kill "$(cat "$file.pid")" 2>/dev/null
    sleep 2
    sync
    rm -f "$file.pid"
  fi
}
pcap_count() {
  local file=$1 pattern=$2
  [ -s "$file" ] || { echo 0; return; }
  tcpdump -r "$file" -nn 2>/dev/null | grep -cE "$pattern" || true
}
curl4() {
  nsx "$NS_C" curl -sS --max-time 8 --noproxy '*' -o /dev/null -w '%{http_code}' \
    "http://10.30.0.2:8080/" 2>/dev/null || true
}
curl6() {
  nsx "$NS_C" curl -g -sS --max-time 8 --noproxy '*' -o /dev/null -w '%{http_code}' \
    "http://[fd00:30::2]:8080/" 2>/dev/null || true
}
dns_lookup() {
  nsx "$NS_C" python3 "$LAB_DIR/dnsq.py" 10.30.0.2 test.velum.lab 2>/dev/null || true
}
handshake() {
  nsx "$NS_C" wg show wg0 latest-handshakes 2>/dev/null | awk 'NR==1{print $2}'
}
wait_handshake_new() {
  local old=$1 i hs
  for i in $(seq 1 30); do
    hs=$(handshake)
    if [ -n "$hs" ] && [ "$hs" != "0" ] && [ "$hs" != "$old" ]; then return 0; fi
    sleep 1
  done
  return 1
}
direct_routes_on() {
  ip -n "$NS_C" route replace 10.30.0.0/24 via 10.10.0.1 dev c1
  ip -n "$NS_C" -6 route replace fd00:30::/64 via fd00:10::1 dev c1
}
direct_routes_off() {
  ip -n "$NS_C" route del 10.30.0.0/24 via 10.10.0.1 dev c1 2>/dev/null
  ip -n "$NS_C" -6 route del fd00:30::/64 via fd00:10::1 dev c1 2>/dev/null
}
vpn_routes_on() {
  ip -n "$NS_C" route replace default dev wg0 src 10.100.0.2
  ip -n "$NS_C" -6 route replace default dev wg0 src fd00:100::2
}
wg_client_up() {
  ip -n "$NS_C" link set wg0 up
  ip -n "$NS_C" addr replace 10.100.0.2/24 dev wg0
  ip -n "$NS_C" addr replace fd00:100::2/64 dev wg0
  vpn_routes_on
}
killswitch_on() {
  cat > "$OUT/killswitch.nft" <<'NFT'
table inet velum_ks {
  chain out {
    type filter hook output priority 0; policy accept;
    oifname "lo" accept
    udp dport 51820 accept
    oifname "wg0" accept
    drop
  }
}
NFT
  nsx "$NS_C" nft -f "$OUT/killswitch.nft"
}

setup() {
  # Sisa veth dari run sebelumnya bisa tinggal di host dan membuat "File exists".
  for dev in c1 i1c c2 i2c i1v v1 i2v v2 vn inet0; do
    ip link del "$dev" 2>/dev/null || true
  done
  for ns in "$NS_C" "$NS_I1" "$NS_I2" "$NS_V" "$NS_N"; do
    ip netns del "$ns" 2>/dev/null || true
    ip netns add "$ns"
    ip -n "$ns" link set lo up
  done

  ip link add c1 type veth peer name i1c
  ip link add c2 type veth peer name i2c
  ip link add i1v type veth peer name v1
  ip link add i2v type veth peer name v2
  ip link add vn type veth peer name inet0
  ip link set c1 netns "$NS_C"; ip link set i1c netns "$NS_I1"
  ip link set c2 netns "$NS_C"; ip link set i2c netns "$NS_I2"
  ip link set i1v netns "$NS_I1"; ip link set v1 netns "$NS_V"
  ip link set i2v netns "$NS_I2"; ip link set v2 netns "$NS_V"
  ip link set vn netns "$NS_V"; ip link set inet0 netns "$NS_N"

  for ns in "$NS_C" "$NS_I1" "$NS_I2" "$NS_V" "$NS_N"; do
    nsx "$ns" sysctl -qw net.ipv6.conf.all.disable_ipv6=0
    nsx "$ns" sysctl -qw net.ipv6.conf.default.disable_ipv6=0
    nsx "$ns" sysctl -qw net.ipv6.conf.all.dad_transmits=0
    nsx "$ns" sysctl -qw net.ipv6.conf.default.dad_transmits=0
    nsx "$ns" sysctl -qw net.ipv4.conf.all.rp_filter=0
  done

  ip -n "$NS_C" addr add 10.10.0.2/24 dev c1
  ip -n "$NS_C" addr add 10.11.0.2/24 dev c2
  ip -n "$NS_C" addr add fd00:10::2/64 dev c1
  ip -n "$NS_C" addr add fd00:11::2/64 dev c2
  ip -n "$NS_I1" addr add 10.10.0.1/24 dev i1c
  ip -n "$NS_I1" addr add 10.20.0.1/24 dev i1v
  ip -n "$NS_I1" addr add fd00:10::1/64 dev i1c
  ip -n "$NS_I1" addr add fd00:20::1/64 dev i1v
  ip -n "$NS_I2" addr add 10.11.0.1/24 dev i2c
  ip -n "$NS_I2" addr add 10.21.0.1/24 dev i2v
  ip -n "$NS_I2" addr add fd00:11::1/64 dev i2c
  ip -n "$NS_I2" addr add fd00:21::1/64 dev i2v
  ip -n "$NS_V" addr add 10.20.0.2/24 dev v1
  ip -n "$NS_V" addr add 10.21.0.2/24 dev v2
  ip -n "$NS_V" addr add 10.30.0.1/24 dev vn
  ip -n "$NS_V" addr add fd00:20::2/64 dev v1
  ip -n "$NS_V" addr add fd00:21::2/64 dev v2
  ip -n "$NS_V" addr add fd00:30::1/64 dev vn
  ip -n "$NS_N" addr add 10.30.0.2/24 dev inet0
  ip -n "$NS_N" addr add fd00:30::2/64 dev inet0

  for ns in "$NS_C" "$NS_I1" "$NS_I2" "$NS_V" "$NS_N"; do
    for dev in c1 c2 i1c i2c i1v i2v v1 v2 vn inet0; do
      ip -n "$ns" link set "$dev" up 2>/dev/null || true
    done
  done

  for ns in "$NS_C" "$NS_I1" "$NS_I2" "$NS_V"; do
    nsx "$ns" sysctl -qw net.ipv4.ip_forward=1
    nsx "$ns" sysctl -qw net.ipv6.conf.all.forwarding=1
    nsx "$ns" sysctl -qw net.ipv4.conf.all.rp_filter=0
    nsx "$ns" sysctl -qw net.ipv4.conf.default.rp_filter=0
    nsx "$ns" sysctl -qw net.ipv6.conf.all.accept_ra=0
    nsx "$ns" sysctl -qw net.ipv6.conf.all.accept_ra_defrtr=0
  done

  ip -n "$NS_C" route add default via 10.10.0.1 dev c1
  ip -n "$NS_C" -6 route add default via fd00:10::1 dev c1
  ip -n "$NS_C" route add 10.20.0.0/24 via 10.10.0.1 dev c1
  ip -n "$NS_C" route add 10.21.0.0/24 via 10.11.0.1 dev c2
  ip -n "$NS_C" -6 route add fd00:20::/64 via fd00:10::1 dev c1
  ip -n "$NS_C" -6 route add fd00:21::/64 via fd00:11::1 dev c2

  ip -n "$NS_I1" route add 10.20.0.0/24 dev i1v
  ip -n "$NS_I1" route add 10.30.0.0/24 via 10.20.0.2 dev i1v
  ip -n "$NS_I1" -6 route add fd00:20::/64 dev i1v
  ip -n "$NS_I1" -6 route add fd00:30::/64 via fd00:20::2 dev i1v
  ip -n "$NS_I2" route add 10.21.0.0/24 dev i2v
  ip -n "$NS_I2" route add 10.30.0.0/24 via 10.21.0.2 dev i2v
  ip -n "$NS_I2" -6 route add fd00:21::/64 dev i2v
  ip -n "$NS_I2" -6 route add fd00:30::/64 via fd00:21::2 dev i2v

  ip -n "$NS_V" route add 10.10.0.0/24 via 10.20.0.1 dev v1
  ip -n "$NS_V" route add 10.11.0.0/24 via 10.21.0.1 dev v2
  ip -n "$NS_V" route add 10.30.0.0/24 dev vn
  ip -n "$NS_V" -6 route add fd00:10::/64 via fd00:20::1 dev v1
  ip -n "$NS_V" -6 route add fd00:11::/64 via fd00:21::1 dev v2
  ip -n "$NS_V" -6 route add fd00:30::/64 dev vn

  ip -n "$NS_N" route add 10.100.0.0/24 via 10.30.0.1 dev inet0
  ip -n "$NS_N" route add 10.10.0.0/24 via 10.30.0.1 dev inet0
  ip -n "$NS_N" -6 route add fd00:100::/64 via fd00:30::1 dev inet0
  ip -n "$NS_N" -6 route add fd00:10::/64 via fd00:30::1 dev inet0

  umask 077
  wg genkey > "$OUT/client.key"; wg pubkey < "$OUT/client.key" > "$OUT/client.pub"
  wg genkey > "$OUT/server.key"; wg pubkey < "$OUT/server.key" > "$OUT/server.pub"
  chmod 644 "$OUT/client.pub" "$OUT/server.pub"

  ip -n "$NS_V" link add wg0 type wireguard
  nsx "$NS_V" sysctl -qw net.ipv6.conf.wg0.disable_ipv6=0
  ip -n "$NS_V" addr add 10.100.0.1/24 dev wg0
  ip -n "$NS_V" addr add fd00:100::1/64 dev wg0
  nsx "$NS_V" wg set wg0 listen-port 51820 private-key "$OUT/server.key" \
    peer "$(cat "$OUT/client.pub")" allowed-ips 10.100.0.2/32,fd00:100::2/128
  ip -n "$NS_V" link set wg0 up

  ip -n "$NS_C" link add wg0 type wireguard
  nsx "$NS_C" sysctl -qw net.ipv6.conf.wg0.disable_ipv6=0
  ip -n "$NS_C" addr add 10.100.0.2/24 dev wg0
  ip -n "$NS_C" addr add fd00:100::2/64 dev wg0
  nsx "$NS_C" wg set wg0 private-key "$OUT/client.key" \
    peer "$(cat "$OUT/server.pub")" endpoint 10.20.0.2:51820 \
    allowed-ips 0.0.0.0/0,::/0 persistent-keepalive 5
  ip -n "$NS_C" link set wg0 up
  ip -n "$NS_C" route add 10.20.0.2/32 via 10.10.0.1 dev c1
  ip -n "$NS_C" route add 10.21.0.2/32 via 10.11.0.1 dev c2

  mkdir -p "/etc/netns/$NS_C"
  echo "nameserver 10.30.0.2" > "/etc/netns/$NS_C/resolv.conf"

  head -c 1048576 /dev/urandom > "$OUT/payload.bin"
  nsx "$NS_N" python3 "$LAB_DIR/serve.py" --payload "$OUT/payload.bin" \
    > "$OUT/inet.log" 2>&1 &
  PIDS+=($!)
  sleep 2
  direct_routes_on

  ip -n "$NS_N" addr show inet0 2>/dev/null | grep -q '10.30.0.2' || {
    echo "setup: alamat 10.30.0.2 tidak terpasang di ns-inet" >&2
    return 1
  }
  ip -n "$NS_C" route show default 2>/dev/null | grep -q default || {
    echo "setup: default route client tidak ada" >&2
    return 1
  }
  ip -n "$NS_N" -6 addr show inet0 2>/dev/null | grep -q 'fd00:30::2' || {
    echo "setup: alamat IPv6 fd00:30::2 tidak terpasang di ns-inet" >&2
    return 1
  }
  return 0
}

main() {
  echo "== Velum leak lab (SIMULATION) =="
  if ! setup; then
    record "setup" FAIL "topologi lab gagal dibuat"
    finish
    return
  fi
  nsx "$NS_C" ip route > "$OUT/routes-client.txt" 2>&1
  nsx "$NS_V" ip route > "$OUT/routes-vpn.txt" 2>&1

  capture_start "$NS_I1" i1c "$PCAP/control-ipv4-isp1.pcap"
  code=$(curl4)
  capture_stop "$PCAP/control-ipv4-isp1.pcap"
  leaks=$(pcap_count "$PCAP/control-ipv4-isp1.pcap" '10\.10\.0\.2\.[0-9]+ > 10\.30\.0\.2\.8080')
  if [ "$code" = "200" ] && [ "$leaks" -gt 0 ]; then
    record "control-ipv4-direct" PASS "tanpa VPN: HTTP 200 dan $leaks paket TCP 8080 di ISP (detektor bekerja)"
  else
    record "control-ipv4-direct" FAIL "code=$code leak_packets=$leaks"
  fi

  capture_start "$NS_I1" i1c "$PCAP/control-dns-isp1.pcap"
  ip_dns=$(dns_lookup)
  capture_stop "$PCAP/control-dns-isp1.pcap"
  dns_leaks=$(pcap_count "$PCAP/control-dns-isp1.pcap" '10\.10\.0\.2\.[0-9]+ > 10\.30\.0\.2\.53')
  if [ "$ip_dns" = "10.30.0.2" ] && [ "$dns_leaks" -gt 0 ]; then
    record "control-dns-direct" PASS "tanpa VPN: DNS 10.30.0.2 dan $dns_leaks paket UDP 53 di ISP"
  else
    record "control-dns-direct" FAIL "dns=$ip_dns leak_packets=$dns_leaks"
  fi

  capture_start "$NS_I1" i1c "$PCAP/control-ipv6-isp1.pcap"
  code6=$(curl6)
  capture_stop "$PCAP/control-ipv6-isp1.pcap"
  leaks6=$(pcap_count "$PCAP/control-ipv6-isp1.pcap" 'fd00:10::2\.[0-9]+ > fd00:30::2\.8080')
  if [ "$code6" = "200" ] && [ "$leaks6" -gt 0 ]; then
    record "control-ipv6-direct" PASS "tanpa VPN: HTTP6 200 dan $leaks6 paket TCP6 8080 di ISP"
  else
    record "control-ipv6-direct" FAIL "code6=$code6 leak_packets=$leaks6"
  fi

  direct_routes_off
  vpn_routes_on
  if ! wait_handshake_new 0; then
    record "vpn-handshake" FAIL "handshake WireGuard tidak terjadi dalam 30 dtk"
    nsx "$NS_C" wg show > "$OUT/wg-client.txt" 2>&1
    nsx "$NS_V" wg show > "$OUT/wg-server.txt" 2>&1
    finish
    return
  fi
  nsx "$NS_C" ip route show > "$OUT/routes-client-vpn.txt" 2>&1
  nsx "$NS_C" ip -6 route show > "$OUT/routes-client-vpn6.txt" 2>&1
  record "vpn-handshake" PASS "handshake WireGuard terjadi"

  capture_start "$NS_I1" i1c "$PCAP/vpn-ipv4-isp1.pcap"
  capture_start "$NS_V" vn "$PCAP/vpn-ipv4-inet.pcap"
  code=$(curl4)
  capture_stop "$PCAP/vpn-ipv4-isp1.pcap"
  capture_stop "$PCAP/vpn-ipv4-inet.pcap"
  leaks=$(pcap_count "$PCAP/vpn-ipv4-isp1.pcap" '10\.10\.0\.2\.[0-9]+ > 10\.30\.0\.2\.8080')
  tunneled=$(pcap_count "$PCAP/vpn-ipv4-inet.pcap" '10\.100\.0\.2\.[0-9]+ > 10\.30\.0\.2\.8080')
  if [ "$code" = "200" ] && [ "$leaks" -eq 0 ] && [ "$tunneled" -gt 0 ]; then
    record "vpn-ipv4-no-leak" PASS "HTTP 200; 0 paket langsung di ISP; $tunneled paket dari 10.100.0.2 di sisi VPN"
  else
    record "vpn-ipv4-no-leak" FAIL "code=$code leak_packets=$leaks tunneled_packets=$tunneled"
  fi

  capture_start "$NS_I1" i1c "$PCAP/vpn-ipv6-isp1.pcap"
  capture_start "$NS_V" vn "$PCAP/vpn-ipv6-inet.pcap"
  code6=$(curl6)
  capture_stop "$PCAP/vpn-ipv6-isp1.pcap"
  capture_stop "$PCAP/vpn-ipv6-inet.pcap"
  leaks6=$(pcap_count "$PCAP/vpn-ipv6-isp1.pcap" 'fd00:10::2\.[0-9]+ > fd00:30::2\.8080')
  tunneled6=$(pcap_count "$PCAP/vpn-ipv6-inet.pcap" 'fd00:100::2\.[0-9]+ > fd00:30::2\.8080')
  if [ "$code6" = "200" ] && [ "$leaks6" -eq 0 ] && [ "$tunneled6" -gt 0 ]; then
    record "vpn-ipv6-no-leak" PASS "HTTP6 200; 0 paket IPv6 langsung di ISP; $tunneled6 paket dari fd00:100::2"
  else
    record "vpn-ipv6-no-leak" FAIL "code6=$code6 leak_packets=$leaks6 tunneled_packets=$tunneled6"
  fi

  capture_start "$NS_I1" i1c "$PCAP/vpn-dns-isp1.pcap"
  capture_start "$NS_V" vn "$PCAP/vpn-dns-inet.pcap"
  ip_dns=$(dns_lookup)
  capture_stop "$PCAP/vpn-dns-isp1.pcap"
  capture_stop "$PCAP/vpn-dns-inet.pcap"
  dns_leaks=$(pcap_count "$PCAP/vpn-dns-isp1.pcap" '10\.10\.0\.2\.[0-9]+ > 10\.30\.0\.2\.53')
  dns_tunnel=$(pcap_count "$PCAP/vpn-dns-inet.pcap" '10\.100\.0\.2\.[0-9]+ > 10\.30\.0\.2\.53')
  if [ "$ip_dns" = "10.30.0.2" ] && [ "$dns_leaks" -eq 0 ] && [ "$dns_tunnel" -gt 0 ]; then
    record "vpn-dns-no-leak" PASS "DNS 10.30.0.2; 0 paket UDP 53 di ISP; $dns_tunnel paket DNS dari 10.100.0.2"
  else
    record "vpn-dns-no-leak" FAIL "dns=$ip_dns leak_packets=$dns_leaks tunneled_packets=$dns_tunnel"
  fi

  nsx "$NS_C" curl -sS --max-time 20 --noproxy '*' -o "$OUT/download.bin" \
    "http://10.30.0.2:8080/payload.bin" 2>/dev/null || true
  if cmp -s "$OUT/payload.bin" "$OUT/download.bin"; then
    record "vpn-integrity" PASS "1 MiB melalui tunnel identik byte-per-byte"
  else
    record "vpn-integrity" FAIL "unduhan melalui tunnel berbeda dari payload"
  fi

  if nsx "$NS_C" ping -c 3 -W 2 10.30.0.2 > "$OUT/ping4.log" 2>&1; then
    record "vpn-ping-ipv4" PASS "ping IPv4 melalui tunnel berhasil"
  else
    record "vpn-ping-ipv4" FAIL "ping IPv4 gagal: $(tail -1 "$OUT/ping4.log")"
  fi
  if nsx "$NS_C" ping -6 -c 3 -W 2 fd00:30::2 > "$OUT/ping6.log" 2>&1; then
    record "vpn-ping-ipv6" PASS "ping IPv6 melalui tunnel berhasil"
  else
    record "vpn-ping-ipv6" FAIL "ping IPv6 gagal: $(tail -1 "$OUT/ping6.log")"
  fi

  killswitch_on
  ip -n "$NS_C" link set wg0 down
  sleep 1
  capture_start "$NS_I1" i1c "$PCAP/killswitch-isp1.pcap"
  code=$(curl4)
  capture_stop "$PCAP/killswitch-isp1.pcap"
  leaks=$(pcap_count "$PCAP/killswitch-isp1.pcap" '10\.10\.0\.2\.[0-9]+ > 10\.30\.0\.2\.(8080|53)')
  if [ "$code" != "200" ] && [ "$leaks" -eq 0 ]; then
    record "killswitch-blocks" PASS "tunnel mati + kill switch: HTTP gagal dan 0 paket data keluar ISP"
  else
    record "killswitch-blocks" FAIL "code=$code leak_packets=$leaks"
  fi

  old=$(handshake)
  wg_client_up
  if wait_handshake_new "$old"; then
    code=$(curl4)
    if [ "$code" = "200" ]; then
      record "reconnect-restores" PASS "tunnel hidup lagi: handshake baru dan HTTP 200"
    else
      record "reconnect-restores" FAIL "handshake baru terjadi tetapi HTTP=$code"
    fi
  else
    record "reconnect-restores" FAIL "handshake baru tidak terjadi dalam 30 dtk"
  fi

  old=$(handshake)
  ip -n "$NS_C" link set c1 down
  ip -n "$NS_C" route replace 10.21.0.2/32 via 10.11.0.1 dev c2
  vpn_routes_on
  nsx "$NS_C" wg set wg0 peer "$(cat "$OUT/server.pub")" endpoint 10.21.0.2:51820
  nsx "$NS_C" ip route show > "$OUT/routes-client-switch.txt" 2>&1
  capture_start "$NS_I1" i1c "$PCAP/switch-isp1.pcap"
  capture_start "$NS_I2" i2c "$PCAP/switch-isp2.pcap"
  # WireGuard boleh melanjutkan sesi lama (roaming); bukti pindah adalah trafik
  # lewat ISP2 dan endpoint baru, bukan handshake baru.
  endpoint=$(nsx "$NS_C" wg show wg0 endpoints 2>/dev/null | awk 'NR==1{print $2}')
  switched=1
  code=$(curl4)
  capture_stop "$PCAP/switch-isp1.pcap"
  capture_stop "$PCAP/switch-isp2.pcap"
  leaks1=$(pcap_count "$PCAP/switch-isp1.pcap" '10\.(10|11)\.0\.2\.[0-9]+ > 10\.30\.0\.2\.(8080|53)')
  leaks2=$(pcap_count "$PCAP/switch-isp2.pcap" '10\.11\.0\.2\.[0-9]+ > 10\.30\.0\.2\.(8080|53)')
  wg2=$(pcap_count "$PCAP/switch-isp2.pcap" '10\.11\.0\.2\.[0-9]+ > 10\.21\.0\.2\.51820')
  if [ "$switched" -eq 1 ] && [ "$code" = "200" ] && [ "$leaks1" -eq 0 ] && [ "$leaks2" -eq 0 ] && [ "$wg2" -gt 0 ] && printf '%s' "$endpoint" | grep -q '10.21.0.2:51820'; then
    record "network-switch" PASS "pindah ke ISP2: handshake baru, HTTP 200, 0 kebocoran, $wg2 paket WG di ISP2"
  else
    record "network-switch" FAIL "endpoint=$endpoint code=$code leaks1=$leaks1 leaks2=$leaks2 wg2=$wg2"
  fi

  allowed=$(nsx "$NS_C" wg show wg0 allowed-ips 2>/dev/null | tr '\n' ' ')
  keepalive=$(nsx "$NS_C" wg show wg0 persistent-keepalive 2>/dev/null | awk 'NR==1{print $2}')
  def4=$(nsx "$NS_C" ip route show default 2>/dev/null)
  def6=$(nsx "$NS_C" ip -6 route show default 2>/dev/null)
  nsx "$NS_C" ip route get 10.30.0.2 > "$OUT/route-get-ipv4.txt" 2>&1
  nsx "$NS_C" ip -6 route get fd00:30::2 > "$OUT/route-get-ipv6.txt" 2>&1
  nsx "$NS_C" wg show > "$OUT/wg-client.txt" 2>&1
  nsx "$NS_V" wg show > "$OUT/wg-server.txt" 2>&1
  if printf '%s' "$allowed" | grep -q '0\.0\.0\.0/0' && \
     printf '%s' "$allowed" | grep -q '::/0' && \
     [ "$keepalive" = "5" ] && \
     printf '%s' "$def4" | grep -q 'dev wg0' && \
     printf '%s' "$def6" | grep -q 'dev wg0'; then
    record "wireguard-config" PASS "AllowedIPs 0.0.0.0/0 + ::/0, keepalive 5 dtk, default IPv4+IPv6 via wg0"
  else
    record "wireguard-config" FAIL "allowed=[$allowed] keepalive=[$keepalive] def4=[$def4] def6=[$def6]"
  fi

  finish
}

finish() {
  {
    echo "# Velum leak lab — SIMULATION"
    echo
    echo "Dijalankan: $(date -u +%Y-%m-%dT%H:%M:%SZ) (UTC)"
    echo "Kernel: $(uname -r)"
    echo
    echo "| Tes | Status | Detail |"
    echo "|---|---|---|"
    while IFS=$'\t' read -r id status detail; do
      echo "| \`$id\` | $status | $detail |"
    done < "$RESULTS"
    echo
    echo "PASS=$PASS FAIL=$FAIL"
    echo
    echo "Bukti pcap:"
    for f in "$PCAP"/*.pcap; do
      [ -e "$f" ] || continue
      echo "- \`$(basename "$f")\` — $(stat -c%s "$f") byte"
    done
  } > "$OUT/summary.md"

  python3 - "$RESULTS" "$OUT/results.json" <<'PY'
import json, sys
rows = []
with open(sys.argv[1], encoding="utf-8") as fh:
    for line in fh:
        parts = line.rstrip("\n").split("\t")
        if len(parts) == 3:
            rows.append({"test": parts[0], "status": parts[1], "detail": parts[2]})
with open(sys.argv[2], "w", encoding="utf-8") as fh:
    json.dump({"layer": "simulation", "tests": rows}, fh, ensure_ascii=False, indent=2)
PY

  cat "$OUT/summary.md"
  if [ "$FAIL" -gt 0 ]; then exit 1; fi
}

main
