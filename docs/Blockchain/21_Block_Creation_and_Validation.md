# Создание, подпись и добавление события

> Историческая редакция. Для обеих сетей используйте [Core/Data 1.0](core-data-v1.md). Бинарная оболочка и алгоритм подписи ниже устарели.

Состояние кода 29.11.2026 (client 1.20.77 / server 1.16.43). Алгоритм предыдущего формата. Бинарные поля: [CORE/CONTENT](01_Common_Block_Format.md), [реестр body](22_Content_Body_Reference.md).

## 1. Контекст

Одно событие имеет один глобальный номер и два независимо подписанных ANS-104 DataItem. CORE хранит ссылки истории, CONTENT — тип, версию и смысловое тело. Сервер не подписывает события вместо автора.

1. Определить зарегистрированный login и разрешённый blockchain key текущего fork (`login-NNN`, NNN=001..999). Получить фактический глобальный хвост и CORE hash. Для пустой истории номер −1, hash из 32 нулей.
2. Выбрать type/subType/version и body по реестру. Для события с линией получить её канонический хвост или root, если событий ещё нет.
3. Не подменять глобальный номер предшественника порядковым индексом линии, а CORE hash — ID DataItem.

## 2. Сериализация и подпись

Псевдокод (имена функций условные, не API SDK):

```text
body = encodeBody(type, subType, version, values)
contentPayload = u8(1) || u16BE(type) || u16BE(subType)
                 || u16BE(version) || body
contentItem = signANS104Ed25519(contentPayload, [], blockchainKey)
contentHash = SHA256(contentPayload)
contentId = SHA256(contentItem.signature64)

n = previousGlobalNumber + 1
corePayload = u8(1) || previousGlobalCoreHash32 || int32BE(n)
              || int64BE(unixSeconds) || contentHash || contentId
if lineRequired:
    corePayload = corePayload || int32BE(lineCode)
                  || int32BE(previousLineGlobalNumber) || previousLineCoreHash32

tags = [("App", "test5595"), ("n", decimal(n))]
if lineRequired: tags += [("l", lineTag(lineCode))]
coreItem = signANS104Ed25519(corePayload, tags, blockchainKey)
container = u32BE(len(coreItem.rawBytes)) || coreItem.rawBytes || contentItem.rawBytes
blockHash = SHA256(corePayload)
coreId = SHA256(coreItem.signature64)
```

`signANS104Ed25519` подписывает стандартный ANS-104 deepHash, не `SHA256(payload)` напрямую. Обе записи должны иметь один owner. Штатный клиент не задаёт target/anchor в envelope. Социальные target находятся внутри CONTENT, не в ANS-104 target. Размеры и формула deepHash — в [общем формате](01_Common_Block_Format.md).

## 3. HEADER и пример линии

Если история отсутствует, создать HEADER 1.0 (type=0/subType=0/version=1). CORE: номер 0, prevCoreHash=zero32, без линии. Логин, accountType, список прежних аккаунтов при Primary, лицензия и исходный ключ находятся в CONTENT. HEADER служит корнем всех системных линий и канала 0.

Пример последовательности (H0/H1/H2/H3 — SHA-256 соответствующих CORE; это схема ссылок, не подписанный тестовый вектор):

| N | Событие | prevCoreHash | signed lineCode | prevLineBlockNumber / hash |
|---:|---|---|---:|---|
| 0 | HEADER | zero32 | нет | нет |
| 1 | CREATE_CHANNEL | H0 | 2147483647 (TECH) | 0 / H0 |
| 2 | POST в канале 1 | H1 | 1 | 1 / H1 |
| 3 | LIKE на внешний блок | H2 | нет | нет |
| 4 | POST в канале 1 | H3 | 1 | 2 / H2 |

У POST №2 сервер вычисляет индекс линии 0, у POST №4 — 1. LIKE не меняет хвост линии канала. CREATE_CHANNEL — TECH-событие и одновременно root канала 1.

