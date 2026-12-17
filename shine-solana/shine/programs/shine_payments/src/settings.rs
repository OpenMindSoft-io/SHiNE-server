use solana_program::{pubkey, pubkey::Pubkey};

/// `CONFIG_SEED` — seed PDA основного конфига `shine_payments`.
pub const CONFIG_SEED: &[u8] = b"shine_payments_config";
/// `COEF_LIMIT_SEED` — seed PDA коэффициента, лимита и награды шага выплат.
pub const COEF_LIMIT_SEED: &[u8] = b"shine_payments_coef_limit";
/// `QUEUES_SEED` — seed PDA агрегатов очередей выплат.
pub const QUEUES_SEED: &[u8] = b"shine_payments_queues";
/// `INFLOW_VAULT_SEED` — seed PDA inflow-вольта, откуда исполняются выплаты.
pub const INFLOW_VAULT_SEED: &[u8] = b"shine_payments_inflow_vault";
/// `Q1_TICKET_SEED` — seed PDA тикетов очереди 1.
pub const Q1_TICKET_SEED: &[u8] = b"shine_payments_q1_ticket";
/// `Q2_TICKET_SEED` — seed PDA тикетов очереди 2.
pub const Q2_TICKET_SEED: &[u8] = b"shine_payments_q2_ticket";
/// `Q3_TICKET_SEED` — seed PDA тикетов очереди 3.
pub const Q3_TICKET_SEED: &[u8] = b"shine_payments_q3_ticket";
/// `MANAGER_ALLOWANCE_SEED` — seed PDA лимитов менеджера.
pub const MANAGER_ALLOWANCE_SEED: &[u8] = b"shine_p_manager_allow";

/// `CONFIG_SPACE` — размер (в байтах) PDA `ConfigState`.
pub const CONFIG_SPACE: usize = 8 + 160;
/// `COEF_LIMIT_SPACE` — размер (в байтах) PDA `CoefLimitState`.
pub const COEF_LIMIT_SPACE: usize = 8 + 96;
/// `QUEUES_SPACE` — размер (в байтах) PDA `QueuesState`.
pub const QUEUES_SPACE: usize = 8 + 192;
/// `INFLOW_VAULT_SPACE` — размер (в байтах) PDA `VaultState`.
pub const INFLOW_VAULT_SPACE: usize = 8 + 32;
/// `TICKET_SPACE` — размер (в байтах) PDA `TicketState`.
pub const TICKET_SPACE: usize = 8 + 160;
/// `MANAGER_ALLOWANCE_SPACE` — размер (в байтах) PDA `ManagerAllowanceState`.
pub const MANAGER_ALLOWANCE_SPACE: usize = 8 + 128;

/// `COEF_SCALE_PPM` — масштаб fixed-point для коэффициента (ppm = parts per million).
pub const COEF_SCALE_PPM: u64 = 1_000_000;
/// `START_COEF_PPM` — стартовый коэффициент выплаты при инициализации (`5_000_000` = 5.0x).
pub const START_COEF_PPM: u64 = 5_000_000;
/// `START_LIMIT_USD_CENTS` — стартовый лимит Q1 в USD-центах (10_000 USD).
pub const START_LIMIT_USD_CENTS: u64 = 10_000 * 100;
/// `START_CALL_REWARD_LAMPORTS` — стартовая награда за вызов `step_payout` (0.008 SOL).
pub const START_CALL_REWARD_LAMPORTS: u64 = 8_000_000;
/// `MAX_CALL_REWARD_LAMPORTS` — верхняя граница награды за шаг выплат (0.01 SOL).
pub const MAX_CALL_REWARD_LAMPORTS: u64 = 10_000_000;
/// `MIN_TICKET_PURCHASE_LAMPORTS` — минимальная сумма покупки тикета (0.1 SOL), для всех
/// способов покупки. Награда за шаг выплаты (до `MAX_CALL_REWARD_LAMPORTS`) остаётся малой
/// долей тикета, поэтому плодить мелкие тикеты ради награды невыгодно; а выплата по такому
/// тикету заведомо выше rent-минимума, так что новый пустой кошелёк её примет.
pub const MIN_TICKET_PURCHASE_LAMPORTS: u64 = 100_000_000;
/// `USD_CENTS_SCALE` — масштаб USD-центов (1 USD = 100 центов).
pub const USD_CENTS_SCALE: u64 = 100;
/// `LAMPORTS_PER_SOL` — количество лампортов в 1 SOL.
pub const LAMPORTS_PER_SOL: u64 = 1_000_000_000;

