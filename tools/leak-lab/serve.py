#!/usr/bin/env python3
"""Server HTTP + DNS untuk lab namespace (IPv4 dan IPv6).

Sengaja hanya memakai pustaka standar: lab harus jalan di runner GitHub tanpa
dependensi tambahan. Setiap permintaan dicatat dengan alamat klien agar bukti
"trafik keluar lewat tunnel" bisa dibaca dari log, bukan dari asumsi.
"""
import argparse
import http.server
import os
import signal
import socket
import sys
import threading
import time

PAYLOAD = b""


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):  # noqa: N802 (API http.server)
        print(f"HTTP {self.client_address[0]} {self.path}", flush=True)
        if self.path == "/payload.bin":
            data = PAYLOAD
        else:
            data = b"ok\n"
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *_args):
        pass


class V6Server(http.server.ThreadingHTTPServer):
    address_family = socket.AF_INET6
    daemon_threads = True
    allow_reuse_address = True


def http4(addr, port):
    for attempt in range(20):
        try:
            srv = http.server.ThreadingHTTPServer((addr, port), Handler)
            srv.daemon_threads = True
            srv.serve_forever()
            return
        except OSError as exc:
            print(f"http4 bind {addr}:{port} gagal ({exc}); coba lagi", flush=True)
            time.sleep(0.5)
    print(f"http4 menyerah pada {addr}:{port}", flush=True)


def http6(addr, port):
    for attempt in range(20):
        try:
            V6Server((addr, port, 0, 0), Handler).serve_forever()
            return
        except OSError as exc:
            print(f"http6 bind [{addr}]:{port} gagal ({exc}); coba lagi", flush=True)
            time.sleep(0.5)
    print(f"http6 menyerah pada [{addr}]:{port}", flush=True)


def parse_name(data, off):
    labels = []
    while True:
        ln = data[off]
        if ln == 0:
            off += 1
            break
        labels.append(data[off + 1:off + 1 + ln].decode("ascii", "replace"))
        off += 1 + ln
    return ".".join(labels), off


def dns_loop(sock, family):
    while True:
        try:
            data, peer = sock.recvfrom(4096)
        except OSError:
            return
        try:
            if len(data) < 12:
                continue
            name, off = parse_name(data, 12)
            qtype = int.from_bytes(data[off:off + 2], "big")
            qclass = int.from_bytes(data[off + 2:off + 4], "big")
            qend = off + 4
            print(f"DNS {peer[0]} {name} type={qtype}", flush=True)
            question = data[12:qend]
            answer = b""
            ancount = 0
            if qclass == 1 and qtype == 1:
                answer = (b"\xc0\x0c" + b"\x00\x01" + b"\x00\x01" +
                          b"\x00\x00\x00\x3c" + b"\x00\x04" + socket.inet_aton("10.30.0.2"))
                ancount = 1
            elif qclass == 1 and qtype == 28:
                answer = (b"\xc0\x0c" + b"\x00\x1c" + b"\x00\x01" +
                          b"\x00\x00\x00\x3c" + b"\x00\x10" +
                          socket.inet_pton(socket.AF_INET6, "fd00:30::2"))
                ancount = 1
            resp = (data[:2] + b"\x81\x80" + b"\x00\x01" + ancount.to_bytes(2, "big") +
                    b"\x00\x00\x00\x00" + question + answer)
            sock.sendto(resp, peer)
        except Exception as exc:  # noqa: BLE001 - lab: jangan matikan server karena 1 paket
            print(f"DNS error {exc}", flush=True)


def dns(addr, family):
    for attempt in range(20):
        try:
            sock = socket.socket(family, socket.SOCK_DGRAM)
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            sock.bind((addr, 53))
            dns_loop(sock, family)
            return
        except OSError as exc:
            print(f"dns bind {addr}:53 gagal ({exc}); coba lagi", flush=True)
            time.sleep(0.5)
    print(f"dns menyerah pada {addr}:53", flush=True)


def main():
    global PAYLOAD
    ap = argparse.ArgumentParser()
    ap.add_argument("--payload", required=True)
    ap.add_argument("--http4", default="10.30.0.2")
    ap.add_argument("--http6", default="fd00:30::2")
    ap.add_argument("--port", type=int, default=8080)
    args = ap.parse_args()
    with open(args.payload, "rb") as fh:
        PAYLOAD = fh.read()

    signal.signal(signal.SIGTERM, lambda *_: os._exit(0))
    threads = [
        threading.Thread(target=http4, args=(args.http4, args.port), daemon=True),
        threading.Thread(target=http6, args=(args.http6, args.port), daemon=True),
        threading.Thread(target=dns, args=("10.30.0.2", socket.AF_INET), daemon=True),
        threading.Thread(target=dns, args=("fd00:30::2", socket.AF_INET6), daemon=True),
    ]
    for t in threads:
        t.start()
    print("serve.py siap", flush=True)
    threading.Event().wait()


if __name__ == "__main__":
    main()
