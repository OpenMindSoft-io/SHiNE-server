# Модуль синхронизации `shine_users` из Solana

## Назначение

Этот модуль нужен для локальной серверной синхронизации всех пользовательских PDA программы `shine_users`.

Цель модуля:

- при старте получить актуальное состояние всех пользовательских PDA;
- дальше держать локальную копию в актуальном состоянии;
- хранить историю просмотренных транзакций синхронизации;
- хранить историю всех версий пользовательских PDA;
- уметь после рестарта продолжать синхронизацию без потери изменений;
- в будущем без большого переписывания встраиваться в основной SHiNE-сервер и блокировать дальнейший startup до входа в состояние `READY`.

На текущем этапе модуль должен запускаться как отдельный Java-процесс со своим `main`, но внутренняя структура должна быть такой, чтобы потом его можно было перенести в сервер как обычный lifecycle-сервис.

На дату `2026-07-24` в основном сервере SHiNE уже есть серверная интеграция startup-уровня:

- сервер сначала инициализирует полную PostgreSQL runtime-схему, затем запускает sync-модуль до продолжения собственного startup;
- server startup ждёт входа модуля в состояние `READY`;
- актуальный источник истины по пользователям для нового PostgreSQL runtime-слоя: `solana_user_pda_current`.
- для быстрого локального lookup единственного сервера доступа поддерживается
  вторичная проекция `user_access_servers_current`, которая автоматически
  пересобирается только из первого элемента `access_servers[0]` в
  `solana_user_pda_current`.

---

## Базовая идея

Модуль использует два источника данных:

1. realtime-поток через Solana WebSocket `programSubscribe` для программы `shine_users`;
2. историю транзакций через `getSignaturesForAddress(economy_config_pda)`.

Ключевая договорённость:

- каждая транзакция, которая создаёт или обновляет пользовательский `user_pda`, обязательно читает `users_economy_config_pda`;
- значит, история по `users_economy_config_pda` является полным журналом всех релевантных `create/update user_pda` транзакций;
- дополнительные транзакции, которые тоже читают или меняют `users_economy_config_pda`, допустимы и не мешают: модуль должен уметь распознавать, что такая транзакция не относится к изменению пользовательского PDA.

`users_economy_config_pda` вычисляется из:

- `program_id = SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6`
- seed = `shine_users_economy_config`

Источник в коде контракта:

- `settings::USERS_ECONOMY_CONFIG_SEED = b"shine_users_economy_config"`
- `create_user_pda` и `update_user_pda` принимают `users_economy_config_pda` как обязательный аккаунт.

---

## Что считается состоянием готовности

Модуль должен иметь внутреннее состояние готовности `READY`.

В `READY` он входит только после того, как:

1. установлено websocket-подключение;
2. выполнена начальная актуализация истории;
3. локальная таблица актуальных PDA приведена в консистентное состояние;
4. таблица состояния синхронизации обновлена.

Пока модуль не вошёл в `READY`, будущий сервер при встраивании не должен продолжать собственный startup.

Для этого модуль должен поддерживать:

- `start()`
- `awaitReady()`
- `isReady()`
- `close()`

Для отдельного процесса `main` допустимо также печатать явный лог о входе в `READY`, но главным механизмом для будущего сервера должен быть Java API, а не парсинг логов.

---

## Почему нельзя опираться только на WebSocket

WebSocket `programSubscribe` хорош для realtime, но недостаточен как единственный источник истины:

- если websocket временно оборвался, часть событий может быть пропущена;
- если соединение формально живо, но какое-то событие было потеряно, это не всегда можно заметить сразу;
- если в интервале не было транзакций, websocket по определению ничего не пришлёт.

Поэтому нужен второй защитный контур:

- периодический аудит истории по `users_economy_config_pda`;
- запуск такого аудита раз в 5 минут.

---

## Общий lifecycle модуля

### 1. Старт процесса

При старте процесса модуль:

