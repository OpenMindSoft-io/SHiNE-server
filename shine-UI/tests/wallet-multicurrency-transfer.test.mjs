import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { setSolanaCluster } from '../js/services/solana-rpc-gateway.js';
import {
  USDT_MAINNET_MINT, TOKEN_PROGRAM_ID, ASSOCIATED_TOKEN_PROGRAM_ID,
  getUsdtAsset, associatedTokenAddress, toAtomicAmount, formatAtomicAmount, encodeTransferChecked,
} from '../js/services/solana-usdt-service.js';
globalThis.window = { location: { pathname: '/wallet' } };
const { parseRouteFromPath, toPrettyPath } = await import('../js/router.js');

const code = (rel) => readFileSync(new URL(rel, import.meta.url), 'utf8');
const ctx = { Buffer, Uint8Array, TextEncoder, TextDecoder, console, setTimeout, crypto: globalThis.crypto };
vm.createContext(ctx);
vm.runInContext(code('../js/vendor/solana-web3.iife.min.js'), ctx);
const solana = ctx.solanaWeb3;

test('mainnet pins Tether official mint, devnet is explicitly separate', () => {
  setSolanaCluster('mainnet-beta');
  assert.deepEqual(getUsdtAsset(), { mint: USDT_MAINNET_MINT, label: 'USDT', test: false });
  setSolanaCluster('devnet');
  assert.equal(getUsdtAsset().test, true);
  assert.equal(getUsdtAsset().mint, '');
});

test('atomic amount parsing avoids floating point rounding and enforces decimals', () => {
  assert.equal(toAtomicAmount('0.000001'), 1n);
  assert.equal(toAtomicAmount('0,75'), 750_000n);
  assert.equal(toAtomicAmount('10.25'), 10_250_000n);
  assert.equal(formatAtomicAmount(10_250_000n), '10.25');
  assert.equal(toAtomicAmount('0.000000001', 9), 1n);
  assert.throws(() => toAtomicAmount('0.0000001'), /6/);
  assert.throws(() => toAtomicAmount('-1'), /сумму/);
  assert.throws(() => toAtomicAmount('0'), /диапазона/);
  assert.throws(() => toAtomicAmount('1e6'), /сумму/);
});

test('token ATA uses legacy Token Program, not Token-2022 or arbitrary mint', () => {
  const owner = solana.Keypair.generate().publicKey.toBase58();
  const mint = new solana.PublicKey(USDT_MAINNET_MINT);
  const tokenProgram = new solana.PublicKey(TOKEN_PROGRAM_ID);
  const associatedProgram = new solana.PublicKey(ASSOCIATED_TOKEN_PROGRAM_ID);
  const actual = associatedTokenAddress(solana, owner, mint);
  const expected = solana.PublicKey.findProgramAddressSync([
    new solana.PublicKey(owner).toBytes(), tokenProgram.toBytes(), mint.toBytes(),
  ], associatedProgram)[0];
  assert.equal(actual.toBase58(), expected.toBase58());
  assert.equal(solana.PublicKey.isOnCurve(new solana.PublicKey(owner).toBytes()), true);
});

test('wallet transfer route preserves selected SHiNE login', () => {
  globalThis.window = { location: { pathname: '/wallet/transfer/a%40example' } };
  assert.deepEqual(parseRouteFromPath('/wallet/transfer/a%40example'), {
    pageId: 'wallet-transfer-view', params: { recipientLogin: 'a@example' },
  });
  assert.equal(toPrettyPath('wallet-transfer-view'), 'wallet/transfer');
  assert.deepEqual(parseRouteFromPath('/wallet'), { pageId: 'wallet-view', params: {} });
});

test('chat route has direct transfer action, wallet no longer prompts for address', () => {
  const chat = code('../js/pages/chat-view.js');
  const wallet = code('../js/pages/wallet-view.js');
  const transfer = code('../js/pages/wallet-transfer-view.js');
  assert.match(chat, /createOverflowDots\(\{ className: 'app-overflow-dots--vertical' \}\)/);
  assert.match(chat, /navigate\(`wallet\/transfer\/\$\{encodeURIComponent\(chatId\)\}`\)/);
  assert.match(wallet, /navigate\('wallet\/transfer'\)/);
  assert.doesNotMatch(wallet, /window\.prompt\(t\('dialogs\.pages\.wallet_view\.prompt_002'/);
  assert.match(transfer, /resolveContactBlockchainAddress/);
  assert.match(transfer, /authService\.sendDirectMessage/);
  assert.match(transfer, /transferUsdt/);
});

test('SPL TransferChecked instruction uses exact u64 little-endian amount and 6 decimals', () => {
  const bytes = encodeTransferChecked(123_456_789n);
  assert.equal(bytes.length, 10);
  assert.equal(bytes[0], 12);
  assert.equal(bytes[9], 6);
  assert.equal(new DataView(bytes.buffer).getBigUint64(1, true), 123_456_789n);
});


test('chat transfer fixes recipient; wallet transfer has only free-address entry', () => {
  const transfer = code('../js/pages/wallet-transfer-view.js');
  assert.match(transfer, /const recipientLogin = recipientFromRoute;/);
  assert.match(transfer, /q\('recipient'\)\.readOnly = true;/);
  assert.match(transfer, /q\('notify-row'\)\.hidden = !recipientFromRoute;/);
  assert.match(transfer, /q\('notify'\)\.checked = Boolean\(recipientFromRoute\);/);
  assert.match(transfer, /const messageWanted = q\('notify'\)\.checked;/);
  assert.match(transfer, /if \(messageWanted && recipientLogin\)/);
  assert.match(transfer, /if \(recipientLogin\) \{/);
  assert.match(transfer, /toAddress = await resolveContactBlockchainAddress\(recipientLogin, endpoint\);/);
  assert.doesNotMatch(transfer, /data-clear-contact|data-search|data-contacts|wallet-transfer-contact-picker|authService\.listContacts/);
});

test('chat transfer action is directly before destructive-actions divider', () => {
  const chat = code('../js/pages/chat-view.js');
  const menu = chat.slice(chat.indexOf("items: () => [", chat.indexOf('chat-header-menu-btn')));
  const addToContacts = menu.indexOf("t('screens.chat_view.text_019')");
  const transfer = menu.indexOf("label: t('wallet_multi.transfer_to_contact')");
  const divider = menu.indexOf('{ divider: true }');
  const clearHistory = menu.indexOf("label: t('screens.chat_view.text_020')");
  assert.ok(addToContacts >= 0 && addToContacts < transfer && transfer < divider && divider < clearHistory);
  assert.equal(menu.slice(0, divider).match(/wallet_multi\.transfer_to_contact/g)?.length, 1);
});
