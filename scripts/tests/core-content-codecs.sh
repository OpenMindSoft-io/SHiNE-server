#!/usr/bin/env bash
# Автономная проверка блокчейн-модуля при недоступном Gradle. Без деплоя/сети.
set -euo pipefail
cd "$(dirname "$0")/../.."
BCPROV_JAR="${BCPROV_JAR:-/usr/share/java/bcprov.jar}"
test -f "$BCPROV_JAR" || { echo 'Set BCPROV_JAR to an existing bcprov jar'; exit 2; }
CLASSES=$(mktemp -d)
trap 'rm -rf "$CLASSES"' EXIT
B=SHiNE-server/shine-server-blockchain/src/main/java/blockchain
T=SHiNE-server/shine-server-blockchain/src/test/java/blockchain
javac --release 17 -cp "$BCPROV_JAR" -d "$CLASSES" $(find "$B" -name '*.java') \
  SHiNE-server/shine-server-crypto/src/main/java/utils/crypto/{Ed25519Util,HashSHA256Util}.java \
  SHiNE-server/shine-server-config/src/main/java/utils/config/{ShineSignatureConstants,AppConfig,ServerEnvironment}.java
javac --release 17 -cp "$CLASSES:$BCPROV_JAR" -d "$CLASSES" "$T"/body/*ContentBody.java "$T/StageAProtocolChecks.java"
javac --release 17 -cp "$CLASSES:$BCPROV_JAR" -d "$CLASSES" scripts/tests/ServerEnvironmentCheck.java
VECTOR="$PWD/docs/Blockchain/vectors/core-data-v1.b64"
mkdir "$CLASSES/test-env" "$CLASSES/prod-env" "$CLASSES/invalid-env"
printf 'server.testMode=false\n' > "$CLASSES/prod-env/application.properties"
java -cp "$CLASSES/prod-env:$CLASSES:$BCPROV_JAR" blockchain.StageAProtocolChecks
printf 'server.testMode=oops\n' > "$CLASSES/invalid-env/application.properties"
(cd "$CLASSES/test-env"; java -cp "$CLASSES:$BCPROV_JAR" ServerEnvironmentCheck true "$VECTOR")
(cd "$CLASSES/prod-env"; java -cp "$CLASSES:$BCPROV_JAR" ServerEnvironmentCheck false "$VECTOR")
(cd "$CLASSES/invalid-env"; java -cp "$CLASSES:$BCPROV_JAR" ServerEnvironmentCheck true "$VECTOR")