1. читает конфиг;
2. инициализирует локальную PostgreSQL БД;
3. создаёт RPC-клиент;
4. создаёт WebSocket-клиент;
5. создаёт coordinator/service слой;
6. запускает realtime-подписку;
7. после подтверждённой подписки выполняет начальную актуализацию истории;
8. после успешной актуализации выставляет `READY`.

### 2. Работа в фоне

После входа в `READY` модуль одновременно:

- принимает realtime-обновления по websocket;
- раз в 5 минут запускает проверку истории через RPC;
- пишет журнал транзакций;
- пишет историю версий пользовательских PDA;
- обновляет актуальный снимок пользовательских PDA.

### 3. Реконнект

Если websocket оборвался:

1. запускается reconnect;
2. после успешного переподключения выполняется повторная актуализация истории;
3. модуль снова возвращается в нормальный режим.

### 4. Остановка

При остановке:

- закрывается websocket;
- останавливаются фоновые scheduler/worker потоки;
- закрывается RPC-клиент;
- закрывается БД.

---

## Источник истории: только по сигнатурам

Основной checkpoint модуля должен строиться по сигнатурам транзакций, а не по времени.

Хранить нужно:

- последнюю просмотренную сигнатуру;
- последний просмотренный слот;
- последнюю релевантную сигнатуру;
- время последней успешной актуализации.

Время хранится только как вспомогательная диагностика. Продолжение истории должно идти по сигнатурам и слотам.

---

## Поведение начальной актуализации

### Сценарий A: локальная БД пустая

Если локальная БД ещё не содержит синхронизированных данных:

1. выполняется первичная загрузка пользовательских PDA;
2. после этого фиксируется начальная точка истории;
3. модуль переходит в `READY`.

Предпочтительный вариант:

- использовать историю транзакций по `users_economy_config_pda` как основной механизм синхронизации;
- full snapshot всех program accounts остаётся аварийным fallback, а не штатным путём.

### Сценарий B: локальная БД уже есть

Если БД не пуста:

1. берётся последняя обработанная сигнатура;
2. через `getSignaturesForAddress(users_economy_config_pda)` вытягивается история после неё;
3. новые транзакции разбираются и применяются;
4. после этого модуль входит в `READY`.

### Сценарий C: новых транзакций не было

Если после последней сигнатуры новых транзакций нет:

- это не ошибка;
- модуль всё равно обновляет `last_poll_at` и `last_successful_poll_at`;
- фиксирует, что актуализация успешно проверена;
- может переходить в `READY`.

---

## Периодическая актуализация раз в 5 минут

Каждые 5 минут модуль должен:

1. вызвать `getSignaturesForAddress(users_economy_config_pda)`;
2. получить новые сигнатуры после последней сохранённой точки;
3. сохранить все найденные транзакции в журнал истории;
4. выделить релевантные транзакции `create/update user_pda`;
5. для релевантных транзакций извлечь адрес PDA и логин;
6. подтянуть актуальное состояние затронутых PDA;
7. обновить:
   - `solana_user_pda_current`
   - `user_access_servers_current`
   - `solana_user_pda_history`
   - `solana_sync_state`

Если новых транзакций нет:

- модуль ничего не меняет в зеркале PDA;
- но помечает, что polling выполнен успешно и состояние истории актуализировано.

---

## Что делать с нерелевантными транзакциями

История должна храниться полностью, включая нерелевантные транзакции.

Примеры нерелевантных транзакций:

- `update_users_economy_config`
- служебные транзакции, где `economy_config_pda` присутствовал, но пользовательский `user_pda` не менялся

Такие транзакции:

- сохраняются в `solana_sync_tx_history`;
- помечаются `is_relevant = 0`;
- не приводят к обновлению пользовательских PDA.

Это важно для аудита и отладки.

---

## Как распознавать тип транзакции

Для каждой транзакции из истории нужно определить её тип.

Минимальный набор типов:

- `create_user_pda`
- `update_user_pda`
- `update_users_economy_config`
- `init_users_economy_config`
- `other`

