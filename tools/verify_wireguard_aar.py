#!/usr/bin/env python3
"""Verify that the vendored WireGuard AAR is upstream + the patched GoBackend classes.

The vendored artifact is not a full Gradle rebuild. It is the official Maven AAR with
three classes replaced:

  GoBackend.class
  GoBackend$VpnService.class
  GoBackend$AlwaysOnCallback.class

Those three classes were compiled with JDK 17:

  javac -source 8 -target 8

No `-g`, because the vendored classes have no LocalVariableTable. This script proves
that composition cryptographically and byte-for-byte, without Gradle, NDK, or CMake.

Usage:
    python3 tools/verify_wireguard_aar.py

Requirements: Python 3.9+, JDK 17 (`javac`), `patch`, network access on first run.
Set ANDROID_HOME/ANDROID_SDK_ROOT to reuse an installed android-34 platform; otherwise
the script downloads the pinned platform archive.
"""
from __future__ import annotations

import hashlib
import io
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
import zipfile
from pathlib import Path
from typing import NoReturn

ROOT = Path(__file__).resolve().parents[1]
VENDORED_AAR = ROOT / "app/libs/tunnel-1.0.20260102-velum1.aar"
SUMS = ROOT / "third_party/wireguard-tunnel/SHA256SUMS"
PATCH = ROOT / "third_party/wireguard-tunnel/foreground-service.patch"

UPSTREAM_AAR_URLS = (
    "https://repo.maven.apache.org/maven2/com/wireguard/android/tunnel/"
    "1.0.20260102/tunnel-1.0.20260102.aar",
    "https://maven-central.storage-download.googleapis.com/maven2/"
    "com/wireguard/android/tunnel/1.0.20260102/tunnel-1.0.20260102.aar",
    "https://repo1.maven.org/maven2/com/wireguard/android/tunnel/"
    "1.0.20260102/tunnel-1.0.20260102.aar",
)
UPSTREAM_AAR_SHA256 = "2b9c16db026496123e4db695d26d03d1958a201096c7c4c89b21077dc70f3119"
UPSTREAM_JAVA_URL = (
    "https://raw.githubusercontent.com/WireGuard/wireguard-android/"
    "09b75c2bd37f749e2a8c85876394854113c74be7/"
    "tunnel/src/main/java/com/wireguard/android/backend/GoBackend.java"
)
UPSTREAM_JAVA_SHA256 = "9e1a87b315fa38d971f3bcc850f02850c9407abc4df48b50d01c6f3e716430fc"
PATCHED_JAVA_SHA256 = "637e107ffbc42db41efe679aac3d3eba472ff696dd2cafa11c0d1a755b67f357"
PATCH_SHA256 = "fbcd786f20e9e896942122236cbc9c1b2862745563c9fdc2b67ff4ca5b564d06"

ANDROID_PLATFORM_URL = (
    "https://dl.google.com/android/repository/platform-34-ext7_r03.zip"
)
ANDROID_PLATFORM_ZIP_SHA256 = (
    "16fdb74c55e59ae3ef52def135aec713508467bd56d7dabcd8c9be31fa8b20f3"
)
ANDROID_JAR_SHA256 = "6cea1df3efb77103ac3e2beb9bf4718964b0e0869ab16d39d29d5cbae1c147ad"

DEPENDENCIES = {
    "annotation-jvm-1.9.1.jar": (
        (
            "https://dl.google.com/dl/android/maven2/androidx/annotation/"
            "annotation-jvm/1.9.1/annotation-jvm-1.9.1.jar",
            "https://maven.google.com/androidx/annotation/"
            "annotation-jvm/1.9.1/annotation-jvm-1.9.1.jar",
        ),
        "1e343917ebf27ba96fe4dc52b1cad7fd32b738fbc6355bb6cd5b3b305d7212d0",
    ),
    "collection-jvm-1.5.0.jar": (
        (
            "https://dl.google.com/dl/android/maven2/androidx/collection/"
            "collection-jvm/1.5.0/collection-jvm-1.5.0.jar",
            "https://maven.google.com/androidx/collection/"
            "collection-jvm/1.5.0/collection-jvm-1.5.0.jar",
        ),
        "70b35924e4babcdffa37d0e575ee039c56a2d97123342624c48b603233704341",
    ),
    "jsr305-3.0.2.jar": (
        (
            "https://repo.maven.apache.org/maven2/com/google/code/findbugs/jsr305/"
            "3.0.2/jsr305-3.0.2.jar",
            "https://maven-central.storage-download.googleapis.com/maven2/"
            "com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar",
            "https://repo1.maven.org/maven2/com/google/code/findbugs/jsr305/"
            "3.0.2/jsr305-3.0.2.jar",
        ),
        "766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7",
    ),
}

