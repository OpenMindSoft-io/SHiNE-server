# Программа `shine_payments`

Документ описывает текущее целевое поведение программы `shine_payments`.

Текущая целевая реализация программы:

- без Anchor;
- без использования вспомогательной зависимости из `programs/common`;
- на чистом `solana_program` с ручным разбором инструкций, PDA и состояний.

Назначение программы:

- хранить общие настройки экономической модели платежей и выплат;
- принимать покупку тикетов очереди выплат;
- хранить три очереди и отдельные ticket PDA;
- выдавать лимиты менеджерам на ручное добавление тикетов;
- выполнять пошаговые выплаты из inflow-вольта.

Если код и этот документ расходятся, нужно в том же изменении синхронизировать либо код, либо документ.

## 1. Program ID

Текущий program id:

- `SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v`

Дефолтная казна для нового публичного `init`:

- `DEFAULT_DAO_TREASURY`: `AcJRevXj3Yux2ecxXromMwwxEpPBz6AN53hH6KdqWJ9A`.

Это только начальное значение Config PDA. Реальную казну конкретного кластера
хранит `ConfigState.dao_treasury`; её меняет `update_dao_treasury`. Право менять
казну, коэффициент и менеджерские лимиты определяется текущей upgrade authority
ProgramData, а не адресом казны.

## 2. Основная модель

`shine_payments` разделяет две вещи:

1. регистрацию долга/обязательств через тикеты;
2. фактическую выплату через отдельный inflow-вольт.

Это важно:

- покупка тикета не означает немедленную выплату из вольта;
- payout выполняется отдельной инструкцией `step_payout`;
- inflow-вольт должен быть заранее или отдельно пополнен.

## 3. PDA и seed-правила

### 3.1. Single PDA

- config: `shine_payments_config`
- coef/limit: `shine_payments_coef_limit`
- queues: `shine_payments_queues`
- inflow vault: `shine_payments_inflow_vault`

### 3.2. Ticket PDA

- queue 1 seed prefix: `shine_payments_q1_ticket`
- queue 2 seed prefix: `shine_payments_q2_ticket`
- queue 3 seed prefix: `shine_payments_q3_ticket`
- второй seed: `ticket_index` в little-endian `u64`

### 3.3. Manager allowance PDA

- seed prefix: `shine_p_manager_allow`
- второй seed: `manager_wallet.as_ref()`

### 3.4. Правило создания PDA (защита от «минирования» адреса)

Все адреса PDA детерминированы (особенно тикеты: seed + последовательный `ticket_index`),
поэтому злоумышленник может заранее вычислить адрес будущего тикета и перевести на него
немного лампортов обычным system-переводом. Если бы создание шло строго через
`system_instruction::create_account`, такой «подсев» приводил бы к ошибке
«account already in use» и навсегда блокировал бы покупку/добавление тикета (griefing-DoS).

Поэтому `create_pda_account` создаёт аккаунт устойчиво к предзаполненному балансу:

- если на адресе нет лампортов — обычный `create_account` (быстрый путь);
- если лампорты уже есть — «создание поверх предзаполненного»: добор ренты переводом,
  затем `allocate` + `assign` под подписью PDA.

Признак «инициализируемого» аккаунта (`is_uninitialized_account`) — пустые данные и
владелец System Program; условие нулевого баланса намеренно не проверяется. Уже созданный
программой PDA имеет данные/владельца = program id и повторно инициализирован не будет.

## 4. Состояния программы

### 4.1. `ConfigState`

Поля:

- `version: u8`
- `dao_treasury: Pubkey` — получатель доходов DAO; не является административным signer;
- `inflow_vault: Pubkey`

### 4.2. `CoefLimitState`

Поля:

- `version: u8`
- `coef_ppm: u64`
- `limit_usd_cents: u64`
- `call_reward_lamports: u64`

Смысл:

- `coef_ppm` — множитель payout в ppm;
- `limit_usd_cents` — лимит суммы очереди Q1;
- `call_reward_lamports` — награда вызывающему `step_payout`.

### 4.3. `QueuesState`

Поля агрегатов:

- `q1_tickets_total`
- `q1_tickets_paid`
- `q1_sum_total_usd_cents`
- `q1_sum_paid_usd_cents`
- `q2_tickets_total`
- `q2_tickets_paid`
- `q2_sum_total_usd_cents`
- `q2_sum_paid_usd_cents`
- `q3_tickets_total`
- `q3_tickets_paid`
- `q3_sum_total_usd_cents`
- `q3_sum_paid_usd_cents`

### 4.4. `TicketState`

Поля:

- `version: u8`
- `queue_id: u8`
- `index: u64`
- `is_paid: bool` и `is_skipped: bool` — хранятся одним байтом статуса (см. ниже)
- `recipient_wallet: Pubkey`
- `payout_usd_cents: u64`
- `debt_before_usd_cents: u64`

Байт статуса — offset 10 от начала данных аккаунта (дискриминатора нет: `version` 1 байт + `queue_id` 1 + `index` 8):

| Байт | `is_paid` | `is_skipped` | Смысл |
| --- | --- | --- | --- |
| `0` | `false` | `false` | ожидает выплаты |
| `1` | `true` | `false` | выплачен |
| `2` | `true` | `true` | закрыт пропуском без выплаты (см. §11, «Автопропуск») |

Любое другое значение — ошибка чтения состояния. Размер PDA не меняется: значение `2`
помещается в тот же байт, где раньше хранился `bool`. Клиенты читают статус как
`is_paid = byte != 0`, `is_skipped = byte == 2`.

### 4.5. `ManagerAllowanceState`

Поля:

- `version: u8`
- `manager_wallet: Pubkey`
- `q1_available_usd_cents: u64`
- `q2_available_usd_cents: u64`
- `q3_available_usd_cents: u64`

### 4.6. `VaultState`

Поля:

- `version: u8`

Это техническая метка существования inflow PDA. Лампорты лежат на самом PDA-аккаунте.

## 5. Константы и экономика

Текущие базовые значения:

- `COEF_SCALE_PPM = 1_000_000`
- `START_COEF_PPM = 5_000_000` (5.0x)
- `START_LIMIT_USD_CENTS = 1_000_000` (10_000 USD)
- `START_CALL_REWARD_LAMPORTS = 8_000_000`
- `MAX_CALL_REWARD_LAMPORTS = 10_000_000`
- `MIN_TICKET_PURCHASE_LAMPORTS = 100_000_000` (0.1 SOL) — минимальная сумма покупки тикета
- `ORACLE_MAX_AGE_SECS = 120`
- цена SOL/USD берётся из Pyth.

## 6. Инструкция `init`

### Назначение

Инициализировать все базовые PDA программы.

### Создаваемые PDA

- `config_pda`
- `coef_limit_pda`
- `queues_pda`
- `inflow_vault_pda`

### Кто может вызвать

Технически любой signer, если система ещё не инициализирована.

### Что записывается

- `dao_treasury` получает `DEFAULT_DAO_TREASURY`;
- `inflow_vault` указывается как PDA самой программы;
- коэффициенты и лимиты пишутся стартовыми значениями;
- очереди стартуют с нулями.

## 7. Инструкция `update_coef_limit`

### Назначение

Изменить коэффициент выплат, лимит очереди Q1 и награду за шаг выплат.

### Авторизация

Только текущая upgrade authority из ProgramData этой программы.

В accounts после `config_pda` и `coef_limit_pda` передаются сама исполняемая
программа `shine_payments` и её ProgramData. Программа проверяет связь Program →
ProgramData, owner Upgradeable Loader и `upgrade_authority == signer`. При
`upgrade_authority=None` инструкция недоступна.

### Проверки

- signer совпадает с текущей `upgrade_authority` ProgramData;
- `coef_ppm > 0`
- `limit_usd_cents > 0`
- `call_reward_lamports <= MAX_CALL_REWARD_LAMPORTS`

## 8. Инструкция `grant_manager_limits`

### Назначение

Выдать менеджеру квоты на добавление тикетов вручную.

### Авторизация

Только текущая upgrade authority ProgramData. Первый account — authority signer;
второй account — отдельный writable signer `rent_payer`. Далее передаются
`config_pda`, `manager_allowance_pda`, System Program, исполняемая программа
`shine_payments` и её ProgramData.

### Поведение

- создаёт `manager_allowance_pda`, если её ещё нет;
- rent нового `manager_allowance_pda` оплачивает `rent_payer`, а не обязательно authority;
- увеличивает доступные лимиты Q1/Q2/Q3 для указанного менеджера;
- не добавляет тикеты сама.

