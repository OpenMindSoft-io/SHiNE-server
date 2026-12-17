#!/usr/bin/env node
"use strict";

const fs = require("fs");
const path = require("path");
const readline = require("readline");
const BN = require("bn.js");
const {
  Connection,
  PublicKey,
  Transaction,
  sendAndConfirmTransaction,
} = require("@solana/web3.js");
const {
  TOKEN_PROGRAM_ID,
  getAssociatedTokenAddressSync,
  getAccount,
} = require("@solana/spl-token");
const {
  MintMaxVoteWeightSource,
  VoteThreshold,
  VoteThresholdType,
  VoteTipping,
  GovernanceConfig,
  PROGRAM_VERSION_V3,
  GoverningTokenConfigAccountArgs,
  GoverningTokenType,
  withCreateRealm,
  withCreateTokenOwnerRecord,
  withCreateGovernance,
  withCreateNativeTreasury,
} = require("@solana/spl-governance");
const { clusterUrl, ensureDir, loadKeypair, parseEnvConfig, resolveConfigPath, nowStamp } = require("./js_common");

function lamportsToSol(lamports) {
  return Number(lamports) / 1_000_000_000;
}

async function askYes() {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  const answer = await new Promise((resolve) =>
    rl.question("Введите YES для создания DAO: ", resolve)
  );
  rl.close();
  return answer.trim() === "YES";
}