PATCHED_CLASSES = {
    "com/wireguard/android/backend/GoBackend.class",
    "com/wireguard/android/backend/GoBackend$VpnService.class",
    "com/wireguard/android/backend/GoBackend$AlwaysOnCallback.class",
}
CLASSES_JAR = "classes.jar"
MANIFEST = "META-INF/MANIFEST.MF"


def fail(message: str) -> NoReturn:
    print(f"FAIL: {message}", file=sys.stderr)
    raise SystemExit(1)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(urls: str | tuple[str, ...], destination: Path, expected: str) -> None:
    candidates = (urls,) if isinstance(urls, str) else urls
    errors: list[str] = []
    for attempt in range(1, 5):
        for url in candidates:
            try:
                print(f"  unduh {url}")
                request = urllib.request.Request(
                    url, headers={"User-Agent": "velum-aar-verify/1.0"}
                )
                with urllib.request.urlopen(request, timeout=120) as response:
                    data = response.read()
                actual = sha256_bytes(data)
                if actual != expected:
                    errors.append(f"{url}: checksum {actual} != {expected}")
                    continue
                destination.write_bytes(data)
                return
            except SystemExit:
                raise
            except Exception as error:  # urllib errors are not stable across versions
                errors.append(f"{url}: {error}")
                if "429" in str(error):
                    time.sleep(2 * attempt)
        if attempt < 4:
            time.sleep(2 * attempt)
    fail(f"gagal mengunduh {destination.name}: " + "; ".join(errors[-6:]))


def java_tool(name: str) -> Path:
    home = os.environ.get("JAVA_HOME")
    if home:
        candidate = Path(home) / "bin" / name
        if candidate.is_file():
            return candidate
    found = shutil.which(name)
    if not found:
        fail(f"{name} tidak ditemukan; pasang JDK 17 dan set JAVA_HOME")
    return Path(found)


def verify_javac() -> str:
    javac = java_tool("javac")
    result = subprocess.run(
        [str(javac), "-version"], capture_output=True, text=True, check=False
    )
    version = (result.stdout + result.stderr).strip()
    if not re.search(r"javac 17\.", version):
        fail(f"butuh javac 17, ditemukan: {version}")
    print(f"  {version}")
    return str(javac)


def android_jar(work: Path) -> Path:
    candidates = []
    for env in ("VELUM_ANDROID_JAR",):
        value = os.environ.get(env)
        if value:
            candidates.append(Path(value))
    for env in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        value = os.environ.get(env)
        if value:
            candidates.append(Path(value) / "platforms/android-34/android.jar")
    for candidate in candidates:
        if candidate.is_file():
            actual = sha256_file(candidate)
            if actual != ANDROID_JAR_SHA256:
                # Revisi platform 34 dapat berbeda antar mesin; hasil javac tetap wajib
                # identik dengan AAR vendored, sehingga kompilasi adalah gerbang final.
                print(f"  catatan: hash android.jar berbeda dari pin ({actual}); memakai {candidate}")
            else:
                print(f"  pakai {candidate}")
            return candidate

    archive = work / "platform-34.zip"
    download(ANDROID_PLATFORM_URL, archive, ANDROID_PLATFORM_ZIP_SHA256)
    with zipfile.ZipFile(archive) as bundle:
        match = next(
            (name for name in bundle.namelist() if name.endswith("/android.jar")), None
        )
        if match is None:
            fail("android.jar tidak ada di arsip platform")
        data = bundle.read(match)
    actual = sha256_bytes(data)
    if actual != ANDROID_JAR_SHA256:
        fail(f"android.jar hasil ekstrak tidak cocok: {actual}")
    target = work / "android.jar"
    target.write_bytes(data)
    return target


def verify_recorded_checksum() -> str:
    if not SUMS.is_file():
        fail(f"{SUMS} tidak ada")
    for line in SUMS.read_text(encoding="utf-8").splitlines():
        fields = line.split()
        if len(fields) == 2 and fields[1] == "app/libs/" + VENDORED_AAR.name:
            return fields[0]
    fail(f"{VENDORED_AAR.name} tidak tercatat di {SUMS}")


def file_entries(archive: zipfile.ZipFile) -> set[str]:
    return {name for name in archive.namelist() if not name.endswith("/")}