Также для каждой транзакции нужно определять:

- `is_relevant = 1`, если транзакция создаёт или обновляет пользовательский `user_pda`;
- `is_relevant = 0`, если это транзакция истории, но она не меняет пользовательские PDA.

Для релевантных транзакций нужно дополнительно извлекать:

- `affected_pda_address`
- `affected_login`

Если транзакция затрагивает несколько пользовательских PDA, архитектура должна не запрещать хранить несколько связей, но на первом этапе можно исходить из одной пользовательской записи на одну транзакцию, если это соответствует текущему контракту.

---

## Локальные таблицы

Модуль должен использовать три основные таблицы.

### 1. `solana_sync_state`

Одна строка состояния синхронизации.

Назначение:

- хранить текущий checkpoint истории;
- хранить время последней успешной актуализации;
- хранить технический статус синка.

Пример полей:

- `id INTEGER PRIMARY KEY CHECK (id = 1)`
- `status TEXT NOT NULL`
- `ready INTEGER NOT NULL DEFAULT 0`
- `last_poll_at_ms INTEGER`
- `last_successful_poll_at_ms INTEGER`
- `last_seen_signature TEXT`
- `last_seen_slot INTEGER`
- `last_relevant_signature TEXT`
- `last_relevant_slot INTEGER`
- `last_error TEXT`
- `updated_at_ms INTEGER NOT NULL`

### 2. `solana_sync_tx_history`

Append-only журнал всех просмотренных транзакций по `users_economy_config_pda`.

Назначение:

- хранить полную историю опроса;
- фиксировать, какие tx были релевантны;
- хранить связь tx -> пользовательский PDA / login;
- упрощать аудит и диагностику.

Пример полей:

- `signature TEXT PRIMARY KEY`
- `slot INTEGER NOT NULL`
- `block_time INTEGER`
- `tx_kind TEXT NOT NULL`
- `is_relevant INTEGER NOT NULL`
- `affected_pda_address TEXT`
- `affected_login TEXT`
- `processed_at_ms INTEGER NOT NULL`
- `raw_summary_json TEXT NOT NULL`

Индексы:

- по `slot`
- по `is_relevant`
- по `affected_login`
- по `affected_pda_address`

### 3. `solana_user_pda_current`

Текущее актуальное состояние каждого пользовательского PDA.

Назначение:

- быстрый lookup текущих данных пользователя;
- будущая интеграция с сервером;
- опорная таблица для поиска текущих ключей и полей PDA.

Пример полей:

- `pda_address TEXT PRIMARY KEY`
- `login TEXT NOT NULL`
- `normalized_login TEXT NOT NULL`
- `record_number INTEGER NOT NULL`
- `slot INTEGER NOT NULL`
- `last_tx_signature TEXT NOT NULL`
- `blockchain_name TEXT NOT NULL`
- `blockchain_key TEXT NOT NULL`
- `client_key TEXT NOT NULL`
- `paid_limit_bytes INTEGER NOT NULL`
- `used_bytes INTEGER NOT NULL`
- `last_block_number INTEGER NOT NULL`
- `last_block_hash TEXT`
- `arweave_tx_id TEXT`
- `is_server INTEGER NOT NULL DEFAULT 0`
- `server_address TEXT`
- `sync_servers_json TEXT NOT NULL DEFAULT '[]'`
- `access_servers_json TEXT NOT NULL DEFAULT '[]'`
- `sessions_json TEXT NOT NULL DEFAULT '[]'`
- `trusted_count INTEGER NOT NULL DEFAULT 0`
- `created_at_ms INTEGER NOT NULL`
- `updated_at_ms INTEGER NOT NULL`
- `raw_data_base64 TEXT NOT NULL`
- `first_seen_at_ms INTEGER NOT NULL`
- `last_synced_at_ms INTEGER NOT NULL`

Индексы:

- уникальный индекс на `login`
- уникальный индекс на `normalized_login`
- индекс на `slot`
- индекс на `last_tx_signature`

