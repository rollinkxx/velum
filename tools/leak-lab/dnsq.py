#!/usr/bin/env python3
"""Query DNS A langsung ke server lab (tanpa cache/nss-resolve host).

Argumen: <server-ip> <nama>. Mencetak alamat IPv4 dari jawaban, atau keluar 1.
"""
import socket
import struct
import sys


def query(server, name, timeout=4.0):
    tid = 0x5645
    qname = b"".join(bytes([len(p)]) + p.encode() for p in name.split(".")) + b"\x00"
    packet = struct.pack("!HHHHHH", tid, 0x0100, 1, 0, 0, 0) + qname + struct.pack("!HH", 1, 1)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.settimeout(timeout)
    sock.sendto(packet, (server, 53))
    data, _ = sock.recvfrom(2048)
    if len(data) < 12:
        raise RuntimeError("respons terlalu pendek")
    ancount = struct.unpack("!H", data[6:8])[0]
    if ancount < 1:
        raise RuntimeError("tidak ada jawaban A")
    # Lewati nama pertanyaan, lalu cari record A (pointer nama + type A).
    i = 12
    while data[i] != 0:
        i += 1 + data[i]
    i += 5  # nol + qtype + qclass
    while i + 12 <= len(data):
        if data[i] & 0xC0 == 0xC0:
            i += 2
        else:
            while data[i] != 0:
                i += 1 + data[i]
            i += 1
        rtype, rclass, _ttl, rdlen = struct.unpack("!HHIH", data[i:i + 10])
        i += 10
        rdata = data[i:i + rdlen]
        i += rdlen
        if rtype == 1 and rclass == 1 and rdlen == 4:
            return socket.inet_ntoa(rdata)
    raise RuntimeError("record A tidak ditemukan")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print("pemakaian: dnsq.py <server-ip> <nama>", file=sys.stderr)
        sys.exit(2)
    try:
        print(query(sys.argv[1], sys.argv[2]))
    except Exception as exc:  # noqa: BLE001
        print(f"dnsq: {exc}", file=sys.stderr)
        sys.exit(1)
