# AddBlock API

> В [Core/Data 1.0](../Blockchain/core-data-v1.md) GetServerInfo добавляет coreProtocol, GetUser добавляет requiresHeaderRecreation. AddBlock принимает новый контейнер Core/Data. Запись ротации ключей отключена.

Для проверки подписей и связей используйте [векторы Core/Data 1.0](../Blockchain/vectors/core-data-v1.b64).

## Назначение

Один AddBlock добавляет одно пользовательское событие: два оригинальных подписанных ANS-104 DataItem, один глобальный номер, одна запись PostgreSQL. Формат Frame v1 в активном AddBlock не принимается.

## Request

```json
{
  "op": "AddBlock",
  "requestId": "...",
  "payload": {
    "blockchainName": "alice@free-001",
    "blockNumber": 42,
    "prevBlockHash": "64 hex chars",
    "blockBytesB64": "..."
  }
}
```

- `blockchainName` — целевая цепочка; `blockNumber` совпадает с CORE и равен `serverLast+1`.
- `prevBlockHash` — сохранённое совместимое поле запроса; авторитетная проверка — подписанный `prevCoreHash32` против серверной вершины. Для HEADER #0 — нули. Серверный hash = SHA-256 бинарного CORE, не ID DataItem.
- `blockBytesB64` — Base64 (стандартный алфавит) внутреннего контейнера `[u32 BE длина CORE DataItem][CORE ANS-104][CONTENT ANS-104]`. Обе части полные и исходные; контейнер не является ANS-104. `back32` и подписанный `lineSeq` отсутствуют.

## Проверки

- Обе подписи Ed25519 ANS-104 и owner (один и тот же разрешённый blockchain key); ID и hash CONTENT из CORE; signed `App=test5595`, `n`, условный `l`; старые `t`/`c` для блоков не применяются. `bad_block_format` включает ошибки структуры, signed tags, соответствия пары и семантики.
- Новый HEADER #0 требует body version=1 (HEADER 1.0), регистрационный login точного написания и initial blockchain key, равный авторизованному ключу первого fork. Тип 0–4; список предыдущих аккаунтов только у Primary.
- Глобальный номер, prevCoreHash, корень и текущий канонический хвост линии. Внутренний `this_line_number` вычисляет сервер: первая запись TEXT — 0, системной линии — 1. Внутренние системные `line_code=0` и `msg_type` сохраняются; signed lineCode читается из CORE. Существующие семантические проверки и квоты сохранены.
- Для нового `CreateChannelBody` техническое имя длиной 4–32 символа (`A-Z`, `a-z`, `0-9`, `_`, `-`); нарушение возвращает `bad_channel_name`. В архивном replay прежняя семантика коротких имён сохранена, но формат новой пары обязателен. Дубликат canonical slug для владельца и типа — `409 channel_name_already_exists`; replay сохраняет прежнюю политику проекции.
- `TEXT_CHANNEL_DELETE` остаётся обычным line-based block с пустым текстом. Отдельная операция не вводится.
- Base64 ограничивается максимальным размером контейнера до декодирования; фактический лимит WS/Jetty может быть меньше. Фактические лимиты нужно проверить на стенде.

## Основные ошибки

- `bad_block_base64`, `bad_block_format`, `bad_signature` / `signature_verify_failed`;
- `bad_block_number`, `req_global_mismatch`, `bad_prev_hash`;
- `line_root_not_found`, `bad_line_root`, `bad_line_state`, `bad_prev_line_number`, `bad_prev_line_hash`;
- `limit_exceeded`, `bad_channel_name`, `channel_name_already_exists`;
- `key_rotation_in_progress` (423), `key_rotation_check_failed`.

Успех: прежний ответ `status=200`, `serverLastGlobalNumber`, `serverLastGlobalHash`. Обычный повтор AddBlock с уже записанным номером по-прежнему проверяется по текущей вершине (клиент сверяет точные канонические bytes и hash; при неопределённом результате повторяет исходный контейнер, а не подписывает новое событие). Повтор архивного импорта той же точной пары в выбранной канонической цепочке — `already_present`.

## Storage / publish / GetBlockchainBlock

### Клиентская публикация

При успешном `AddBlock` сервер сохраняет исходные подписанные CORE/CONTENT и
отдельное состояние `PENDING_TURBO`. Ответ дополнительно содержит `blockNumber`,
`coreHash`, `contentHash`, `publicationStatus`. Сервер не загружает пользовательские
блоки в Turbo. Браузер оплачивает загрузку своим Turbo-кошельком: CONTENT, затем
CORE. Каждая повторная попытка использует байты из сохранённого контейнера.

