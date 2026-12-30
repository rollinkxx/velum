#!/usr/bin/env python3
"""Menolak hasil audit yang kosong.

Filter instrumentasi yang tidak cocok membuat AGP melaporkan BUILD SUCCESSFUL
dengan nol tes. Tanpa penjaga ini, job bisa hijau tanpa pernah menjalankan
skenario apa pun.
"""
import glob
import sys
import xml.etree.ElementTree as ET

BASE = "build/stability-audit"


def gagal(pesan):
    print(f"::error::{pesan}")
    return False


def periksa_kematian_proses():
    sehat = True
    for fase in ("fase1", "fase2"):
        jalur = f"{BASE}/am-instrument-{fase}.txt"
        try:
            with open(jalur, encoding="utf-8", errors="replace") as berkas:
                teks = berkas.read()
        except FileNotFoundError:
            sehat = gagal(f"hasil {fase} tidak ada ({jalur})")
            continue
        if "OK (1 test)" not in teks:
            sehat = gagal(f"fase {fase} tidak menjalankan tepat satu tes yang lulus")
            print(teks[-2000:])
    return sehat


def periksa_instrumentasi(nama_kelas):
    berkas = sorted(glob.glob(f"{BASE}/results/TEST-*.xml"))
    if not berkas:
        return gagal("tidak ada TEST-*.xml; tes tidak dijalankan")

    kelas = f"com.rollinkxx.velum.{nama_kelas}"
    total = 0
    sehat = True
    for jalur in berkas:
        for kasus in ET.parse(jalur).getroot().iter("testcase"):
            if kasus.get("classname") != kelas:
                continue
            total += 1
            nama = kasus.get("name")
            if kasus.find("failure") is not None:
                sehat = gagal(f"GAGAL {kelas}#{nama}")
            elif kasus.find("error") is not None:
                sehat = gagal(f"ERROR {kelas}#{nama}")
            elif kasus.find("skipped") is not None:
                sehat = gagal(f"SKIP {kelas}#{nama}")
            else:
                print(f"PASS {kelas}#{nama}")

    if total == 0:
        return gagal(f"kelas {kelas} tidak menjalankan satu tes pun")
    print(f"total={total}")
    return sehat


def main():
    if len(sys.argv) < 2:
        print("::error::nama skenario wajib")
        sys.exit(1)
    skenario = sys.argv[1]
    sehat = periksa_kematian_proses() if skenario == "death" else periksa_instrumentasi(skenario)
    sys.exit(0 if sehat else 1)


if __name__ == "__main__":
    main()