## 4. Отправка и принятие

Выполнить авторизованный WS `AddBlock` с `blockchainName`, `blockNumber`, совместимым `prevBlockHash` и `blockBytesB64=Base64(container)`. См. [API](../API/04_Add_Block_to_Blockchain_API.md). Приватный ключ не передаётся серверу.

Основные шаги `Net_AddBlock_Handler` (сгруппированы):

1. Проверяет имя, блокировки resync/rotation; захватывает lock физической цепочки; получает `blockchain_state` (может восстановить пустое состояние известного владельца).
2. Ограничивает Base64 и размер контейнера, сверяет квоту с Solana-проекцией (0 — без chain-size лимита). Квота проверяется до разбора блока.
3. `BchBlockEntry.fromCoreContent` распаковывает оба DataItem, проверяет подписи, совпадение owner, hash/ID CONTENT, время, signed tags и body/line type. На этом этапе owner самозаявленный.
4. Проверяет bootstrap HEADER, идентичность, правила каналов, редактирования и статусных действий, отклоняет отключённый REPOST. Новый HEADER требует V3 и известных прежних аккаунтов; заявление не доказывает владение.
5. Проверяет `n=last+1`, совпадение с номером запроса, signed prevCoreHash, авторизованный blockchain key и initial key для HEADER. JSON prevBlockHash не является источником истины.
6. Для линии проверяет существование/тип root и текущий хвост, вычисляет индекс. Для прямой записи дополнительно проверяет права голоса 70/80 и запрещённые поля профиля.
7. `BlockchainWriter.appendBlockAndState` атомарно добавляет строку `blocks_store`, меняет состояние и проекции. Сигнал publisher не задерживает локальный ACK до ответа Turbo.

Успех: `status=200`, `serverLastGlobalNumber`, `serverLastGlobalHash`. При неопределённом результате проверить сохранённые bytes/hash через чтение цепочки. Не создавать сразу новое событие: сервер мог принять первое. Обычный AddBlock не является безусловно идемпотентной операцией; точный повтор импорта в канонической ветке может вернуть `already_present`.

## 5. Публикация и восстановление

Оригиналы подписей и payload не меняются. Publisher отправляет CONTENT первым, CORE вторым. Только подтверждение обоих upload завершает pending-публикацию. Внешнее долговременное наличие и локальный ACK — разные факты. Importer ищет CORE, загружает CONTENT по signed ID и применяет полную пару с проверкой owner/сегмента и канонической связности. Дыра не считается применённым событием. Подробнее: [Arweave](17_ANS104_Arweave_Transport.md).

При fork сохранённый префикс остаётся подписан прежними ключами; новый ключ подписывает TECH_FORK и следующие события. См. [fork](18_KEY_ROTATION_AND_FORK_TARGETS.md) и [API ротации](../API/19_Key_Rotation_API.md).

## 6. Источники реализации

| Слой | Исходники |
|---|---|
| Java wire format | `SHiNE-server/shine-server-blockchain/src/main/java/blockchain/`: CoreRecord, ContentRecord, Ans104DataItem, CoreContentContainer, CoreContentTransport, ContentBodyParser, BchBlockEntry, BchCryptoVerifier |
| Бинарные body | тот же модуль, `body/*.java`, `MsgSubType.java` |
| Клиентские кодеки | `shine-UI/js/services/core-content.js`, `ans104-data-item.js`, `protocol-tags.js` |
| Сервер | `shine-server-net-protocol`: Net_AddBlock_Handler, LineContinuity, BlockchainWriter |
| Публикация/импорт | `shine-server-archive`: ArchiveBlockPair, ArweaveBlockPublisherService, ArweaveBlockSyncService |
| Векторы | [core-content-v1.tsv](vectors/core-content-v1.tsv), генератор в том же каталоге |

Автономные проверки: `bash scripts/tests/core-content-all.sh`. Они не заменяют тесты живой БД, Solana и Turbo.