/// `ORACLE_MAX_AGE_SECS` — максимальный возраст oracle-цены (в секундах), допустимый для расчетов.
pub const ORACLE_MAX_AGE_SECS: u64 = 120;
/// `ORACLE_MAX_CONFIDENCE_PPM` — максимальная относительная ширина доверительного интервала oracle-цены.
/// Если `conf / price` выше этого порога, цена считается слишком неопределённой для покупки и payout.
pub const ORACLE_MAX_CONFIDENCE_PPM: u64 = 100_000; // 10%
/// `PYTH_SOL_USD_FEED_ID` — feed id Pyth для пары SOL/USD.
pub const PYTH_SOL_USD_FEED_ID: &str =
    "0xef0d8b6fda2ceba41da15d4095d1da392a0d2f8ed0c6c7bc0f4cfac8c280b56d";
/// `PYTH_SOL_USD_ACCOUNT` — адрес аккаунта Pyth price update для SOL/USD.
pub const PYTH_SOL_USD_ACCOUNT: &str = "7UVimffxr9ow1uXYxsr4LHAcV58mLzhmwaeKvJ1pjLiE";

/// `RESERVED_RECIPIENTS` — адреса, которые нельзя указать получателем выплаты: System Program,
/// sysvar, встроенные программы и загрузчики, SPL-программы, сжигатель и программы SHiNE.
/// Runtime не даёт зачислять лампорты на такие аккаунты (они исполняемые или понижаются до
/// read-only), и тикет с таким получателем навсегда остановил бы очередь. Список отсекает
/// известные адреса при вводе; любой исполняемый получатель дополнительно ловится в
/// `step_payout` (тикет закрывается пропуском).
pub const RESERVED_RECIPIENTS: &[Pubkey] = &[
    // System Program (он же Pubkey::default()) и владелец sysvar.
    pubkey!("11111111111111111111111111111111"),
    pubkey!("Sysvar1111111111111111111111111111111111111"),
    // Sysvar-аккаунты.
    pubkey!("SysvarC1ock11111111111111111111111111111111"),
    pubkey!("SysvarRent111111111111111111111111111111111"),
    pubkey!("SysvarEpochSchedu1e111111111111111111111111"),
    pubkey!("SysvarFees111111111111111111111111111111111"),
    pubkey!("Sysvar1nstructions1111111111111111111111111"),
    pubkey!("SysvarRecentB1ockHashes11111111111111111111"),
    pubkey!("SysvarRewards111111111111111111111111111111"),
    pubkey!("SysvarS1otHashes111111111111111111111111111"),
    pubkey!("SysvarS1otHistory11111111111111111111111111"),
    pubkey!("SysvarStakeHistory1111111111111111111111111"),
    pubkey!("SysvarEpochRewards1111111111111111111111111"),
    pubkey!("SysvarLastRestartS1ot1111111111111111111111"),
    // Загрузчики и встроенные программы.
    pubkey!("NativeLoader1111111111111111111111111111111"),
    pubkey!("BPFLoader1111111111111111111111111111111111"),
    pubkey!("BPFLoader2111111111111111111111111111111111"),
    pubkey!("BPFLoaderUpgradeab1e11111111111111111111111"),
    pubkey!("LoaderV411111111111111111111111111111111111"),
    pubkey!("Config1111111111111111111111111111111111111"),
    pubkey!("Stake11111111111111111111111111111111111111"),
    pubkey!("StakeConfig11111111111111111111111111111111"),
    pubkey!("Vote111111111111111111111111111111111111111"),
    pubkey!("ComputeBudget111111111111111111111111111111"),
    pubkey!("AddressLookupTab1e1111111111111111111111111"),
    pubkey!("Ed25519SigVerify111111111111111111111111111"),
    pubkey!("KeccakSecp256k11111111111111111111111111111"),
    pubkey!("Feature111111111111111111111111111111111111"),
    // Сжигатель: зачисленное туда сгорает.
    pubkey!("1nc1nerator11111111111111111111111111111111"),
    // SPL-программы.
    pubkey!("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"),
    pubkey!("TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"),
    pubkey!("ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"),
    pubkey!("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"),
    pubkey!("Memo1UhkJRfHyvLMcVucJwxXeuD728EqVDDwQDxFMNo"),
    // Программы SHiNE (shine_payments — проверяется отдельно через crate::ID).
    pubkey!("SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6"),
    pubkey!("SHiGxGsXGioQYCYhchQ5R7KWoxN5UjFAFsucPf6sfnh"),
];

/// `DEFAULT_DAO_TREASURY` — адрес native treasury основного DAO. Он записывается
/// в новый Config PDA при публичном `init`; для каждого кластера его можно заменить
/// отдельной инструкцией, подписанной текущей upgrade authority программы.
pub const DEFAULT_DAO_TREASURY: &str = "AcJRevXj3Yux2ecxXromMwwxEpPBz6AN53hH6KdqWJ9A";