Правило использования:

- `login` хранит display-логин ровно в том регистре, как он записан в PDA;
- `normalized_login` хранит канонический lower-case логин;
- server runtime может использовать `normalized_login` для lookup и FK там, где внутренние записи живут в canonical lower-case.

### 4. `solana_user_pda_history`

Append-only история всех версий пользовательских PDA.

Назначение:

- хранить все старые публичные ключи и прочие поля прошлых версий;
- позволять видеть, когда и какая версия записи была актуальна;
- позволять разбирать изменения пользователя во времени.

Пример полей:

- `id INTEGER PRIMARY KEY`
- `tx_signature TEXT NOT NULL`
- `slot INTEGER NOT NULL`
- `block_time INTEGER`
- `pda_address TEXT NOT NULL`
- `login TEXT NOT NULL`
- `record_number INTEGER NOT NULL`
- `blockchain_name TEXT NOT NULL`
- `blockchain_key TEXT NOT NULL`
- `client_key TEXT NOT NULL`
- `paid_limit_bytes INTEGER NOT NULL`
- `used_bytes INTEGER NOT NULL`
- `last_block_number INTEGER NOT NULL`
- `last_block_hash TEXT`
- `arweave_tx_id TEXT`
- `is_server INTEGER NOT NULL DEFAULT 0`
- `server_address TEXT`
- `sync_servers_json TEXT NOT NULL DEFAULT '[]'`
- `access_servers_json TEXT NOT NULL DEFAULT '[]'`
- `sessions_json TEXT NOT NULL DEFAULT '[]'`
- `trusted_count INTEGER NOT NULL DEFAULT 0`
- `created_at_ms INTEGER NOT NULL`
- `updated_at_ms INTEGER NOT NULL`
- `raw_data_base64 TEXT NOT NULL`
- `saved_at_ms INTEGER NOT NULL`

Индексы:

- уникальный индекс на `(pda_address, record_number)`
- индекс на `login`
- индекс на `slot`
- индекс на `tx_signature`

---

## Зачем нужны и `current`, и `history`

Нужны обе таблицы:

- `solana_user_pda_current` хранит только последнюю актуальную версию и удобна для быстрых запросов;
- `solana_user_pda_history` хранит все версии и нужна для расследований и просмотра старых публичных ключей.

При обработке новой релевантной транзакции:

1. новая версия всегда добавляется в `solana_user_pda_history`;
2. актуальная строка в `solana_user_pda_current` вставляется или обновляется.

---

## Что именно считается “историей пользователя”

История нужна не для секретных паролей, а для публичных данных PDA.

В частности, история должна позволять видеть старые значения:

- `client_key`
- `blockchain_key`
- `sessions`
- `access_servers`
- `sync_servers`
- `server_address`
- других публичных полей PDA

Секретные приватные ключи или настоящие пользовательские пароли этот модуль не хранит и хранить не должен.

---

## Логирование

Модуль должен использовать нормальный logger, а не `System.out.println`.

Требования к логированию:

- совместимость с будущей интеграцией в общие логи сервера;
- явные уровни `INFO`, `WARN`, `ERROR`, `DEBUG`;
- короткие, но диагностичные сообщения;
- каждый важный переход состояния должен логироваться.

Что обязательно логировать:

- старт процесса;
- чтение конфига;
- вычисление `users_economy_config_pda`;
- старт websocket-подписки;
- успешную подписку;
- начало initial sync;
- окончание initial sync;
- вход в `READY`;
- periodic poll;
- число найденных сигнатур;
- число релевантных tx;
- число обновлённых PDA;
- реконнекты websocket;
- ошибки RPC/WS;
- переход в `FAILED`, если он будет.

---

## Конфигурация

В конфиге должны остаться только обязательные для постоянной эксплуатации параметры:

```text
SOLANA_RPC_URL=
SOLANA_WS_URL=
SOLANA_PROGRAM_ID=SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6

DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/shine_server_db
PGUSER=shine_server
PGPASSWORD=
SYNC_POLL_INTERVAL_SECONDS=300
```

