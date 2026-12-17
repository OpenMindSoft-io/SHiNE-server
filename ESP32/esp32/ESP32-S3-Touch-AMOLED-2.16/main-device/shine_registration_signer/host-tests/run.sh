#!/usr/bin/env bash
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
# Linux: g++, libsodium-dev, libmbedtls-dev (mbedTLS 3.x).
g++ -std=c++17 -I"$HERE/.." "$HERE/certificate_vector.cpp" -lsodium -lmbedcrypto -o "$TMP/vector"
"$TMP/vector" > "$TMP/actual.hex"
cmp "$HERE/certificate_v1.hex" "$TMP/actual.hex"
echo 'PASS: ESP32 certificate equals Java reference vector, tamper rejection'
