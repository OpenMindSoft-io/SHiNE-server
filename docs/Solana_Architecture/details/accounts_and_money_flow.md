# Счета, ключи и движение денег

## Кратко

В архитектуре есть три типа объектов:

1. Ключи программ и DAO.
2. PDA-счета состояния.
3. Денежные счета, через которые проходят SOL/lamports.

## Ключи

Минимальный набор для понимания:

1. `key_1` — deploy/upgrade authority `shine_login_guard`.
2. `key_2` — deploy/upgrade authority `shine_users`.
3. `key_3` — deploy/upgrade authority `shine_payments`.
4. `upgrade_authority` ProgramData `shine_payments` — адрес, который имеет право менять защищенные настройки и `dao_treasury`.
5. `DAO_TREASURY_WALLET` / `dao_treasury` — казна DAO, получатель доходов программы.
6. `manager_wallet` — кошелек менеджера, которому DAO выдает лимиты на создание тикетов.
7. `user root_key` — корневой ключ пользователя для подписи пользовательской записи.
8. `user client_key` — ключ устройства пользователя.
9. Серверный профиль пользователя публикует endpoint в `user_pda`; отдельной постоянной роли `server_key` в формате PDA 1.0 нет.

Program ID сверяйте с `Anchor.toml` и `declare_id!` в исходниках программ; значения ниже приведены для ориентира. Для конфигурации деплоя используйте [инструкцию инициализации](../Инициализация_Solana_регистрации/README.md):

| Роль | Адрес |
| --- | --- |
| `SHINE_LOGIN_GUARD_PROGRAM_ID` | `SHiGxGsXGioQYCYhchQ5R7KWoxN5UjFAFsucPf6sfnh` |
| `SHINE_USERS_PROGRAM_ID` | `SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6` |
| `SHINE_PAYMENTS_PROGRAM_ID` | `SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v` |
| `upgrade_authority` (проверять по ProgramData) | текущий адрес ProgramData `shine_payments`; после передачи — governance PDA DAO |
| `DAO_TREASURY_WALLET` (mainnet target) | `AcJRevXj3Yux2ecxXromMwwxEpPBz6AN53hH6KdqWJ9A` |

## Постоянные PDA

`shine_users`:

- `user_pda` — создаётся для каждого логина, seed вычисляется как SHA-256 строки `user_login=` + нормализованный логин.
- `namespace_pda` — запись namespace, seed вычисляется как SHA-256 строки `namespace=` + имя namespace.
- `users_economy_config_pda` — один PDA с экономикой регистрации, seed `shine_users_economy_config`.

`shine_payments`:

- `config_pda` — один PDA конфига, seed `shine_payments_config`.
- `coef_limit_pda` — один PDA коэффициента/лимита/награды, seed `shine_payments_coef_limit`.
- `queues_pda` — один PDA агрегатов очередей, seed `shine_payments_queues`.
- `inflow_vault_pda` — один PDA-вольт входящих средств, seed `shine_payments_inflow_vault`.
- `ticket_pda` — много PDA, по одному на тикет, seed `shine_payments_q1_ticket` или `shine_payments_q2_ticket` + индекс.
- `manager_allowance_pda` — много PDA, по одному на менеджера, seed `shine_p_manager_allow` + адрес менеджера.

## Денежные потоки

### Регистрация

```text
user signer -> shine_users::create_user_pda -> shine_payments::inflow_vault_pda
```

Состав платежа:

- цена namespace, включающая rent PDA; остаток поступает в vault. Сетевая комиссия отдельно.

### Изменение PDA

```text
user signer -> shine_users::update_user_pda -> shine_payments::inflow_vault_pda
```

Состав платежа:

- `update_fee_lamports` из economy v2; возможна доплата rent, комиссия сети отдельно. Покупки дополнительного лимита нет.

### Покупка тикета

```text
buyer signer -> shine_payments::buy_ticket* -> dao_treasury
```

При этом создается `ticket_pda`, но деньги в `inflow_vault_pda` на этом шаге не идут.

### Выплата

```text
shine_payments::inflow_vault_pda -> ticket_recipient_wallet
shine_payments::inflow_vault_pda -> dao_treasury
shine_payments::inflow_vault_pda -> step_payout caller
```

Если очереди пустые:

```text
shine_payments::inflow_vault_pda -> dao_treasury
```

## Что нужно создать на старте

Минимально:

1. Три program id для `shine_login_guard`, `shine_users`, `shine_payments`.
2. Три upgrade-authority ключа или один временный deploy-ключ с четким планом передачи прав.
3. DAO authority/treasury.
4. `users_economy_config_pda`.
5. `shine_payments` PDA: `config_pda`, `coef_limit_pda`, `queues_pda`, `inflow_vault_pda`.

Динамически будут создаваться:

- `user_pda` на каждого пользователя;
- `ticket_pda` на каждый тикет;
- `manager_allowance_pda` на каждого менеджера.
