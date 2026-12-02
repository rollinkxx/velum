#!/usr/bin/env bash
set -Eeuo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
CMDLINE_TOOLS_URL="${ANDROID_CMDLINE_TOOLS_URL:-https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip}"
API_LEVEL="${ANDROID_API_LEVEL:-37}"
BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-36.0.0}"
TEST_CLASS="${TEST_CLASS:-com.rollinkxx.velum.VelumHandshakeWatcherTest}"
LOCAL_PROPERTIES="$PROJECT_ROOT/local.properties"
TEMP_LOCAL_PROPERTIES=0
AAPT2_OVERRIDE=""
AAPT2_RUNTIME_ROOT="${SDK_ROOT}/.cache/velum-aapt2-amd64-runtime"

log() { printf '[velum-sdk] %s\n' "$*"; }
fail() { printf '[velum-sdk] ERROR: %s\n' "$*" >&2; exit 1; }

cleanup() {
    if [[ "$TEMP_LOCAL_PROPERTIES" == 1 && -f "$LOCAL_PROPERTIES" ]]; then
        rm -f "$LOCAL_PROPERTIES"
    fi
}
trap cleanup EXIT

require_command() {
    command -v "$1" >/dev/null 2>&1 || fail "command tidak tersedia: $1"
}

prepare_aapt2_override() {
    [[ "$(uname -m)" == "aarch64" || "$(uname -m)" == "arm64" ]] || return 0
    require_command qemu-x86_64

    local aapt2_binary
    aapt2_binary="$(find "$HOME/.gradle/caches" -type f -name aapt2 -print 2>/dev/null | head -1 || true)"
    if [[ -z "$aapt2_binary" ]]; then
        log 'AAPT2 belum ada di cache Gradle; build awal akan mengunduhnya sebelum fallback diterapkan.'
        return 0
    fi
    if ! file "$aapt2_binary" | grep -q 'x86-64'; then
        return 0
    fi

    mkdir -p "$AAPT2_RUNTIME_ROOT"
    local marker="$AAPT2_RUNTIME_ROOT/.ready"
    if [[ ! -f "$marker" ]]; then
        require_command apt-get
        require_command dpkg-deb
        local source_file download_dir
        source_file="$(mktemp)"
        download_dir="$(mktemp -d)"
        cat > "$source_file" <<'EOF'
deb [arch=amd64] http://archive.ubuntu.com/ubuntu noble-updates main universe
EOF
        log 'Mengunduh runtime amd64 minimum dari mirror resmi Ubuntu untuk AAPT2.'
        sudo dpkg --add-architecture amd64
        apt_opts=(-o "Dir::Etc::sourcelist=$source_file" -o 'Dir::Etc::sourceparts=-' -o 'Acquire::Architectures=amd64')
        sudo apt-get "${apt_opts[@]}" update -qq
        (cd "$download_dir" && apt-get "${apt_opts[@]}" download libc6:amd64 libgcc-s1:amd64 libstdc++6:amd64 zlib1g:amd64)
        rm -rf "$AAPT2_RUNTIME_ROOT/root"
        mkdir -p "$AAPT2_RUNTIME_ROOT/root"
        for deb in "$download_dir"/*.deb; do
            dpkg-deb -x "$deb" "$AAPT2_RUNTIME_ROOT/root"
        done
        mkdir -p "$AAPT2_RUNTIME_ROOT/root/lib64"
        cp -Lf "$AAPT2_RUNTIME_ROOT/root/usr/lib64/ld-linux-x86-64.so.2" \
            "$AAPT2_RUNTIME_ROOT/root/lib64/ld-linux-x86-64.so.2"
        touch "$marker"
        rm -f "$source_file"
        rm -rf "$download_dir"
        sudo dpkg --remove-architecture amd64 || true
    fi

    local wrapper="$AAPT2_RUNTIME_ROOT/aapt2"
    cat > "$wrapper" <<EOF
#!/usr/bin/env sh
exec "$(command -v qemu-x86_64)" -L "$AAPT2_RUNTIME_ROOT/root" "$aapt2_binary" "\$@"
EOF
    chmod +x "$wrapper"
    "$wrapper" version >/dev/null
    AAPT2_OVERRIDE="$wrapper"
    log "AAPT2 x86_64 dijalankan melalui qemu-user: $wrapper"
}

if ! command -v javac >/dev/null 2>&1; then
    log 'JDK tidak ditemukan; memasang OpenJDK 17 dari repositori sistem.'
    sudo apt-get update -qq
    sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-17-jdk
fi

JAVAC_PATH="$(readlink -f "$(command -v javac)")"
if [[ -z "${JAVA_HOME:-}" ]]; then
    JAVA_HOME="$(dirname "$(dirname "$JAVAC_PATH")")"
fi
export JAVA_HOME

require_command curl
require_command unzip
require_command java
require_command javac

mkdir -p "$SDK_ROOT"

find_sdkmanager() {
    if command -v sdkmanager >/dev/null 2>&1; then
        command -v sdkmanager
        return 0
    fi
    for candidate in \
        "$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" \
        "$SDK_ROOT/cmdline-tools/bin/sdkmanager"; do
        if [[ -x "$candidate" ]]; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

SDKMANAGER=""
if ! SDKMANAGER="$(find_sdkmanager)"; then
    require_command mktemp
    tmp_dir="$(mktemp -d)"
    trap 'rm -rf "$tmp_dir"; cleanup' EXIT
    archive="$tmp_dir/cmdline-tools.zip"
    log "Mengunduh Android command-line tools dari sumber resmi Google."
    curl --fail --location --silent --show-error "$CMDLINE_TOOLS_URL" -o "$archive"
    mkdir -p "$SDK_ROOT/cmdline-tools/latest"
    unzip -q -o "$archive" -d "$tmp_dir/unpacked"
    extracted="$tmp_dir/unpacked/cmdline-tools"
    [[ -x "$extracted/bin/sdkmanager" ]] || fail 'arsip command-line tools tidak memiliki bin/sdkmanager'
    cp -a "$extracted/." "$SDK_ROOT/cmdline-tools/latest/"
    SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
fi

export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export PATH="$SDK_ROOT/platform-tools:$SDK_ROOT/cmdline-tools/latest/bin:$PATH"

log "SDK root: $SDK_ROOT"
log "Java: $JAVA_HOME"

# Lisensi standar Android SDK bersifat non-interaktif; tidak ada kredensial yang dipakai.
yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT" --licenses >/dev/null || true

platform_package="platforms;android-$API_LEVEL"
if ! "$SDKMANAGER" --sdk_root="$SDK_ROOT" --list 2>/dev/null \
    | grep -qE "^[[:space:]]+$platform_package[[:space:]]+\|"; then
    platform_variant="$(
        "$SDKMANAGER" --sdk_root="$SDK_ROOT" --list 2>/dev/null \
            | sed -n "s/^[[:space:]]*platforms;android-$API_LEVEL\.\([0-9][0-9]*\)[[:space:]]*.*/\1/p" \
            | sort -n | tail -1
    )"
    [[ -n "$platform_variant" ]] || fail "platform Android $API_LEVEL tidak tersedia pada katalog SDK"
    platform_package="platforms;android-$API_LEVEL.$platform_variant"
    log "Package platform exact tidak tersedia; memakai $platform_package dan memetakan direktori android-$API_LEVEL."
