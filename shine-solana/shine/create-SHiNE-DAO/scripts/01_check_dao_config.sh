#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG_PATH="${1:-$SCRIPT_DIR/../dao.config.env}"

if [[ ! -f "$CONFIG_PATH" ]]; then
  echo "Ошибка: не найден конфиг $CONFIG_PATH"
  exit 1
fi

# shellcheck disable=SC1090
source "$CONFIG_PATH"

require_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Ошибка: команда '$1' не найдена"
    exit 1
  fi
}

require_cmd solana
require_cmd solana-keygen
require_cmd node

if [[ -z "${DAO_REALM_NAME:-}" || -z "${DAO_CLUSTER:-}" || -z "${DAO_ISSUER_KEYPAIR:-}" || -z "${SPL_GOVERNANCE_PROGRAM_ID:-}" || -z "${DAO_GOV_TOKEN_MINT:-}" ]]; then
  echo "Ошибка: обязательные поля конфига пустые"
  exit 1
fi

if [[ ! -f "$DAO_ISSUER_KEYPAIR" ]]; then
  echo "Ошибка: keypair не найден: $DAO_ISSUER_KEYPAIR"
  exit 1
fi

if ! [[ "${DAO_VOTING_TIME_SEC}" =~ ^[0-9]+$ ]] || ! [[ "${DAO_APPROVAL_THRESHOLD_PERCENT}" =~ ^[0-9]+$ ]]; then
  echo "Ошибка: числовые параметры заданы некорректно"
  exit 1
fi

if (( DAO_APPROVAL_THRESHOLD_PERCENT < 51 || DAO_APPROVAL_THRESHOLD_PERCENT > 100 )); then
  echo "Ошибка: DAO_APPROVAL_THRESHOLD_PERCENT должен быть в диапазоне 51..100"
  exit 1
fi

ISSUER_PUBKEY="$(solana-keygen pubkey "$DAO_ISSUER_KEYPAIR")"
ISSUER_BALANCE="$(solana balance "$ISSUER_PUBKEY" --url "$DAO_CLUSTER" 2>/dev/null || true)"
MINT_PUBKEY="$DAO_GOV_TOKEN_MINT"

if ! node -e "const { PublicKey } = require('@solana/web3.js'); new PublicKey(process.argv[1])" "$MINT_PUBKEY" >/dev/null 2>&1; then
  echo "Ошибка: DAO_GOV_TOKEN_MINT не является валидным pubkey"
  exit 1
fi

REALM_PDA="$(node - "$DAO_REALM_NAME" "$SPL_GOVERNANCE_PROGRAM_ID" <<'NODE'
const { PublicKey } = require("@solana/web3.js");
const realmName = process.argv[2];
const programId = new PublicKey(process.argv[3]);
const [pda] = PublicKey.findProgramAddressSync(
  [Buffer.from("governance"), Buffer.from(realmName, "utf8")],
  programId
);
console.log(pda.toBase58());
NODE
)"

REALM_EXISTS="no"
if solana account "$REALM_PDA" --url "$DAO_CLUSTER" >/dev/null 2>&1; then
  REALM_EXISTS="yes"
fi

MINT_EXISTS="no"
if solana account "$MINT_PUBKEY" --url "$DAO_CLUSTER" >/dev/null 2>&1; then
  MINT_EXISTS="yes"
fi

cat <<EOF
============================================================
ПРОВЕРКА create-SHiNE-DAO
------------------------------------------------------------
Сеть:                     $DAO_CLUSTER
Realm name:               $DAO_REALM_NAME
Realm PDA:                $REALM_PDA
Realm уже существует:     $REALM_EXISTS
Governance program:       $SPL_GOVERNANCE_PROGRAM_ID
Governance mint:          $MINT_PUBKEY
Mint уже существует:      $MINT_EXISTS
Эмиттер (issuer):         $ISSUER_PUBKEY
Баланс эмиттера:          ${ISSUER_BALANCE:-unknown}
Governance NFT name:      $DAO_GOV_NFT_NAME
Governance NFT symbol:    $DAO_GOV_NFT_SYMBOL
Voting time (sec):        $DAO_VOTING_TIME_SEC
Threshold %:              $DAO_APPROVAL_THRESHOLD_PERCENT
Конфиг:                   $CONFIG_PATH
============================================================
EOF

if [[ "$REALM_EXISTS" == "yes" ]]; then
  echo "Стоп: realm с таким именем уже существует."
  echo "Поменяйте DAO_REALM_NAME и запустите снова."
  exit 1
fi

echo "Проверка пройдена."
