# Деплой и инициализация Solana-регистрации

## Коротко

Для рабочей регистрации пользователя нужны три программы:

1. `shine_users` — хранение и обновление `user_pda`, economy-конфиг, логика регистрации.
2. `shine_login_guard` — отдельная программа классификации логинов.
3. `shine_payments` — приём платежей за регистрацию и докупку лимита через `inflow_vault PDA`.

Адрес `shine_users` должен совпадать в UI и серверной конфигурации выбранной сети.

## Актуальные адреса (mainnet)

- `shine_users`:  
  `SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6`
- `shine_login_guard`:  
  `SHiGxGsXGioQYCYhchQ5R7KWoxN5UjFAFsucPf6sfnh`
- `shine_payments`:  
  `SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v`

Текущая mainnet upgrade authority всех трёх программ проверяется по ProgramData; на момент
последней проверки это `SHiJ58FvbJQJnPEUa5mZNVpWd1ym9CkjjPgeHYzUJmh`. Она управляет
обновлением кода. Для `shine_payments` она также управляет коэффициентом, manager limits и
адресом казны через защищённые инструкции. Native treasury mainnet DAO:

- `AcJRevXj3Yux2ecxXromMwwxEpPBz6AN53hH6KdqWJ9A`.

## Подтверждение текущего mainnet deploy

- Сеть: `https://api.mainnet-beta.solana.com`
- `shine_login_guard`:
  - `Program ID`: `SHiGxGsXGioQYCYhchQ5R7KWoxN5UjFAFsucPf6sfnh`
  - TX deploy: `5gCxrw5gj7ig5C3HFf4AUrHq2pMW1LxgfLUj4jtmQvTqXnR7xp1iySf7m63S3MaimpeUyYhQR1zpPFJyPi6NTAv7`
- `shine_users`:
  - `Program ID`: `SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6`
  - TX deploy: `5Cwp53EegPv6aV69Ztxj7nXomHt9H9ZaXSgWvDfLPeR5EAaU38ADsQjn9h8xShU34AgttYGwWaVWiicF2vLwJXU9`
- `shine_payments`:
  - `Program ID`: `SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v`
  - TX deploy: `2vzsM85bTwSxdYvzWKZMpAg7Gqxs8R7CC5T5LTm7cRFizhr11QZvgDKqP77b8n2mcmA6DF4RqwrUrPzQ8bsQhvCn`

## Как адреса связаны между собой

- `shine_users` проверяет полный логин самостоятельно.
- `shine_users` внутри кода знает `shine_payments` и переводит оплату в `inflow_vault PDA` этой программы.
- `shine_users` и `shine_payments` используют фактическую upgrade authority своих ProgramData для защищённых настроек.
- Для `shine_payments` казна хранится в Config PDA и меняется `update_dao_treasury`; после передачи upgrade authority governance PDA её и остальные защищённые действия исполняет DAO proposal.

## Куда вписаны адреса в проекте

### UI

- `shine-UI/js/solana-programs.js`
- `shine-UI/js/pages/wallet-view.js`
- `shine-UI/js/services/solana-register-service.js`
- `shine-UI/server-ui/*.html`

### Сервер

- `SHiNE-server/shine-server-config/src/main/java/utils/config/SolanaProgramsConfig.java`

### Solana / Anchor

- `shine-solana/shine/Anchor.toml`
- `shine-solana/shine/programs/shine_users/src/lib.rs`
- `shine-solana/shine/programs/shine_users/src/settings.rs`
- `shine-solana/shine/programs/shine_login_guard/src/lib.rs`
- `shine-solana/shine/programs/shine_payments/src/lib.rs`
- `shine-solana/shine/programs/shine_payments/src/settings.rs`

### Дополнительные потребители

- `shine-solana/shine/programs/shine_payments/web/*.html`

## Как запустить инициализацию economy PDA

1. Открыть UI.
2. Перейти: `Профиль -> Настройки -> Настройки разработчика -> Solana: init регистрации`.
3. Подключить mainnet-кошелёк.
4. Нажать `Запустить init_users_economy_config`.
5. Дождаться статуса `Успешно`.

Страница вычисляет PDA `users_economy_config` по seed:

- seed: `shine_users_economy_config`
- program: `SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6`

## Кто оплачивает create/update user_pda

- И обычная регистрация `create_user_pda`, и последующее `update_user_pda` оплачиваются с активного `blockchainKey`.
- При создании PDA клиент по умолчанию использует `blockchain key`. Вызов с явным `feePayerPrivatePkcs8B64` допускает другого плательщика.
- `rootKey` подписывает создание и каждое обновление PDA. При полной ротации нужны подписи старого и нового root.
- Для server UI это особенно важно: перед `create` и `update` нужно пополнять именно Solana-адрес текущего `blockchainKey`.

## Важно

- `init_users_economy_config` выполняется один раз на программу. Если PDA уже создан, повторный вызов вернёт ошибку `already initialized`.
- При новом devnet deploy планируется использовать те же program keypair, чтобы `program id` на devnet совпадали с mainnet.
