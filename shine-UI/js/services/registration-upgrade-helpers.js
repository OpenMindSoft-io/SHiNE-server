import { t } from '../i18n/index.js';
/** Единая стоимость регистрации: цена namespace уже включает депозит PDA. */
export const USER_PDA_SPACE = 768; // shine-solana/shine/programs/shine_users/src/settings.rs
// Запас для предварительной проверки баланса; сеть списывает фактическую комиссию.
export const REGISTRATION_NETWORK_RESERVE_LAMPORTS = 100_000n;
export const UPGRADE_TEST_TOPUP_SOL = 0.04;
export const LAMPORTS_PER_SOL = 1_000_000_000;

export function calculateRegistrationFunding({ namespaceFeeLamports, rentLamports }) {
  const namespaceFee = BigInt(namespaceFeeLamports);
  const rent = BigInt(rentLamports);
  if (namespaceFee < 0n || rent < 0n) throw new Error(t('remaining.registration_upgrade.invalid_registration_price'));
  if (namespaceFee < rent) {
    throw new Error(t('remaining.registration_upgrade.price_below_rent', { price: solFromLamports(namespaceFee), rent: solFromLamports(rent) }));
  }
  const projectFee = namespaceFee - rent;
  const requiredLamports = namespaceFee + REGISTRATION_NETWORK_RESERVE_LAMPORTS;
  return { requiredLamports, namespaceFee, rent, projectFee, networkReserve: REGISTRATION_NETWORK_RESERVE_LAMPORTS };
}

// Существующие потребители используют это имя; формула общая для обоих сценариев.
export const calculateUpgradeFunding = calculateRegistrationFunding;

export function isUpgradeComplete(status) {
  // Старые серверы могут временно вернуть старые значения при последовательном развёртывании.
  return status === 'PAID' || status === 'PAID_DIRECT' || status === 'PAID_UPGRADED';
}

export function solFromLamports(lamports) {
  return (Number(lamports) / LAMPORTS_PER_SOL).toFixed(6);
}
