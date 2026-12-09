# Lab kebocoran VPN (lapisan SIMULASI)

Lab ini menjalankan **WireGuard kernel nyata** di dalam Linux network namespace,
dengan nftables dan tcpdump. Tidak ada mock: paket benar-benar dibuat, dirutekan,
dienkapsulasi, dan ditangkap.

```
ns-client --c1-- ns-isp1 --i1v-- ns-vpn --vn-- ns-inet
     \--c2-- ns-isp2 --i2v--/
```

- `ns-isp1`/`ns-isp2`: jalur ISP (routing, tanpa NAT).
- `ns-vpn`: peer WireGuard + penerusan ke `ns-inet`.
- `ns-inet`: server HTTP/DNS IPv4+IPv6 dan penerima bukti.
- `ns-client`: `wg0` dengan AllowedIPs `0.0.0.0/0, ::/0`, DNS `10.30.0.2`,
  dan nft kill switch saat diuji.

## Yang diuji

| Tes | Arti |
|---|---|
| `control-ipv4-direct`, `control-dns-direct`, `control-ipv6-direct` | Kontrol negatif: tanpa VPN, kebocoran **harus** terlihat. Ini membuktikan detektor bisa gagal. |
| `vpn-ipv4-no-leak`, `vpn-ipv6-no-leak` | Dengan VPN, tidak ada paket data langsung di ISP; paket terlihat di sisi VPN dengan sumber `10.100.0.2`/`fd00:100::2`. |
| `vpn-dns-no-leak` | DNS lewat tunnel; tidak ada UDP 53 langsung di ISP. |
| `vpn-integrity` | 1 MiB melalui tunnel identik byte-per-byte. |
| `vpn-ping-ipv4`, `vpn-ping-ipv6` | Routing ICMP dual-stack melalui tunnel. |
| `killswitch-blocks` | Tunnel mati + kill switch: tidak ada data keluar ISP. |
| `reconnect-restores` | Tunnel hidup lagi, handshake baru, HTTP 200. |
| `network-switch` | Pindah ISP (Wi-Fi → seluler): endpoint baru, trafik lewat ISP2, tanpa kebocoran. |
| `wireguard-config` | AllowedIPs, keepalive, dan default route IPv4+IPv6 sesuai bentuk yang diharapkan. |

## Menjalankan

```sh
sudo tools/leak-lab/run.sh
```

Kebutuhan: `ip`, `wg`, `nft`, `tcpdump`, `curl`, `python3`, `ping`, `flock`
(root diperlukan untuk netns/WireGuard). Hasil di `build/leak-lab/`:

- `summary.md` — tabel PASS/FAIL.
- `results.json` — mesin-baca.
- `pcap/*.pcap` — bukti paket.
- `inet.log`, `ping4.log`, `ping6.log`, `routes-*.txt`, `wg-*.txt`.

Diagnosis: `sudo KEEP=1 tools/leak-lab/run.sh` mempertahankan namespace agar
`ip netns exec ...` bisa diperiksa. Jalankan satu lab pada satu waktu (ada lock
`/tmp/velum-leak-lab.lock`).

## Batas

Lab ini membuktikan **konfigurasi WireGuard referensi** (default route, DNS,
kill switch) tidak bocor pada skenario di atas. Lab **tidak** menjalankan
aplikasi Android; lapisan emulator di `.github/workflows/leak-emulator.yml`
memeriksa VpnService/route aplikasi dengan jaringan Cloudflare nyata.