Дополнительно:

- `SOLANA_COMMITMENT` не нужен как параметр;
- commitment должен быть зафиксирован в коде как `confirmed`;
- `HELIUS_API_KEY` не нужен;
- `SOLANA_NETWORK` не нужен.

---

## Поведение при ошибках

### Ошибка periodic poll

Если periodic poll не удался:

- это логируется как `WARN` или `ERROR`;
- `solana_sync_state.last_error` обновляется;
- модуль не должен сразу завершаться, если reconnect/retry ещё возможны.

### Ошибка initial sync

Если initial sync не удался:

- модуль не должен выставлять `READY`;
- отдельный процесс должен завершаться с ошибкой или оставаться в `FAILED`, в зависимости от выбранного runtime-режима;
- при встраивании в сервер основной startup должен считаться неуспешным.

### Аварийный fallback

Даже если основная логика опирается на историю по `users_economy_config_pda`, аварийный full snapshot всех `user_pda` можно оставить как последний защитный fallback на случай повреждённого или неполного RPC-ответа.

Но это должен быть именно крайний защитный сценарий, а не штатный рабочий путь.

---

## Почему хранить всю tx-историю полезно

Полный журнал `solana_sync_tx_history` нужен не только для самого синка, но и для эксплуатации:

- видно, что именно вернул RPC;
- видно, какие tx были признаны релевантными;
- видно, какие tx были проигнорированы и почему;
- можно поднимать старые кейсы без повторного запроса в Solana;
- упрощается аудит и отладка после инцидентов.

---

## Что должно получиться в итоге

В результате модуль должен работать так:

1. стартует как отдельный Java-процесс;
2. подписывается на realtime-обновления `shine_users`;
3. делает начальную актуализацию через историю `users_economy_config_pda`;
4. входит в `READY`;
5. раз в 5 минут делает дополнительный audit истории;
6. хранит:
   - состояние синка;
   - полную историю просмотренных транзакций;
   - актуальное зеркало всех пользовательских PDA;
   - историю всех версий пользовательских PDA;
7. после будущего переноса в SHiNE-сервер может использоваться как блокирующий startup-модуль:
   - сначала синхронизируется Solana;
   - потом сервер продолжает запуск остальных подсистем.

---

## Следующий шаг реализации

После утверждения этого документа модуль нужно доработать в коде:

1. упростить конфиг;
2. заменить текущее логирование на logger;
3. выделить lifecycle-сервис с `awaitReady()`;
4. реализовать вычисление `users_economy_config_pda`;
5. реализовать polling истории по сигнатурам;
6. добавить runtime-таблицы PostgreSQL;
7. добавить запись в `current` и `history`;
8. добавить periodic guard раз в 5 минут;
9. сохранить отдельный `main` для запуска как процесса.

## User PDA 1.0

Модуль синхронизации принимает только [User PDA 1.0](user_pda/README.md).

При чтении записи действуют следующие правила.

- `RecoveryKeyBlock`, sessions, trusted state, archive head и `sync_servers` отсутствуют;
- `BlockchainRegistryBlock` содержит append-only список fork в порядке `blockchain_key + created_at_ms + paid_limit_bytes`;
- `ServerProfileBlock` в 1.0 допускает один адрес сервера, `AccessServersBlock` — 0 или 1 access server;
- в compatibility SQL-поля проецируется **последний** fork как активный `blockchain_key/paid_limit_bytes`;
- полный список fork сохраняется в `blockchain_forks_json`, поэтому поиск пользователя по старому blockchain key остаётся возможным;
- `blockchain_name` для compatibility view вычисляется как `<normalized_login>-NNN`, где `NNN` соответствует номеру fork `001..999`; PDA с `fork_count > 999` сервером не принимается;
- удалённые tip-поля (`used_bytes`, `last_block_*`, Arweave tx id) в PDA 1.0 больше не являются источником истины и в compatibility snapshot заполняются нейтральными значениями;
- server profile считается присутствующим, если опубликован один server address; в старые SQL-поля временно проецируется этот адрес.

