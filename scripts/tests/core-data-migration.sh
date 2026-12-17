#!/usr/bin/env bash
# Offline migration control-flow checks. No PostgreSQL or deployment.
set -euo pipefail
cd "$(dirname "$0")/../.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
db=SHiNE-server/shine-server-db/src/main
config=SHiNE-server/shine-server-config/src/main/java/utils/config
if command -v javac >/dev/null; then compiler=(javac --release 17); else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17)
fi
"${compiler[@]}" -d "$classes" "$config"/{AppConfig,ServerEnvironment}.java "$db"/java/shine/db/{DatabaseInitializer,KeyEncodingUtil}.java scripts/tests/CoreDataMigrationCheck.java
cp -r "$db/resources/postgres" "$classes/"
mkdir "$classes/prod" "$classes/test"
printf 'server.testMode=false\n' > "$classes/prod/application.properties"
printf 'server.testMode=true\nblockchain.protocolNamespace=test5511\n' > "$classes/test/application.properties"
(cd "$classes/prod"; SHINE_ALLOW_PUBLIC_RESET=yes java -cp "$classes" shine.db.CoreDataMigrationCheck false)
(cd "$classes/test"; SHINE_ALLOW_PUBLIC_RESET=yes java -cp "$classes" shine.db.CoreDataMigrationCheck true)
