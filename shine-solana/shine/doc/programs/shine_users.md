# Программа `shine_users`

Публичная версия программы — `1.0.0`. Поддерживается ровно один формат
пользовательской PDA: `SHiNE/1.0`; адрес выводится только из полного
`login@namespace`.

## Что хранит программа

- `root_key` — authority создания и изменения PDA;
- `client_key`;
- append-only список blockchain fork keys с временем создания и системным лимитом (0 = unlimited);
- один optional server address;
- ноль или один access server;
- `record_number`, `prev_record_hash` и переносимую Ed25519-подпись состояния.

## Инструкции

### `1 init_users_economy_config`
Economy v2: `version:u8=2`, `update_fee_lamports:u64 LE`. Старый economy v1 читается с прежней фиксированной комиссией до миграции.

### `2 update_users_economy_config`

Аргумент после opcode — только `update_fee_lamports:u64 LE`. Право доступа: текущая upgrade authority из ProgramData данного `shine_users`, а не статическая DAO-константа. Accounts: `signer writable?` (signer), `users_economy_config_pda writable`, `program read-only executable`, `programdata read-only`. `init` (opcode 1) остаётся доступным любому подписанту один раз.


### `3 create_user_pda`

[Бинарная запись User PDA 1.0](../formats/shine-user-pda-format-v.1.0.md).

```text
tag:u8 = 3
login:string_u8                 // исходный регистр localpart, lowercase namespace, <= 30 байт
root_key:[32]
created_at_ms:u64 LE           // новая Solana дата в пределах +-5 мин
client_key:[32]
blockchain_key:[32]
address_count:u8              // 0 или 1
[address]                    // type:u8, version:u8, address:string_u8
access_server_count:u8        // 0 или 1
[access_server:string_u8]
record_signature:[64]         // подпись root key, сохраняется в PDA
registrar_signature_present:u8 // 0 для type 1, 1 для type 2
[registrar_signature:[64]]     // только type 2, внутренняя подпись сертификата
```

Accounts в неизменном порядке:

1. `payer` — signer, writable;
2. `user_pda` — writable (SHA-256 нормализованного полного логина);
3. `system_program` — read-only;
4. `shine_payments` inflow vault — writable;
5. `sysvar::instructions` — read-only;
6. `users_economy_config_pda` — **read-only**;
7. `namespace_pda` — read-only, owner `shine_users`.

Проверки: namespace реально существует в программе, `localPart >= min_localpart_len`, общая длина <= 30, localpart допускает ASCII `[A-Za-z0-9_]+`, namespace остаётся ASCII lowercase `[a-z0-9_]+`, PDA соответствует `SHA256("user_login="+ASCII-lowercase(fullLogin))`, схема v1.0, root Ed25519 signature. Цена создания PDA без комиссии сети = `namespace.registration_fee`.
На создание PDA направляется `top_up = max(0, Rent::minimum_balance(USER_PDA_SPACE) - user_pda.lamports())`, сумма `namespace.registration_fee - top_up` переводится в существующий `shine_payments` vault. Схема учитывает заранее пополненный system-owned адрес PDA: подписант платит **ровно цену namespace** за регистрацию вне зависимости от ранее зачисленных lamports; их наличие уменьшает top-up и увеличивает остаток, направляемый в vault.
Если `namespace.registration_fee < Rent::minimum_balance(USER_PDA_SPACE)`, транзакция отклоняется независимо от заранее внесённых lamports ошибкой `RegistrationFeeBelowRent` (код 45). Сетевая комиссия Solana оплачивается подписантом **сверх** цены namespace; её определяет сеть, она не переводится в vault. Цену можно изменить только отдельной инструкцией `8 update_namespace_price` по подписи текущей upgrade authority. Код валюты проверяется: пока разрешён лишь `1=SOL`; пересчёт в USD/USDT не реализован. На create лимит нового fork = 0 (unlimited).

**Ed25519 инструкции перед opcode 3 (строго непосредственно):**

- Тип 1: `[root_verify(canonical_hash), create_user]`; смещение `-1`.
- Тип 2: `[registrar_verify(inner_message), root_verify(canonical_hash), create_user]`; смещения `-2`, `-1`.