После обнаружения изменения модуль перечитывает текущую PDA через Solana RPC и декодирует её.

---

## Server-local key rotation state (PostgreSQL v26)

Начиная с migration v26 сервер хранит локальное состояние длительной смены ключей отдельно от данных Solana PDA.

В `solana_user_pda_current` добавлены локальные поля:

- `rotation_status` — быстрый текущий статус (`NONE` в обычном режиме);
- `rotation_session_id` — ссылка на текущую запись `key_rotation_sessions`.

Эти поля **не являются частью PDA**, не приходят из Solana и не должны перезаписываться обычным Solana sync upsert-ом.

Подробный прогресс хранится в `key_rotation_sessions`: только публичные old/new root/blockchain/client keys, выбранная точка fork, старый tip, reason/comment, прогресс, ошибка/retry и статусы необязательных wallet/DM этапов. Пароли и приватные ключи в PostgreSQL не сохраняются.

Первая серверная запись создаётся сразу в `COPYING_CHAIN`; состояния `PREPARING` в БД нет. Завершённые `COMPLETE`/`ABORTED` sessions остаются как журнал, а `solana_user_pda_current.rotation_status` возвращается в `NONE`.

### Candidate blocks ротации (PostgreSQL v27)

Будущая ветка во время `COPYING_CHAIN` хранится в отдельной таблице `key_rotation_candidate_blocks`. Она не является частью текущего materialized blockchain state и не должна попадать в обычную `blocks` до финального переключения fork.

Для каждого candidate DataItem сохраняются rotation session, login, candidate blockchain name, block number/hash, полный ANS-104 DataItem, DataItem id и статус публикации. Уникальность `(rotation_session_id, block_number)` запрещает две разные версии одного candidate-блока.

Arweave/Turbo publisher обрабатывает candidate-блоки приоритетно. `key_rotation_sessions.progress_current` отражает число DataItem, уже реально опубликованных publisher-ом, а не число принятых API-сервером.


## V2 регистрация — разработка (2026-10-23, этап 6, без развёртывания)

Для новых `login@namespace` используется `SHA256(UTF8("user_login=" + fullLogin))` как один 32-byte PDA seed; для namespace — `SHA256(UTF8("namespace=" + namespace))`. `IX_CREATE_NAMESPACE=7` читается как отдельное событие. `SolanaUsersSyncService` декодирует namespace независимо от user-PDA и сохраняет снапшоты namespaces в `shine_namespace_current`; paid user-PDA параллельно синхронизируются как прежде. При upsert Solana запись переносит логического пользователя `FREE_CERT → PAID` без изменения логина и исходной даты в `user_identity_current`; free-сертификат не превращается в фальшивый Solana PDA. Общий индекс появляется в DB v33. Миграция DB v35 консолидирует исторические `PAID_DIRECT`/`PAID_UPGRADED` в `PAID` и переопределяет Solana-trigger, чтобы все последующие PDA синхронизировались в одном платном статусе. `free_data_item_id` и `free_registration_certificate` остаются как свидетельства первоначальной бесплатной регистрации, но не создают особый статус. Standalone sync можно запускать только после применения миграций DB v33–v35 через Java-сервер.

**ВНИМАНИЕ:** проверить на настоящем PostgreSQL + RPC replay до включения. Read-only economy-PDA остаётся индексом истории через `getSignaturesForAddress`, не гарантирует websocket account notification.


## Логин с оригинальным регистром (2026-10-28)
При чтении PDA 1.0 `login` сохраняет регистр из подписанного on-chain состояния, а `normalized_login`/имя пользовательского блокчейна формируются из ASCII lowercase. Адрес PDA рассчитывается как `find_program_address(SHA256("user_login=" + ASCII-lowercase(fullLogin)))`; это предотвращает отдельные адреса для `SuperMan@free` и `superman@free`. Никаких переименований исторических данных нет — проект стартует с новой БД.