def main() -> None:
    expected_vendored = verify_recorded_checksum()
    actual_vendored = sha256_file(VENDORED_AAR)
    if actual_vendored != expected_vendored:
        fail(
            f"checksum AAR vendored tidak cocok dengan SHA256SUMS: "
            f"{actual_vendored} != {expected_vendored}"
        )
    patch_hash = sha256_file(PATCH)
    if patch_hash != PATCH_SHA256:
        fail(f"checksum patch berubah: {patch_hash} != {PATCH_SHA256}")

    javac = verify_javac()
    if not shutil.which("patch"):
        fail("perintah `patch` tidak tersedia")

    with tempfile.TemporaryDirectory(prefix="velum-aar-verify.") as tmp:
        work = Path(tmp)
        upstream_aar = work / "upstream.aar"
        download(UPSTREAM_AAR_URLS, upstream_aar, UPSTREAM_AAR_SHA256)

        source = work / "src/tunnel/src/main/java/com/wireguard/android/backend/GoBackend.java"
        source.parent.mkdir(parents=True)
        download(UPSTREAM_JAVA_URL, source, UPSTREAM_JAVA_SHA256)
        try:
            subprocess.run(
                ["patch", "-p1", "--batch", "--forward", "-d", str(work / "src"), "-i", str(PATCH)],
                check=True,
                capture_output=True,
                text=True,
            )
        except subprocess.CalledProcessError as error:
            fail(f"patch gagal diterapkan: {error.stderr or error.stdout}")
        patched_hash = sha256_file(source)
        if patched_hash != PATCHED_JAVA_SHA256:
            fail(f"GoBackend.java setelah patch berubah: {patched_hash}")

        upstream_zip = zipfile.ZipFile(upstream_aar)
        vendored_zip = zipfile.ZipFile(VENDORED_AAR)
        if file_entries(vendored_zip) != file_entries(upstream_zip):
            missing = sorted(file_entries(upstream_zip) - file_entries(vendored_zip))
            extra = sorted(file_entries(vendored_zip) - file_entries(upstream_zip))
            fail(f"daftar file AAR berbeda; hilang={missing}, ekstra={extra}")
        for name in sorted(file_entries(upstream_zip)):
            if name == CLASSES_JAR:
                continue
            if sha256_bytes(vendored_zip.read(name)) != sha256_bytes(upstream_zip.read(name)):
                fail(f"payload AAR non-class berbeda: {name}")

        upstream_classes = zipfile.ZipFile(io.BytesIO(upstream_zip.read(CLASSES_JAR)))
        vendored_classes = zipfile.ZipFile(io.BytesIO(vendored_zip.read(CLASSES_JAR)))
        upstream_files = file_entries(upstream_classes)
        vendored_files = file_entries(vendored_classes)
        if MANIFEST not in vendored_files:
            fail("classes.jar vendored tidak memuat META-INF/MANIFEST.MF")
        extra = vendored_files - upstream_files - {MANIFEST}
        missing = upstream_files - vendored_files
        if extra or missing:
            fail(f"isi classes.jar berbeda; hilang={sorted(missing)}, ekstra={sorted(extra)}")
        manifest = vendored_classes.read(MANIFEST)
        if not manifest.startswith(b"Manifest-Version: 1.0"):
            fail("META-INF/MANIFEST.MF bukan manifest JAR standar")

        for name in sorted(upstream_files - PATCHED_CLASSES):
            if sha256_bytes(vendored_classes.read(name)) != sha256_bytes(upstream_classes.read(name)):
                fail(f"class yang tidak seharusnya berubah: {name}")

        deps = []
        for filename, (urls, digest) in DEPENDENCIES.items():
            target = work / filename
            download(urls, target, digest)
            deps.append(str(target))
        classes_jar = work / "upstream-classes.jar"
        classes_jar.write_bytes(upstream_zip.read(CLASSES_JAR))

        out = work / "out"
        out.mkdir()
        classpath = os.pathsep.join(
            [str(classes_jar), str(android_jar(work))] + deps
        )
        subprocess.run(
            [
                javac,
                "-source",
                "8",
                "-target",
                "8",
                "-Xlint:-options",
                "-cp",
                classpath,
                "-d",
                str(out),
                str(source),
            ],
            check=True,
            capture_output=True,
            text=True,
        )
        compiled = {
            path.relative_to(out).as_posix()
            for path in out.rglob("*.class")
        }
        if compiled != PATCHED_CLASSES:
            fail(f"hasil javac tidak sesuai: {sorted(compiled)}")
        for name in sorted(PATCHED_CLASSES):
            rebuilt = (out / name).read_bytes()
            vendored = vendored_classes.read(name)
            if sha256_bytes(rebuilt) != sha256_bytes(vendored):
                fail(
                    f"class patched tidak identik: {name} "
                    f"rebuilt={sha256_bytes(rebuilt)[:16]} vendored={sha256_bytes(vendored)[:16]}"
                )

        print("PASS: AAR vendored = AAR upstream resmi + 3 class GoBackend hasil patch")
        print(f"  upstream AAR   : {UPSTREAM_AAR_SHA256}")
        print(f"  vendored AAR   : {actual_vendored}")
        print(f"  patched source : {patched_hash}")
        print(f"  class patched  : {len(PATCHED_CLASSES)} (byte-identik)")
        print(f"  file lain      : {len(file_entries(upstream_zip)) - 1} payload identik")


if __name__ == "__main__":
    main()