## 9. Инструкция `update_dao_treasury`

### Назначение

Изменить только адрес, куда программа направляет DAO-доходы: покупки тикетов,
DAO-долю `step_payout` и доступный остаток inflow vault при пустых очередях.

### Wire-формат и accounts

```text
tag:u8 = 10
new_treasury:[32]
```

Accounts в порядке: signer, writable `config_pda`, executable `shine_payments`,
readonly ProgramData `shine_payments`.

### Авторизация и совместимость

Авторизация совпадает с §7: signer должен быть текущей upgrade authority ProgramData.
Размер и положение поля Config PDA не менялись: существующий mainnet Config PDA
совместим, а инструкция переписывает его 32-байтный адрес казны. Для devnet/testnet
после публичного `init` необходимо до любых покупок тикетов и выплат вызвать эту
инструкцию с native treasury тестового DAO.

## 10. Инструкции покупки тикета

Есть три входных варианта:

- `buy_ticket`
- `buy_ticket_usd`
- `buy_ticket_sol`

Все они в итоге сводятся к одному действию:

- рассчитывается `purchase_usd_cents`;
- создаётся ticket в очереди `Q1`;
- обновляются агрегаты очереди `Q1`.

### 10.1. Общие правила

- ticket создаётся только в `Q1`;
- очередь `Q1` временно блокируется, если достигнут её суммарный лимит;
- `payout_usd_cents = purchase_usd_cents * coef_ppm / COEF_SCALE_PPM`;
- `recipient_wallet` записывается в ticket;
- `recipient_wallet` **не должен совпадать с адресом inflow-вольта** (см. §11.1);
- `recipient_wallet` не должен быть зарезервированным адресом (см. §11.2), иначе
  `InvalidTicketRecipient` (19);
- сумма, переводимая покупателем (`transfer_lamports`), не меньше
  `MIN_TICKET_PURCHASE_LAMPORTS` (0.1 SOL), иначе `TicketPurchaseTooSmall` (37). Правило
  одно для всех трёх вариантов покупки: для `buy_ticket_usd` сравнивается сумма в лампортах,
  пересчитанная по Pyth. Причины: награда за `step_payout` (до 0.01 SOL) остаётся малой
  долей тикета, и плодить мелкие тикеты ради награды невыгодно; а выплата по тикету
  заведомо выше rent-минимума, так что её примет и новый пустой кошелёк.

### 10.2. Важная деталь денежного потока

В текущей реализации при покупке тикета лампорты переводятся:

- не во inflow vault;
- а напрямую в `dao_treasury` из Config PDA.

То есть:

- ticket фиксирует долг на будущую выплату;
- а inflow vault — отдельный источник средств для исполнения payouts.

Эта деталь обязательно должна быть осознана при переписи: либо её сохраняют как сознательную модель, либо отдельно меняют и тогда обновляют этот документ.

## 11. Инструкция `manager_add_ticket`

### Назначение

Дать менеджеру возможность вручную создать ticket в `Q1`, `Q2` или `Q3`.

### Авторизация

Signer должен совпадать с `manager_wallet` в `manager_allowance_pda`.

### Проверки

- `queue_id` только `1`, `2` или `3`;
- `payout_usd_cents > 0`;
- `recipient_wallet` не равен адресу inflow-вольта (см. §11.1);
- `recipient_wallet` не является зарезервированным адресом (см. §11.2);
- доступный allowance по очереди не меньше суммы тикета;
- ticket PDA ещё не существует.

### Эффект

- создаётся ticket;
- allowance уменьшается;
- агрегаты соответствующей очереди увеличиваются.

### 11.1. Запрет получателя, равного inflow-вольту (важно для безопасности)

`recipient_wallet` тикета не должен совпадать с адресом `inflow_vault` PDA.
Причина: в `step_payout` выплата получателю исполняется прямой манипуляцией
балансами (`transfer_from_vault`), где источником служит сам вольт. Если получатель
равен вольту, один и тот же аккаунт попадает в инструкцию дважды (в Solana дубли
делят общий `RefCell`), и второй mutable-займ лампортов завершается ошибкой. Такой
тикет невозможно ни оплатить, ни пропустить — он навсегда блокирует обслуживание
очереди (а если он в `Q1`, то и `Q2`/`Q3`) и замораживает средства вольта.