## 2026-10-28 — Неизменяемый регистр логина (PostgreSQL v37)

- В `user_identity_current.login` хранится **написание первой регистрации**, включая заглавные буквы. В `normalized_login` — его lowercase-форма для поиска и уникальности.
- v37 добавляет BEFORE INSERT/UPDATE-проверку: `normalized_login = lower(btrim(login))`, а после создания идентичности оба поля неизменяемы.
- `shine_sync_identity_from_solana()` отклоняет PDA, если для того же нормализованного имени его `login` не совпадает **точно** с Arweave-сертификатом или предыдущей регистрацией. При FREE_CERT → PAID нельзя изменять только регистр.
- Сервер перед первым `AddBlock` сверяет HEADER с точным `user_identity_current.login`; нормализованное имя цепочки этому не противоречит.
- Никакого преобразования существующих signed-блоков нет; новая тестовая эпоха создаётся с чистой БД и без старых HEADER.

## 2026-10-29 — Base64-ключ runtime blockchain state (PostgreSQL v38)

`blockchain_state_store.blockchain_key` является runtime-ключом для проверки `AddBlock` и хранится строго как Base64 от 32 байтов. Исходные ключи Solana PDA и free-сертификата могут оставаться в Base58 в identity-проекции; при создании blockchain state сервер записывает нормализованный Base64. Bootstrap v38 идемпотентно переводит уже сохранённые Base58-значения state в Base64.

### Синхронизация изменения цены namespace (2026-11-08)

Instruction `shine_users` opcode 8 (`update_namespace_price`) передаёт economy PDA в метах (read-only). Исторический скан этого PDA обнаруживает транзакцию и загружает актуальный снимок затронутого namespace PDA через getMultipleAccounts. Декодер принимает namespace v1.0 (`currency_code=1` по умолчанию) и v1.1 (добавлен один байт currency code после u64 fee), только код 1. Postgres v40: `shine_namespace_current.currency_code SMALLINT DEFAULT 1`; `UPSERT` обновляет `registration_fee_lamports` и `currency_code` при slot не старее существующего. `GetNamespaces` и `CheckRegistrationLogin` получают цену из БД после sync.

Важное условие: history sync запускается по economy PDA. Поскольку она read-only, subscription по изменению данных economy PDA не сработает; нужен регулярный history polling, а перед фактической оплатой клиент читает namespace напрямую из сети.
# Операции поддержки

Синхронизатор распознаёт инструкции `shine_users` 9 (`SUPPORT_USER`) и 10
(`SUPPORT_DAO`) в истории подтверждённых транзакций. Их параметры остаются
бинарными данными инструкции; окончательные пользовательские счётчики всегда
достоверны в PDA Solana; сервер хранит отдельный индекс для быстрого отображения.

## Финансовый журнал поддержки (12.11.2026)

`SupportHistoryIndexer` работает внутри цикла `SolanaUsersSyncService` и имеет **отдельный checkpoint** `solana_support_sync_state`. Это важно: основной user-PDA синхронизатор при первом запуске использует snapshot и может не воспроизводить старые транзакции.

Индексатор опрашивает `getSignaturesForAddress(shine_users_economy_config)` на **finalized** RPC (рекомендуется архивный Helius endpoint), при первом запуске читает все доступные подписи до начала истории, затем обрабатывает от старых к новым. Для успешных транзакций считывает `getTransaction(jsonParsed)` и инструкции `shine_users.support_user` (tag 9) и `shine_users.support_dao` (tag 10) версии Stars с обязательным `amount_star_cents`; события `SHINE_STARS_V1` сверяются по полям и количеству. В сверку идут только строки, которые начинаются с `Program log: SHINE_STARS_V1|` и напечатаны самой `shine_users`, вызванной инструкцией верхнего уровня (глубина вызова определяется по строкам `Program <id> invoke [N]` / `Program <id> success|failed`; строки, которые печатает программа, стек не меняют). События других программ (Memo, чужой `msg!`) и вызовы `shine_users` через CPI игнорируются: иначе посторонняя транзакция с economy PDA добавила бы «лишнее» событие и навсегда остановила индексатор. Старые тестовые инструкции без Stars пропускаются (без миграции). Учитывает несколько инструкций в одной транзакции. Суммы сохраняются в PostgreSQL `NUMERIC(20,0)`, поскольку Solana `u64` может превышать Java `long`.

