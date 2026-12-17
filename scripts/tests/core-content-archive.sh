#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
BCPROV_JAR="${BCPROV_JAR:-/usr/share/java/bcprov.jar}"
test -f "$BCPROV_JAR" || { echo 'Set BCPROV_JAR'; exit 2; }
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
B=SHiNE-server/shine-server-blockchain/src/main/java/blockchain
A=SHiNE-server/shine-server-archive/src
javac --release 17 -cp "$BCPROV_JAR" -d "$OUT" $(find "$B" -name '*.java') \
 SHiNE-server/shine-server-crypto/src/main/java/utils/crypto/{Ed25519Util,HashSHA256Util}.java \
 SHiNE-server/shine-server-config/src/main/java/utils/config/{ShineSignatureConstants,AppConfig,ServerEnvironment}.java \
 "$A/main/java/server/archive/ArchiveBlockPair.java" "$A/test/java/server/archive/M4ArchiveBlockPairCheck.java"
printf 'server.testMode=false\n' > "$OUT/application.properties"
java -cp "$OUT:$BCPROV_JAR" server.archive.M4ArchiveBlockPairCheck docs/Blockchain/vectors/core-data-v1.b64