Всем проверкам нужны именно требуемые `pubkey`, `message`, а root также сопоставляется с `record_signature`. Проверка сертификата использует `registrar_pubkey` **из указанного namespace-PDA**, а не ключ клиента. Порядок байтов inner message см. `docs/Протоколы/SHINE_FREE_REGISTRATION_CERTIFICATE_V1.md`. Solana подтверждает право создать PDA, но не утверждает успешную публикацию сертификата в Arweave.

**Upgrade free→paid** — тот же opcode 3 на том же полном логине и публичных ключах. Старые приватные ключи клиента не раскрываются; сохранение исходных публикаций обеспечивают синхронизатор/сервер (не Solana). Дата создания on-chain PDA может быть новой. Повторное создание PDA отвергается.

### `4 update_user_pda`

Программа находит User PDA 1.0 по тому же полному логину, что и при создании. Изменение авторизует root.

```text
tag:u8 = 4
login:string_u8
new_root_key:[32]
updated_at_ms:u64
new_client_key:[32]
auth_mode:u8                  // только 1 root
new_blockchain_present:u8
[new_blockchain_key:[32]]
address_count:u8              // 0 или 1
[address]
access_server_count:u8        // 0 или 1
[access_server]
record_signature:[64]
```

Программа сама вычисляет `record_number=old+1` и `prev_record_hash`.
`updated_at_ms` должен быть не меньше `updated_at_ms` прежней записи и находиться в пределах ±5 минут от Solana Clock.

Обычный update: одна Ed25519 инструкция root непосредственно перед update. При полной ротации старый root (-2) и новый root (-1) подписывают один canonical hash; в PDA записывается подпись нового root. Смена root/client требует одновременной смены обоих и добавления нового blockchain fork. Обычный fork — cooldown 72 часа, полная ротация может его обходить.

`prev_record_hash` равен SHA-256 канонических байтов предыдущей записи. Из расчёта исключаются подпись и четыре байта `paid_limit_bytes` каждой ветки. Значения длин сохраняются.

Коды 5 и 6 не поддерживаются. Программа проверяет логин самостоятельно, без вызова `shine_login_guard`.

### `7 create_namespace`

Скрипт `scripts/registration/create-namespace.mjs` допускает mainnet только с отдельным флагом `--mainnet` и RPC `solana-rpc.publicnode.com` или `api.mainnet-beta.solana.com`; отправка дополнительно требует `--send`. Перед повторной отправкой после сетевой ошибки проверять статус подписи и namespace PDA: транзакция может подтвердиться, даже если клиент сообщил об истёкшем blockhash.

```text
tag:u8=7
namespace_type:u8          // 1 paid-direct / 2 free-cert
min_localpart_len:u8
namespace:string_u8
registration_fee:u64 LE
[if type=2: registrar_pubkey:[32]; server_login:string_u8]
```

Accounts: `payer signer writable`, `namespace_pda writable`, `system_program read-only`, `economy_pda read-only`, `shine_users program executable read-only`, `shine_users ProgramData read-only`; **только type=2** — `registered_access_server_user_pda` (read-only) настоящего зарегистрированного сервера с ServerProfile.

Проверки: точный PDA по 32-байтному SHA-256 seed `namespace=NAME`, owner, пустой system PDA, на создание пишется версия 1.1 с `currency_code=1`, длина имени, тип, поля регистратора; economy валиден и read-only; `ProgramData` строго относится к этому исполняемому program ID и `upgrade_authority=Some(signer)`. У immutable программы создание запрещено; цену можно обновлять только opcode 8, удалить/переименовать namespace нельзя. Отдельная документация: `doc/formats/shine-namespace-pda-format-v1.md`.

## BlockchainRegistry 1.0

```text
fork_count:u16
forks[]:
    blockchain_key:[32]
    created_at_ms:u64
    paid_limit_bytes:u32
```

Последний fork активный. Новые fork имеют лимит 0; исторические сохраняют свои лимиты. Покупка квоты удалена, изменение системного лимита пока не реализовано.

## Server/access limits в 1.0

Бинарный формат использует count/arrays для forward compatibility, но текущая программа намеренно ограничивает:

- `ServerProfileBlock`: один адрес;
- `AccessServersBlock`: 0 или 1 сервер доступа.

Позже лимиты можно увеличить без изменения структуры блоков.