Таблицы: `solana_support_sync_state`, `solana_support_transfers`, `solana_support_user_stats`; представления: `solana_support_channel_totals`, `solana_support_message_totals`. В SQL-представлениях суммы **без проверки авторства**: нельзя публично показывать их напрямую! Для API `GetSupportTotals` добавлена проверка через таблицы `channel_names_state` и `blocks`. Профили получают три кешированных счётчика через `GetSupportStats` (PostgreSQL),
не делая Solana RPC при каждом просмотре.

Checkpoint обновляется в той же PostgreSQL-транзакции, что и запись всех донатов из Solana-транзакции. Повторный запуск продолжает с последней успешно обработанной подписи. При недоступной исторической транзакции или исчезнувшей checkpoint-подписи синхронизация **останавливается с ошибкой**, а не перескакивает вперёд; требуется RPC с полной историей. Наличие `getSignaturesForAddress` само по себе НЕ гарантирует архивную полноту Helius/RPC. Начальные транзакции должны быть доступны провайдеру.

Индексатор включается вместе с `solana.users.sync.enabled=true`, использует те же PostgreSQL credentials и RPC URL. Новый `GetSupportHistory` показывает финализированные переводы из этой таблицы с пагинацией и `ready`-состоянием. Реальный прогон полной архивной истории, тестирование с живым Helius и публичный API проверенных агрегатов требуют отдельной интеграционной проверки перед production.


### Кеш пользовательских счётчиков поддержки (12.11.2026)

`solana_support_user_stats` хранит `normalized_login` и три поля
`NUMERIC(20,0)`: `support_sent`, `support_received`, `dao_direct`. Отправленное и полученное учитываются по полной заявленной сумме Stars до комиссии; `dao_direct` учитывает только прямые переводы DAO. Представления сумм каналов и сообщений также суммируют полную сумму Stars, хотя фактический перевод SOL получателю меньше на комиссию.
При чистом запуске тестового сервера существующая история SOL не импортируется.
В новый кеш агрегируются исключительно транзакции со стоимостью Stars в центах. Флаг `stats_cache_ready` в `solana_support_sync_state`
предотвращает повторный полный подсчёт при каждом запуске.

Далее каждая новая уникальная инструкция записывается в журнал и увеличивает
счётчики соответствующих пользователей **в одной PostgreSQL-транзакции с
checkpoint**. Повторная инструкция с теми же `(signature, instruction_index)`
не увеличивает кеш. Для `support_user`: отправителю прибавляется вся сумма,
получателю — сумма Stars после округления 10% DAO вверх до сотой. Для `support_dao`: отправителю прибавляется вся сумма в
`dao_direct`. Первая история может занимать время; флаг `history_complete`
становится TRUE только после успешного полного прохода. API `GetSupportStats`
при FALSE возвращает `ready=false`, чтобы не показывать неполные суммы.

Free-аккаунты не имеют Paid PDA; API использует `solana_user_pda_current`
и возвращает `available=false` без демонстрации фиктивной статистики.
Текущая статистика может отставать от Solana до следующего poll. Для аудита
возможна отдельная сверка с полями `SupportStats` ончейн PDA.

**Восстановление кеша:** при необходимости полного пересчёта из сохранённого
журнала транзакций на остановленном синхронизаторе выполнить
`UPDATE solana_support_sync_state SET stats_cache_ready=FALSE WHERE id=1`,
после чего запустить синхронизатор. Не удалять journal/checkpoint без специальной
процедуры повторной полной индексации.
