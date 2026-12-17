import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';
import {
  USER_PDA_SPACE, calculateUpgradeFunding, isUpgradeComplete, solFromLamports,
} from '../js/services/registration-upgrade-helpers.js';
const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const read = file => readFileSync(resolve(root, file), 'utf8');

test('обе регистрации оплачивают цену namespace с включённым депозитом PDA', () => {
  assert.equal(USER_PDA_SPACE, 768);
  const result = calculateUpgradeFunding({ namespaceFeeLamports: 20_000_000n, rentLamports: 6_000_000n });
  assert.equal(result.namespaceFee, 20_000_000n);
  assert.equal(result.rent, 6_000_000n);
  assert.equal(result.projectFee, 14_000_000n);
  assert.equal(result.networkReserve, 100_000n);
  assert.equal(result.requiredLamports, 20_100_000n);
  assert.equal(solFromLamports(result.requiredLamports), '0.020100');
  assert.throws(() => calculateUpgradeFunding({ namespaceFeeLamports: 5_000_000n, rentLamports: 6_000_000n }), /меньше депозита|remaining\.registration_upgrade\.price_below_rent/);
  assert.throws(() => calculateUpgradeFunding({ namespaceFeeLamports: -1, rentLamports: 0 }), /Некорректная|remaining\.registration_upgrade\.invalid_registration_price/);
});
test('после синхронизации Solana оба типа платных аккаунтов имеют статус PAID', () => {
  assert.equal(isUpgradeComplete('PAID'), true);
  assert.equal(isUpgradeComplete('FREE_CERT'), false);
  assert.equal(isUpgradeComplete('NOT_FOUND'), false);
  // Совместимость с предыдущим сервером при поэтапном обновлении.
  assert.equal(isUpgradeComplete('PAID_UPGRADED'), true);
  assert.equal(isUpgradeComplete('PAID_DIRECT'), true);
});
test('в настройках только бесплатным предлагается платный переход', () => {
  const settings = read('shine-UI/js/pages/settings-view.js');
  assert.match(settings, /info.registrationStatus !== 'FREE_CERT'/);
  assert.match(settings, /id="settings-account-tier" hidden/);
  assert.match(settings, /t\('dialogs\.modals\.settings_view\.label_004'\)/);
  const ru = JSON.parse(read('shine-UI/js/i18n/locales/ru.json'));
  assert.match(ru.dialogs.modals.settings_view.label_004, /Бесплатный аккаунт с ограниченными возможностями/);
  assert.doesNotMatch(settings, /settings-solana-registered/);
});
test('миграция БД делает статусы действительно едиными', () => {
  const migration = read('SHiNE-server/shine-server-db/src/main/resources/postgres/migration_v35.sql');
  assert.match(migration, /WHERE registration_status IN \('PAID_DIRECT', 'PAID_UPGRADED'\)/);
  assert.match(migration, /CHECK \(registration_status IN \('FREE_CERT', 'PAID'\)\)/);
  assert.match(migration, /'SOLANA', 'PAID',/);
  assert.match(migration, /free_data_item_id=EXCLUDED|old_user.free_data_item_id/);
  assert.doesNotMatch(migration, /DELETE FROM user_identity_current/);
  const dbInit = read('SHiNE-server/shine-server-db/src/main/java/shine/db/DatabaseInitializer.java');
  assert.match(dbInit, /POSTGRES_MIGRATION_V35_RESOURCE/);
});
test('роут settings/solana-upgrade действительно обслуживается', () => {
  const router = read('shine-UI/js/router.js');
  assert.match(router, /sub === 'solana-upgrade'\) return \{ pageId: 'registration-upgrade-view'/);
});
test('переход не переименовывает пользователя и не использует черновик обычной регистрации', () => {
  const upgrade = read('shine-UI/js/pages/registration-upgrade-view.js');
  assert.match(upgrade, /upgradeFreeUserOnSolana\(/);
  assert.match(upgrade, /checkLoginExistsOnSolana\(/);
  assert.match(upgrade, /getRegistrationStatus\(/);
  assert.match(upgrade, /isUpgradeComplete\(current.registrationStatus\)/);
  assert.match(upgrade, /namespace\.type !== 2|loadedNamespace\.type !== 2/);
  assert.match(upgrade, /getSolanaCluster\(\) === 'devnet'/);
  assert.match(upgrade, /fundDevnetRegistrationWallet\(/);
  assert.match(upgrade, /screen\.cleanup =/);
  assert.doesNotMatch(upgrade, /state\.registrationDraft|resetRegistrationFlow|createSessionForExistingUser/);
  const originalPayment = read('shine-UI/js/pages/registration-payment-view.js');
  assert.match(originalPayment, /export async function fundDevnetRegistrationWallet\(/);
});
