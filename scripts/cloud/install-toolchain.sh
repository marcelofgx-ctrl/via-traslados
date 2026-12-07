#!/usr/bin/env bash
# Linux x86_64 tools verified against the distributors' published checksums.
set -euo pipefail
via_tools=${VIA_TOOLCHAIN_DIR:-/workspace/scratch/via-android-toolchain}
[[ "$(uname -s)-$(uname -m)" == Linux-x86_64 ]]
mkdir -p "$via_tools"/{downloads,gradle-user,android-user,sdk/platforms,sdk/build-tools}

archive() {
    local url=$1 checksum=$2 method=$3
    local filename=${url##*/}
    local file="$via_tools/downloads/$filename"
    if [[ ! -f "$file" ]]; then
        local partial
        partial=$(mktemp "$file.XXXXXX")
        if ! curl -fsSL --retry 2 --max-time 300 "$url" -o "$partial" ||
            ! printf '%s  %s\n' "$checksum" "$partial" | "$method" --check --status; then
            rm -f "$partial"
            return 1
        fi
        mv "$partial" "$file"
    fi
    printf '%s  %s\n' "$checksum" "$file" | "$method" --check --status
}

jdk=OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz
if [[ ! -x "$via_tools/jdk17/bin/javac" ]]; then
    archive "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/$jdk" \
        0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4 sha256sum
    mkdir -p "$via_tools/jdk17"
    tar -xzf "$via_tools/downloads/$jdk" -C "$via_tools/jdk17" --strip-components=1
fi

node=node-v22.23.5-linux-x64.tar.xz
if [[ ! -x "$via_tools/node22/bin/node" ]]; then
    archive "https://nodejs.org/dist/v22.23.5/$node" \
        cdeb8670a0c81f51b4dc4ac61919f9b1ad917b304bf8221eb939570663d240f8 sha256sum
    mkdir -p "$via_tools/node22"
    tar -xJf "$via_tools/downloads/$node" -C "$via_tools/node22" --strip-components=1
fi

if [[ ! -x "$via_tools/gradle-8.9/bin/gradle" ]]; then
    archive https://downloads.gradle.org/distributions/gradle-8.9-bin.zip \
        d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab sha256sum
    unzip -oq "$via_tools/downloads/gradle-8.9-bin.zip" -d "$via_tools"
fi

android_package() {
    local url=$1 checksum=$2 source=$3 destination=$4 marker=$5
    [[ ! -f "$via_tools/sdk/$destination/$marker" ]] || return 0
    archive "https://dl.google.com/android/repository/$url" "$checksum" sha1sum
    local staging
    staging=$(mktemp -d "$via_tools/sdk/.extract-XXXXXX")
    unzip -q "$via_tools/downloads/$url" -d "$staging"
    mkdir -p "$via_tools/sdk/$destination"
    cp -a "$staging/$source/." "$via_tools/sdk/$destination/"
    rm -r "$staging"
}

android_package platform-35_r02.zip 0bb560a90a7a2cbd0dd8348224d518b638fe7949 android-35 platforms/android-35 android.jar
android_package build-tools_r34-linux.zip d6d58e0c6925a9e4d9a541e84cd1f405c2f9d2a9 android-14 build-tools/34.0.0 aapt
android_package build-tools_r35_linux.zip 2cfaa0bbb2336e9ec18ed3ecea84fa2e2af607bc android-15 build-tools/35.0.0 apksigner
android_package platform-tools_r37.0.3-linux.zip e1579b288a7ae4e9bc28dedec6a154d78b3c04ed platform-tools platform-tools adb

# Java does not consume the Cloud HTTPS proxy environment variables itself.
python3 - "$via_tools/gradle-user/gradle.properties" <<'PY'
import os
import sys
from pathlib import Path
from urllib.parse import urlsplit

path = Path(sys.argv[1])
proxy = os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy")
properties = []
if proxy:
    url = urlsplit(proxy)
    if url.scheme != "http" or not url.hostname or url.username or url.password:
        raise SystemExit("Se requiere un proxy HTTP sin credenciales para Gradle")
    for protocol in ("https", "http"):
        properties += [f"systemProp.{protocol}.proxyHost={url.hostname}",
                       f"systemProp.{protocol}.proxyPort={url.port or 80}"]
    trust = Path("/etc/ssl/certs/java/cacerts")
    if trust.is_file():
        properties.append(f"systemProp.javax.net.ssl.trustStore={trust}")
content = "\n".join(properties) + "\n"
if not path.exists() or path.read_text() != content:
    path.write_text(content)
PY

"$via_tools/jdk17/bin/javac" -version
"$via_tools/node22/bin/node" --version
JAVA_HOME="$via_tools/jdk17" GRADLE_USER_HOME="$via_tools/gradle-user" "$via_tools/gradle-8.9/bin/gradle" --version | sed -n '/^Gradle /p'
"$via_tools/sdk/platform-tools/adb" version | head -2