async function main() {
  const configPath = resolveConfigPath(process.argv[2], "dao.config.env");
  if (!fs.existsSync(configPath)) throw new Error(`Конфиг не найден: ${configPath}`);

  const cfg = parseEnvConfig(configPath);
  [
    "DAO_CLUSTER",
    "DAO_REALM_NAME",
    "DAO_GOV_NFT_NAME",
    "DAO_GOV_NFT_SYMBOL",
    "DAO_ISSUER_KEYPAIR",
    "SPL_GOVERNANCE_PROGRAM_ID",
    "DAO_GOV_TOKEN_MINT",
  ].forEach((k) => {
    if (!cfg[k]) throw new Error(`В конфиге отсутствует обязательный параметр: ${k}`);
  });

  const cluster = cfg.DAO_CLUSTER;
  const connection = new Connection(clusterUrl(cluster), "confirmed");
  const issuer = loadKeypair(path.resolve(cfg.DAO_ISSUER_KEYPAIR));
  const governanceProgramId = new PublicKey(cfg.SPL_GOVERNANCE_PROGRAM_ID);
  const mint = new PublicKey(cfg.DAO_GOV_TOKEN_MINT);

  const mintInfoBefore = await connection.getParsedAccountInfo(mint, "confirmed");
  if (!mintInfoBefore.value) throw new Error(`Governing mint не найден: ${mint.toBase58()}`);
  const mintAccountBefore = await connection.getAccountInfo(mint, "confirmed");
  if (!mintAccountBefore || !mintAccountBefore.owner.equals(TOKEN_PROGRAM_ID)) {
    throw new Error(`Mint должен быть классическим SPL Token mint: ${mint.toBase58()}`);
  }

  const mintParsed = mintInfoBefore.value.data.parsed.info;
  const mintAuthorityBefore = mintParsed.mintAuthority || null;
  const freezeAuthorityBefore = mintParsed.freezeAuthority || null;
  const issuerAta = getAssociatedTokenAddressSync(mint, issuer.publicKey, false, TOKEN_PROGRAM_ID);
  const issuerAtaInfo = await getAccount(connection, issuerAta, "confirmed").catch(() => null);

  const [realmPda] = PublicKey.findProgramAddressSync(
    [Buffer.from("governance"), Buffer.from(cfg.DAO_REALM_NAME, "utf8")],
    governanceProgramId
  );
  if ((await connection.getAccountInfo(realmPda)) !== null) {
    throw new Error(`Realm уже существует: ${realmPda.toBase58()}`);
  }

  const startBalance = await connection.getBalance(issuer.publicKey, "confirmed");
  console.log("============================================================");
  console.log("CREATE SHiNE DAO FROM EXISTING GOVERNANCE MINT");
  console.log("------------------------------------------------------------");
  console.log("Сеть:            ", cluster);
  console.log("Realm name:      ", cfg.DAO_REALM_NAME);
  console.log("Realm PDA:       ", realmPda.toBase58());
  console.log("Issuer:          ", issuer.publicKey.toBase58());
  console.log("Governance mint: ", mint.toBase58());
  console.log("Issuer ATA:      ", issuerAta.toBase58());
  console.log("Issuer ATA есть: ", issuerAtaInfo ? "yes" : "no");
  console.log("Issuer ATA amount:", issuerAtaInfo ? issuerAtaInfo.amount.toString() : "0");
  console.log("Баланс до:       ", `${lamportsToSol(startBalance)} SOL`);
  console.log("Mint authority:  ", mintAuthorityBefore || "null");
  console.log("Freeze authority:", freezeAuthorityBefore || "null");
  console.log("============================================================");

  if (!(await askYes())) {
    console.log("Отменено.");
    return;
  }

  const ixRealm = [];
  const communityTokenConfig = new GoverningTokenConfigAccountArgs({
    voterWeightAddin: undefined,
    maxVoterWeightAddin: undefined,
    tokenType: GoverningTokenType.Liquid,
  });
  const realmPk = await withCreateRealm(
    ixRealm,
    governanceProgramId,
    PROGRAM_VERSION_V3,
    cfg.DAO_REALM_NAME,
    issuer.publicKey,
    mint,
    issuer.publicKey,
    undefined,
    MintMaxVoteWeightSource.FULL_SUPPLY_FRACTION,
    new BN(1),
    communityTokenConfig,
    undefined
  );
  const sigRealm = await sendAndConfirmTransaction(connection, new Transaction().add(...ixRealm), [issuer], {
    commitment: "confirmed",
  });

  const ixTokenOwnerRecord = [];
  const tokenOwnerRecordPk = await withCreateTokenOwnerRecord(
    ixTokenOwnerRecord,
    governanceProgramId,
    PROGRAM_VERSION_V3,
    realmPk,
    issuer.publicKey,
    mint,
    issuer.publicKey
  );
  const sigTokenOwnerRecord = await sendAndConfirmTransaction(
    connection,
    new Transaction().add(...ixTokenOwnerRecord),
    [issuer],
    { commitment: "confirmed" }
  );

  const governanceConfig = new GovernanceConfig({
    communityVoteThreshold: new VoteThreshold({ type: VoteThresholdType.YesVotePercentage, value: Number(cfg.DAO_APPROVAL_THRESHOLD_PERCENT || 51) }),
    minCommunityTokensToCreateProposal: new BN(1),
    minInstructionHoldUpTime: 0,
    baseVotingTime: Number(cfg.DAO_VOTING_TIME_SEC || 86400),
    communityVoteTipping: VoteTipping.Early,
    minCouncilTokensToCreateProposal: new BN(0),
    councilVoteThreshold: new VoteThreshold({ type: VoteThresholdType.Disabled }),
    councilVetoVoteThreshold: new VoteThreshold({ type: VoteThresholdType.Disabled }),
    communityVetoVoteThreshold: new VoteThreshold({ type: VoteThresholdType.Disabled }),
    councilVoteTipping: VoteTipping.Disabled,
    votingCoolOffTime: 0,
    depositExemptProposalCount: 0,
  });

  const ixGov = [];
  const governancePk = await withCreateGovernance(
    ixGov,
    governanceProgramId,
    PROGRAM_VERSION_V3,
    realmPk,
    realmPk,
    governanceConfig,
    tokenOwnerRecordPk,
    issuer.publicKey,
    issuer.publicKey
  );
  const treasuryPk = await withCreateNativeTreasury(ixGov, governanceProgramId, PROGRAM_VERSION_V3, governancePk, issuer.publicKey);
  const sigGov = await sendAndConfirmTransaction(connection, new Transaction().add(...ixGov), [issuer], {
    commitment: "confirmed",
  });

  const report = {
    createdAt: new Date().toISOString(),
    cluster,
    realmName: cfg.DAO_REALM_NAME,
    governanceProgramId: governanceProgramId.toBase58(),
    governingMint: mint.toBase58(),
    issuer: issuer.publicKey.toBase58(),
    issuerAta: issuerAta.toBase58(),
    realm: realmPk.toBase58(),
    governance: governancePk.toBase58(),
    nativeTreasury: treasuryPk.toBase58(),
    tokenOwnerRecord: tokenOwnerRecordPk.toBase58(),
    mintAuthorityBefore,
    freezeAuthorityBefore,
    txRealm: sigRealm,
    txTokenOwnerRecord: sigTokenOwnerRecord,
    txGovernanceTreasury: sigGov,
    communityTokenType: "Liquid",
  };
  const runsDir = path.resolve(__dirname, "..", "local", "runs");
  ensureDir(runsDir);
  const reportPath = path.join(runsDir, `${nowStamp()}_create_dao_from_existing_mint.json`);
  fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));

  console.log("DAO created.");
  console.log("communityMint:", mint.toBase58());
  console.log("realm:", realmPk.toBase58());
  console.log("governance:", governancePk.toBase58());
  console.log("nativeTreasury:", treasuryPk.toBase58());
  console.log("tokenOwnerRecord:", tokenOwnerRecordPk.toBase58());
  console.log("spentSol:", "see report via tx fees + rent");
  console.log("report:", reportPath);
}

main().catch((e) => {
  console.error("CreateDAO error:", e?.message || e);
  process.exit(1);
});
