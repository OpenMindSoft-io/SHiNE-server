#!/usr/bin/env node
"use strict";

const fs = require("fs");
const path = require("path");
const {
  Connection,
  Keypair,
  SystemProgram,
  Transaction,
  sendAndConfirmTransaction,
} = require("@solana/web3.js");
const {
  TOKEN_2022_PROGRAM_ID,
  ExtensionType,
  getMintLen,
  createInitializeMintInstruction,
  createInitializePermanentDelegateInstruction,
  createInitializeNonTransferableMintInstruction,
  createSetAuthorityInstruction,
  AuthorityType,
} = require("@solana/spl-token");
const { createUmi } = require("@metaplex-foundation/umi-bundle-defaults");
const { createSignerFromKeypair, signerIdentity, percentAmount, none, some } = require("@metaplex-foundation/umi");
const { fromWeb3JsKeypair, fromWeb3JsPublicKey } = require("@metaplex-foundation/umi-web3js-adapters");
const { mplTokenMetadata, createV1, TokenStandard } = require("@metaplex-foundation/mpl-token-metadata");
const { PublicKey, assertRequired, clusterUrl, ensureArweaveUri, ensureDir, loadKeypair, nowStamp, parseEnvConfig, resolveConfigPath } = require("./js_common");

async function attachNftMetadata(cfg, cluster, payer, mintKeypair) {
  ensureArweaveUri("NFT_METADATA_URI", cfg.NFT_METADATA_URI);
  ensureArweaveUri("NFT_IMAGE_URL", cfg.NFT_IMAGE_URL);

  const umi = createUmi(clusterUrl(cluster));
  const payerSigner = createSignerFromKeypair(umi, fromWeb3JsKeypair(payer));
  const mintSigner = createSignerFromKeypair(umi, fromWeb3JsKeypair(mintKeypair));
  umi.use(signerIdentity(payerSigner));
  umi.use(mplTokenMetadata());

  const builder = createV1(umi, {
    mint: mintSigner,
    authority: payerSigner,
    payer: payerSigner,
    updateAuthority: payerSigner,
    name: cfg.NFT_NAME,
    symbol: cfg.NFT_SYMBOL,
    uri: cfg.NFT_METADATA_URI,
    sellerFeeBasisPoints: percentAmount(0),
    tokenStandard: TokenStandard.NonFungible,
    decimals: some(0),
    creators: none(),
    collection: none(),
    uses: none(),
    collectionDetails: none(),
    ruleSet: none(),
    printSupply: none(),
    primarySaleHappened: false,
    isMutable: true,
    isCollection: false,
    splTokenProgram: fromWeb3JsPublicKey(TOKEN_2022_PROGRAM_ID),
  });

  const result = await builder.sendAndConfirm(umi);
  return Buffer.from(result.signature).toString("base64");
}

async function main() {
  const cfg = parseEnvConfig(resolveConfigPath(process.argv[2], "nft-flow.config.env"));
  ["CLUSTER", "MAIN_KEYPAIR", "GOVERNANCE", "NFT_NAME", "NFT_SYMBOL", "NFT_METADATA_URI", "NFT_IMAGE_URL"].forEach((k) => assertRequired(cfg, k));

  const conn = new Connection(clusterUrl(cfg.CLUSTER), "confirmed");
  const main = loadKeypair(path.resolve(__dirname, "..", cfg.MAIN_KEYPAIR));
  const governance = new PublicKey(cfg.GOVERNANCE);
  const mint = Keypair.generate();
  const mintLen = getMintLen([ExtensionType.NonTransferable, ExtensionType.PermanentDelegate]);
  const rentMint = await conn.getMinimumBalanceForRentExemption(mintLen, "confirmed");

  const tx = new Transaction().add(
    SystemProgram.createAccount({
      fromPubkey: main.publicKey,
      newAccountPubkey: mint.publicKey,
      space: mintLen,
      lamports: rentMint,
      programId: TOKEN_2022_PROGRAM_ID,
    }),
    createInitializeNonTransferableMintInstruction(mint.publicKey, TOKEN_2022_PROGRAM_ID),
    createInitializePermanentDelegateInstruction(mint.publicKey, main.publicKey, TOKEN_2022_PROGRAM_ID),
    createInitializeMintInstruction(mint.publicKey, 0, main.publicKey, main.publicKey, TOKEN_2022_PROGRAM_ID),
    createSetAuthorityInstruction(mint.publicKey, main.publicKey, AuthorityType.MintTokens, governance, [], TOKEN_2022_PROGRAM_ID),
    createSetAuthorityInstruction(mint.publicKey, main.publicKey, AuthorityType.FreezeAccount, governance, [], TOKEN_2022_PROGRAM_ID),
    createSetAuthorityInstruction(mint.publicKey, main.publicKey, AuthorityType.PermanentDelegate, governance, [], TOKEN_2022_PROGRAM_ID)
  );
  const sig = await sendAndConfirmTransaction(conn, tx, [main, mint], { commitment: "confirmed" });
  const metadataSig = await attachNftMetadata(cfg, cfg.CLUSTER, main, mint);

  const runsDir = path.resolve(__dirname, "..", cfg.RUNS_DIR || "./local/runs");
  ensureDir(runsDir);
  const report = {
    createdAt: new Date().toISOString(),
    mint: mint.publicKey.toBase58(),
    governance: governance.toBase58(),
    metadataUri: cfg.NFT_METADATA_URI,
    imageUrl: cfg.NFT_IMAGE_URL,
    txMintTemplate: sig,
    txMetadata: metadataSig,
  };
  const reportPath = path.join(runsDir, `${nowStamp()}_nft_template.json`);
  fs.writeFileSync(reportPath, JSON.stringify(report, null, 2));

  console.log("NFT mint-шаблон с metadata создан.");
  console.log("mint:", report.mint);
  console.log("report:", reportPath);
}

main().catch((e) => {
  console.error(e?.message || e);
  process.exit(1);
});