Поэтому равенство `recipient == inflow_vault` запрещено во всех точках, где
получатель задаётся: `buy_ticket*`, `manager_add_ticket`, `change_ticket_recipient`.
Дополнительно `transfer_from_vault` содержит защиту по умолчанию
`require!(vault.key != recipient.key)`.

Для тикетов менеджера минимальной суммы нет: их размер задаёт allowance, выданный DAO.

### 11.2. Зарезервированные получатели

Нельзя указать получателем (`buy_ticket*`, `manager_add_ticket`, `change_ticket_recipient`;
ошибка `InvalidTicketRecipient`, 19) адреса из `settings::RESERVED_RECIPIENTS` и саму
программу `shine_payments`:

- System Program (`11111111111111111111111111111111`, он же `Pubkey::default()`) и владелец
  sysvar (`Sysvar1111111111111111111111111111111111111`);
- sysvar: Clock, Rent, EpochSchedule, Fees, Instructions, RecentBlockhashes, Rewards,
  SlotHashes, SlotHistory, StakeHistory, EpochRewards, LastRestartSlot;
- загрузчики и встроенные программы: NativeLoader, BPFLoader (1 и 2), BPFLoaderUpgradeable,
  LoaderV4, Config, Stake, StakeConfig, Vote, ComputeBudget, AddressLookupTable,
  Ed25519SigVerify, KeccakSecp256k1, Feature;
- сжигатель `1nc1nerator11111111111111111111111111111111`;
- SPL: Token, Token-2022, Associated Token Account, Memo (v1 и v2);
- программы SHiNE: `shine_users`, `shine_login_guard` и `shine_payments` (через `crate::ID`).

Причина: runtime не даёт зачислять лампорты на исполняемые аккаунты, а зарезервированные
аккаунты в транзакции понижает до read-only. Тикет с таким получателем невозможно оплатить,
и раньше он навсегда останавливал очередь. Список отсекает известные адреса при вводе;
всё, что он не покрывает (любая другая программа, недостижимый по rent адрес), ловит
автопропуск в `step_payout` (§12).

## 12. Инструкция `step_payout`

### Назначение

Сделать один шаг исполнения очереди выплат.

### Выбор очереди

- если в `Q1` есть pending ticket, сначала обслуживается `Q1`;
- если `Q1` пустая, обслуживается `Q2`;
- если `Q1` и `Q2` пустые, обслуживается `Q3`.

### Что считается pending

```text
pending = tickets_total - tickets_paid
```

### Как выбирается ticket

Берётся следующий индекс:

```text
next_index = tickets_paid + 1
```

### Проверки

- `config_pda`, `coef_limit_pda`, `queues_pda`, `inflow_vault_pda` валидны;
- `dao_treasury` совпадает с `config.dao_treasury`;
- `next_ticket_pda` совпадает с PDA следующего тикета;
- тикет ещё не оплачен;
- `ticket_recipient_wallet` совпадает с `ticket.recipient_wallet`;
- в inflow vault достаточно средств на весь шаг (при автопропуске — только на награду).

### Автопропуск невыплачиваемого тикета

Перед переводами программа проверяет, сможет ли получатель принять `ticket_lamports`.
Принять не сможет, если:

- аккаунт исполняемый (программа) или зарезервированный (§11.2);
- после зачисления его баланс остался бы ниже rent-минимума для его размера данных
  (`Rent::minimum_balance(data_len)`): runtime запрещает «создать» пустой адрес суммой ниже
  минимума и увеличивать баланс rent-paying аккаунта, не выводя его из ренты.

Тогда тикет закрывается пропуском, а не останавливает очередь:

- вызвавший получает обычную `call_reward_lamports` (нужно, чтобы в вольте хватало только
  на неё, иначе `NotEnoughInflowForStep`);
- получателю и DAO ничего не переводится: `ticket_lamports` и DAO-часть остаются в вольте
  и пойдут на следующие тикеты;
- в тикете пишется байт статуса `2` (`is_paid = true`, `is_skipped = true`);
- агрегаты очереди меняются как при выплате: `tickets_paid += 1`,
  `sum_paid_usd_cents += payout_usd_cents`. То есть `sum_paid` считает закрытые тикеты,
  включая пропущенные, а не фактически выплаченные деньги;
