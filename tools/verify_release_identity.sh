#!/usr/bin/env bash
# Gerbang identitas rilis: versi, tag, dan artefak dari ujung main.
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
props="$root/version.properties"

if [ ! -f "$props" ]; then
    echo "::error::version.properties tidak ditemukan"
    exit 1
fi

read_prop() {
    sed -n "s/^$1=//p" "$props" | head -1
}

version_code=$(read_prop versionCode)
version_name=$(read_prop versionName)
if ! [[ "$version_code" =~ ^[0-9]+$ ]]; then
    echo "::error::versionCode tidak valid: '$version_code'"
    exit 1
fi
if ! [[ "$version_name" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "::error::versionName tidak valid: '$version_name'"
    exit 1
fi

tag=""
require_main=0
while [ "$#" -gt 0 ]; do
    case "$1" in
        --tag)
            tag="${2:?--tag membutuhkan nilai}"
            shift 2
            ;;
        --require-main-head)
            require_main=1
            shift
            ;;
        *)
            echo "penggunaan: $0 [--tag vX.Y.Z] [--require-main-head]" >&2
            exit 2
            ;;
    esac
done

if [ -n "$tag" ]; then
    if ! [[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
        echo "::error::format tag harus vX.Y.Z: '$tag'"
        exit 1
    fi
    expected="${tag#v}"
    if [ "$version_name" != "$expected" ]; then
        echo "::error::tag $tag tidak cocok dengan versionName $version_name"
        exit 1
    fi

    prev=$(git -C "$root" tag --sort=-version:refname | grep -vx "$tag" | head -1 || true)
    if [ -n "$prev" ]; then
        prev_code=$(git -C "$root" show "$prev:version.properties" 2>/dev/null \
            | sed -n 's/^versionCode=//p' | head -1 || true)
        if [ -n "$prev_code" ] && [ "$version_code" -le "$prev_code" ]; then
            echo "::error::versionCode $version_code harus lebih besar dari $prev_code ($prev)"
            exit 1
        fi
    fi
fi

if [ "$require_main" -eq 1 ]; then
    if ! timeout 20 git -C "$root" fetch --quiet origin main 2>/dev/null; then
        if git -C "$root" rev-parse --verify --quiet origin/main >/dev/null; then
            echo "::warning::fetch origin main gagal; memakai origin/main lokal" >&2
        else
            echo "::error::origin/main tidak tersedia"
            exit 1
        fi
    fi
    head_sha=$(git -C "$root" rev-parse HEAD)
    main_sha=$(git -C "$root" rev-parse origin/main)
    if [ "$head_sha" != "$main_sha" ]; then
        echo "::error::HEAD $head_sha bukan ujung origin/main $main_sha"
        exit 1
    fi
fi

echo "release identity: versionName=$version_name versionCode=$version_code tag=${tag:-none} require_main=$require_main"