### Регистронезависимая идентичность (28.10.2026)
Локальная часть полного `login@namespace` допускает латинские буквы `A–Z` и `a–z`, цифры и `_`; `namespace` допускает только нижний ASCII-регистр. Выбранный при регистрации регистр логина неизменяем. Адрес user PDA вычисляется по `SHA256(UTF8("user_login=" + ASCII-lowercase(fullLogin)))` и bump для `find_program_address`. Сама запись PDA 1.0 содержит **оригинальное** написание `login`; подписи записи и регистраторского сертификата проверяются по исходному регистру без нормализации. Это изменение правила seed, не бинарного формата PDA.

### `8 update_namespace_price` — настройка цены пространства имён

Формат: `tag=8; namespace:string_u8; currency_code:u8; registration_fee:u64LE`. Код `1` = SOL, код `2` зарезервирован для USDT и **отвергается** (`UnsupportedNamespaceCurrency=46`). Цена `registration_fee` в lamports включает rent user PDA, без комиссии транзакции.

Accounts: signer/current upgrade authority writable, namespace PDA writable, system program read-only, economy PDA read-only, `shine_users` executable read-only, ProgramData read-only. Проверяется реальная текущая upgrade authority, а не ключ по умолчанию. У старого namespace 1.0 цена обновляется с миграцией бинарной записи до v1.1 и возможной доплатой rent за 1 байт. Изменение полей registrar/server/type не допускается.

Синхронизатор получает новую цену по истории economy PDA с разбором opcode 8 и чтением обновлённого namespace PDA. Новые регистрации в обоих сценариях всегда проверяют стоимость по on-chain namespace непосредственно перед отправкой транзакции.
# Поддержка и комиссия обновления

`update_user_pda` взимает `update_fee_lamports` из economy v2 в `shine_payments_inflow_vault`, плюс возможная доплата rent. Для старого economy v1 действует 20 000 lamports до миграции. Ошибка откатывает запись и перевод.

### Stars v1 (Devnet, без истории legacy)

Все инструкции поддержки передают `amount_lamports:u64 LE` и
`amount_star_cents:u64 LE` (1 ⭐ = 100 cents, минимум и шаг 10 cents = 0,1 ⭐).
Курс Stars = 1 USDT; на входе SOL/USD и USDT/USD как readonly
`PriceUpdateV2` Pyth (после `system_program`). Программа проверяет owner
Pyth Receiver, точный feed id, полную верификацию, возраст ≤ 3600 сек (1 час для Devnet),
относительную погрешность цены ≤ 1% и совпадение стоимости в Stars
с погрешностью ≤ 0,5%. Нарушение любого ограничения откатывает перевод.

**Важно перед Mainnet:** часовой лимит установлен только для нестабильного Devnet.
Перед публикацией Stars в Mainnet нужно отдельно выбрать и задеплоить более строгий
лимит свежести Pyth; значение `3600` нельзя переносить в Mainnet автоматически.

Инструкция `9` (`support_user`) сериализуется как:
`tag=9; sender_login:string_u8; recipient_login:string_u8; amount_lamports:u64LE;
amount_star_cents:u64LE; target:u8; [channel_number:u64LE;channel_hash:bytes32];
[message_number:u64LE;message_hash:bytes32]`.
Счётчик `support_sent` увеличивается на полную сумму Stars; `support_received`
получателя — на полную `amount_star_cents`, хотя фактически ему переводится 90% SOL. Комиссия не увеличивает `dao_direct`.
Фактические SOL распределяются 90/10 с округлением доли vault вверх до
одного lamport. Получатель должен быть отдельным Paid PDA с актуальным ключом.

Инструкция `10` (`support_dao`):
`tag=10; sender_login:string_u8; amount_lamports:u64LE; amount_star_cents:u64LE`.
Все SOL идут в `shine_payments_inflow_vault`, счётчик `dao_direct` увеличивается
на Stars. Оба вида донатов используют readonly economy PDA для индексации.

В конце каждой успешной инструкции выводится транзакционный лог
`SHINE_STARS_V1|USER|sender|recipient|lamports|star_cents|author_cents|dao_cents`
либо `SHINE_STARS_V1|DAO|sender|-|lamports|star_cents|0|star_cents`.
Это доказательство успешной операции для индексатора вместе с meta.err=null.
Stars не имеют токена/баланса: это только неизменяемые суммы поддержки.

В чистом тестовом запуске исторические счётчики lamports v1 принимаются за нуль
и при следующем обновлении PDA заменяются форматом Stars v2; история тех
переводов не импортируется.