fi

"$SDKMANAGER" --sdk_root="$SDK_ROOT" \
    "platform-tools" \
    "$platform_package" \
    "build-tools;$BUILD_TOOLS"

platform_dir="$SDK_ROOT/platforms/android-$API_LEVEL"
if [[ ! -e "$platform_dir" && "$platform_package" != "platforms;android-$API_LEVEL" ]]; then
    variant_dir="${platform_package#platforms;android-}"
    ln -s "android-$variant_dir" "$platform_dir"
fi

if [[ ! -f "$LOCAL_PROPERTIES" ]]; then
    printf 'sdk.dir=%s\n' "${SDK_ROOT//\/\\/}" > "$LOCAL_PROPERTIES"
    TEMP_LOCAL_PROPERTIES=1
fi

cd "$PROJECT_ROOT"
prepare_aapt2_override
log "Menjalankan unit test: $TEST_CLASS"
gradle_args=(--no-daemon :app:testDebugUnitTest --tests "$TEST_CLASS")
if [[ -n "$AAPT2_OVERRIDE" ]]; then
    gradle_args=(--no-daemon "-Pandroid.aapt2FromMavenOverride=$AAPT2_OVERRIDE" :app:testDebugUnitTest --tests "$TEST_CLASS")
fi
./gradlew "${gradle_args[@]}"
log 'Unit test MockK selesai.'
