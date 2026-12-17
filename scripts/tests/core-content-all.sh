#!/usr/bin/env bash
# Offline checks only. Requires JDK17+, bcprov jar, Node 22+ and Python 3. Viewer and ESP32 checks are separate.
set -euo pipefail
cd "$(dirname "$0")/../.."
D=scripts/tests
for check in core-content-codecs core-content-line-certificate core-content-archive; do bash "$D/$check.sh"; done
node --test shine-UI/tests/core-data-v1.test.mjs
python3 scripts/check_docs.py
