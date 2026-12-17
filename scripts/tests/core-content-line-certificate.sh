#!/usr/bin/env bash
# Автономные проверки реальных кодеков, ordinal helper и регистрационного сертификата.
set -euo pipefail
cd "$(dirname "$0")/../.."
BCPROV_JAR="${BCPROV_JAR:-/usr/share/java/bcprov.jar}"
test -f "$BCPROV_JAR" || { echo 'Set BCPROV_JAR'; exit 2; }
CLASSES=$(mktemp -d)
trap 'rm -rf "$CLASSES"' EXIT
B=SHiNE-server/shine-server-blockchain/src/main/java/blockchain
N=SHiNE-server/shine-server-net-protocol/src
A=SHiNE-server/shine-server-archive/src
C=SHiNE-server/shine-server-config/src/main/java/utils/config
javac --release 17 -cp "$BCPROV_JAR" -d "$CLASSES" $(find "$B" -name '*.java') \
  SHiNE-server/shine-server-crypto/src/main/java/utils/crypto/{Ed25519Util,HashSHA256Util}.java \
  "$C"/{ShineSignatureConstants,AppConfig,ServerEnvironment}.java \
  SHiNE-server/shine-server-db/src/main/java/shine/db/entities/BlockEntry.java \
  "$N/main/java/server/logic/ws_protocol/JSON/handlers/blockchain/Net_AddBlock_Handler_utils/LineContinuity.java" \
  "$N/test/java/server/logic/ws_protocol/JSON/handlers/blockchain/M2LineContinuityCheck.java" \
  "$A/main/java/server/archive/registration/"{RegistrarSigner,LocalRegistrarSigner,FreeRegistrationCertificateV1}.java \
  "$A/test/java/server/archive/FreeRegistrationCertificateV1Check.java"
java -cp "$CLASSES:$BCPROV_JAR" server.logic.ws_protocol.JSON.handlers.blockchain.M2LineContinuityCheck
java -cp "$CLASSES:$BCPROV_JAR" server.archive.FreeRegistrationCertificateV1Check