- в лог пишется `SHINE_PAYMENTS_TICKET_SKIPPED|<queue_id>|<index>|<recipient_wallet>`.

При покупке от 0.1 SOL и стартовом коэффициенте 5x выплата по купленному тикету (около 0.5 SOL)
на порядки выше rent-минимума обычного кошелька (~0.00089 SOL). Пропуск по rent реален для
малого тикета менеджера на пустой адрес или если DAO выставит очень малый коэффициент
(`update_coef_limit` проверяет только `coef_ppm > 0`).

### Сколько переводится

Для target queue:

- получателю тикета переводится `ticket_lamports`;
- DAO переводится `dao_lamports`;
- вызвавшему шаг переводится `call_reward_lamports`.

`dao_multiplier`:

- для `Q1` = `1`
- для `Q2` = `2`
- для `Q3` = `3`

То есть DAO получает:

- `1x payout_usd` для Q1;
- `2x payout_usd` для Q2;
- `3x payout_usd` для Q3.

### Источник денег

Все три перевода идут из inflow vault PDA.

### Если pending нет

Если все три очереди пусты:

- весь доступный остаток inflow vault переводится в `dao_treasury`.

## 13. Инструкция `change_ticket_recipient`

### Назначение

Позволить текущему получателю тикета поменять адрес получения, пока ticket ещё не исполнен.

### Авторизация

Только текущий `ticket.recipient_wallet`.

### Ограничения

`new_recipient_wallet` не должен совпадать с адресом inflow-вольта (см. §11.1) и не должен
быть зарезервированным адресом (см. §11.2).

Нельзя менять получателя у следующего тикета на выплату в активной очереди.

Логика:

- если в `Q1` есть pending — следующий ticket определяется в `Q1`;
- иначе если в `Q2` есть pending — следующий ticket берётся в `Q2`;
- иначе следующий ticket берётся в `Q3`;
- если текущий ticket и есть этот ближайший ticket, смена recipient запрещена.

## 14. Pyth oracle и конвертация

Программа использует Pyth SOL/USD.

Проверки oracle:

- передан именно тот oracle account, что указан в settings;
- owner oracle-аккаунта совпадает с Pyth Solana Receiver program;
- feed id совпадает с ожидаемым `PYTH_SOL_USD_FEED_ID`;
- verification level должен быть `Full`;
- цена не старше `ORACLE_MAX_AGE_SECS`;
- доверительный интервал (`conf`) не должен быть шире `ORACLE_MAX_CONFIDENCE_PPM`;
- цена положительная и корректно переводима в ratio.

Реализация чтения:

- для декодирования price update используется официальный open-source `pyth-solana-receiver-sdk`;
- ручной парсинг по фиксированным offset-ам не используется.

Внутренние преобразования:

- `lamports -> usd_cents` делаются с округлением вниз;
- `usd_cents -> lamports` делаются с округлением вверх.

Это важно, чтобы не недоплачивать обязательства при payout.

## 15. Ошибки и классы отказа

Программа должна различать как минимум:

- неверный inflow vault;
- неверный DAO wallet;
- неавторизованный DAO;
- неавторизованный manager;
- неверный manager allowance PDA;
- неверный queue id;
- тикет уже выплачен;
- неверный recipient, в том числе зарезервированный адрес (`InvalidTicketRecipient`, 19);
- сумма покупки меньше `MIN_TICKET_PURCHASE_LAMPORTS` (`TicketPurchaseTooSmall`, 37);
- нельзя сменить recipient ближайшего тикета;
- недостаточно средств inflow vault для step payout;
- queue temporarily paused из-за лимита;
- oracle account/feed/price invalid;
- slippage exceeded.

## 16. Что должно сохраниться при переписи без Anchor

Обязательно сохранить:

- те же PDA seed-правила;
- те же состояния и поля;
- ту же модель очередей Q1/Q2/Q3;
- ту же приоритетность `Q1 -> Q2 -> Q3` в `step_payout`;
- ту же логику allowance менеджера;
- те же oracle-ограничения и округления;
- ту же текущую модель денежных потоков, если она не меняется отдельным решением.

Если при переписи вы решите поменять экономическую модель, сначала нужно обновить этот документ.