Авторизованный владелец цепочки вызывает `BlockPublication` с
`{"blockchainName":"alice-001","action":"list"}`. Ответ `pendingBlocks`
содержит максимум 16 записей с номерами, ID, хешами, статусом и признаками
подтверждения каждой части. Исходный контейнер каждой записи читается через
`GetBlockchainBlock`; клиент сверяет хеш CORE. После попытки клиент вызывает
`BlockPublication` с `action=report`, `blockNumber`, `contentId`, `coreId`,
`contentHash`, `coreHash`, `error` (пустая строка при успехе). Несовпадение ID или
хешей даёт `409 PUBLICATION_CONFLICT`; сообщение клиента само по себе не является
подтверждением Turbo.

Фоновая проверка сервера запрашивает у Turbo статус обоих DataItem по сохранённым
ID. Только доступность обеих частей переводит пару в `TURBO_CONFIRMED`.
Импортёр позже скачивает и сравнивает точные bytes пары, после чего выставляет
`ARWEAVE_CONFIRMED` без повторного применения блока. Принятая пара участвует
в цепочке до Turbo-подтверждения. После 16 незавершённых публикаций новый
`AddBlock` получает `429 pending_publication_limit` с номером и хешем первой
незакрытой публикации, её статусом и `retryAfter` в секундах. Срок 30 минут
не включает загрузку сервером: очередь хранится до подключения клиента.

Клиентская публикация этого этапа поддерживается браузерным UI. Тестовый
издатель и remote AddBlock не участвуют в этом сценарии и считаются
устаревшими путями; они не подтверждают внешнюю публикацию.

В существующем `blocks_store.block_bytes` хранится контейнер целиком; `block_hash`, `block_signature`, `data_item_id` — hash, подпись, ID CORE. Размер цепочки увеличивается на фактическую длину контейнера. Сохраняются существующая транзакция и очередь; локальный AddBlock ACK не равен Turbo ACK. Публикация CONTENT -> CORE и загрузка пары из Arweave реализованы; локальный ACK не подтверждает публикацию.

`GetBlockchainBlock` возвращает `blockHash` (хеш CORE) и исходный `blockBytesB64` из одной записи без переупаковки. `GetMyBlockchain` и чтение каналов извлекают смысловое тело CONTENT из пары. Старые JSON-поля и операции сохранены; GetMyBlockchain дополнительно возвращает thisLineNumber из существующей БД. Клиент понимает новый контейнер.

### HEADER body v2 (2026-11-27)

Номер CONTENT body v2 допустим только для HEADER (type=0, subType=0, CORE №0). Поле лицензии описано в [TECH-блоках](../Blockchain/10_TECH_Blocks.md). JSON-контракт AddBlock и проверки подписей/хешей не меняются.

### HEADER body v3 (2026-11-27)

Новая прямая запись HEADER требует V3 (`header_v3_required`); предшественники проверяются по каталогу (`previous_account_not_found`), но владение не проверяется. Архивное восстановление допускает V1/V2 и не требует наличия предшественников в локальном каталоге. Новые USER_PARAM `account_role` / `official` запрещены для всех версий (`account_type_immutable`). Новые подтверждения `80/70` проверяются по правилам [Connections](11_Connections_API.md); архивная история принимается без проверки текущих прав голоса. См. [формат TECH](../Blockchain/10_TECH_Blocks.md).

## Дополнительные правила текущего обработчика

Квота проверяется перед парсингом; `paid_limit_bytes=0` (и отсутствие PDA) означает отсутствие chain-size лимита, но не отсутствие транспортных ограничений. `prevBlockHash` из JSON не определяет связность — проверяется signed CORE. Запрос блокируется при resync (`chain_resync_in_progress`, 423). Новый блок `TEXT_CHANNEL_DELETE` линии 0 отклоняется (`cannot_delete_publications`); `TEXT_REPOST` отклоняется (`repost_disabled`) также при replay. Порядок проверок и формирование оригинальных bytes: [алгоритм записи](../Blockchain/21_Block_Creation_and_Validation.md).

При несовпадении подписанного тега `App` с режимом сервера: `422`, `code=WRONG_APP_NAMESPACE`.

### Пять типов аккаунтов (миграция 51)

Новые связи 10/14/60 требуют личных аккаунтов, 40/50/52/54 — двух Primary (`personal_relation_not_allowed`); 80 — Primary к Primary/Organization; 70 — сияющий Primary к сияющему Primary/Alternative/Organization. Новая декларация `shine` недоступна Bot/AI (`shine_declaration_not_allowed`). Отзыв связи остаётся доступен; импорт не меняет подпись исторических блоков.
