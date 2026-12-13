#!/usr/bin/env python3
"""Cetak SHA-256 sertifikat penandatangan APK dari blok tanda tangan v2.

Dipakai untuk memverifikasi bahwa APK terbit ditandatangani kunci rilis yang sama
dengan anchor di SECURITY.md, tanpa bergantung pada log CI.

Contoh:
    python3 tools/cek_sidik_jari_apk.py app-release/*.apk
    python3 tools/cek_sidik_jari_apk.py --harap 651e09a6...c6c2a app-release/*.apk
"""

import argparse
import hashlib
import struct
import sys
from pathlib import Path

MAGIC = b"APK Sig Block 42"
V2_BLOCK_ID = 0x7109871A


class FormatError(Exception):
    """APK tidak memiliki blok tanda tangan v2 yang bisa dibaca."""


def _baca_panjang(buf: bytes, offset: int) -> tuple[bytes, int]:
    if offset + 4 > len(buf):
        raise FormatError("panjang di luar batas blok")
    panjang = struct.unpack_from("<I", buf, offset)[0]
    mulai = offset + 4
    akhir = mulai + panjang
    if akhir > len(buf):
        raise FormatError("nilai di luar batas blok")
    return buf[mulai:akhir], akhir


def sertifikat_v2(path: Path) -> bytes:
    data = path.read_bytes()

    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        raise FormatError("EOCD tidak ditemukan")

    _, cd_offset = struct.unpack_from("<II", data, eocd + 12)
    akhir_blok = cd_offset
    if data[akhir_blok - 16:akhir_blok] != MAGIC:
        raise FormatError("magic APK Signing Block tidak ditemukan")

    ukuran = struct.unpack_from("<Q", data, akhir_blok - 24)[0]
    mulai_blok = akhir_blok - ukuran - 8
    if mulai_blok < 0 or struct.unpack_from("<Q", data, mulai_blok)[0] != ukuran:
        raise FormatError("ukuran APK Signing Block tidak konsisten")

    posisi = mulai_blok + 8
    batas = akhir_blok - 24
    blok_v2 = None
    while posisi < batas:
        panjang = struct.unpack_from("<Q", data, posisi)[0]
        if panjang < 4:
            raise FormatError("pasangan blok tidak valid")
        jenis = struct.unpack_from("<I", data, posisi + 8)[0]
        if jenis == V2_BLOCK_ID:
            blok_v2 = data[posisi + 12:posisi + 8 + panjang]
            break
        posisi += 8 + panjang

    if blok_v2 is None:
        raise FormatError("blok v2 tidak ada (APK hanya v1/v3?)")

    penanda, _ = _baca_panjang(blok_v2, 0)
    penanda_tunggal, _ = _baca_panjang(penanda, 0)
    data_tertanda, _ = _baca_panjang(penanda_tunggal, 0)
    _, posisi = _baca_panjang(data_tertanda, 0)
    daftar_sertifikat, _ = _baca_panjang(data_tertanda, posisi)
    sertifikat, _ = _baca_panjang(daftar_sertifikat, 0)
    return sertifikat


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="+", type=Path, help="berkas APK")
    parser.add_argument(
        "--harap",
        metavar="SHA256",
        help="sidik jari yang diharapkan; keluar dengan kode 1 bila berbeda",
    )
    args = parser.parse_args()

    harap = args.harap.lower() if args.harap else None
    gagal = 0

    for path in args.apk:
        try:
            sidik_jari = hashlib.sha256(sertifikat_v2(path)).hexdigest()
        except (OSError, FormatError) as galat:
            print(f"{path.name}: GAGAL ({galat})")
            gagal = 1
            continue

        cocok = harap is None or sidik_jari == harap
        status = "OK" if cocok else "BEDA"
        print(f"{path.name}: {sidik_jari} {status}")
        if not cocok:
            gagal = 1

    return gagal


if __name__ == "__main__":
    sys.exit(main())
