# Общий формат пользовательского блока — CORE v2 / CONTENT v1

> Историческая редакция. Для обеих сетей используйте [Core/Data 1.0](core-data-v1.md). Бинарная оболочка и алгоритм подписи ниже устарели.

Одно событие = два подписанных ANS-104 Ed25519 DataItem одного blockchain key. Frame v1 — исторический формат, не активный контракт. Все целые поля CORE/CONTENT — BigEndian; ANS-104 envelope использует собственную спецификацию (числа LittleEndian).

## CORE v2

| Поле | Байт | Значение |
|---|---:|---|
| frameCode | 1 | 1 |
| prevCoreHash32 | 32 | SHA-256 предыдущего бинарного CORE; для HEADER нули |
| blockNumber | 4 | 0..2147482623 |
| timestamp | 8 | Unix seconds, неотрицательный; допуск в будущее 60 секунд |
| contentHash32 | 32 | SHA-256 полного бинарного CONTENT |
| contentDataItemId32 | 32 | SHA-256 подписи CONTENT DataItem |
| lineCode | 4 | только при наличии линии |
| prevLineBlockNumber | 4 | только при наличии линии |
| prevLineCoreHash32 | 32 | только при наличии линии |

Размер строго 109 или 149 байт; наличие линии определяется размером и проверяется по типу CONTENT. HEADER №0 без линии. Нет back32, blockSize или подписанного порядкового номера линии. [Линии](02_Blockchain_Kinds_and_Lines.md).

## CONTENT v1

| Поле | Байт |
|---|---:|
| contentCode (=1) | 1 |
| type | 2 |
| subType | 2 |
| version | 2 |
| смысловое body | остаток |

Все три поля — unsigned 16-bit. Типы и версии см. [реестр body](22_Content_Body_Reference.md) и [индекс](00_Blockchain_Formats_and_Block_Types.md). Обычно body version=1; для HEADER также 2/3 (новая прямая запись требует v3). Структурные префиксы линии отсутствуют в CONTENT; target-поля сохраняются. Неизвестный тип/версия не применяется сервером.

## ANS-104 envelope (Ed25519)

```text
u16 LE signatureType = 2
signature[64]
owner[32]
u8 target_present; [target[32] if present]
u8 anchor_present; [anchor[32] if present]
u64 LE tags_count
u64 LE tags_size
Avro tags[tags_size]
payload[remaining]
```

Штатный генератор создаёт записи без target/anchor; парсер поддерживает optional поля. Лимиты парсера: 128 тегов, 65536 байт сериализованных тегов. Подписываемое сообщение — ANS-104 deepHash списка `dataitem`, `1`, строковое значение signatureType (`2`), owner, target, anchor, rawAvroTags, payload (строки UTF-8). См. `Ans104DataItem.buildSigningMessage`.

## Подписи и идентификаторы

1. Клиент сериализует CONTENT, подписывает ANS-104 Ed25519 (signature type 2), без поисковых тегов SHiNE.
2. Формирует CORE с хешем CONTENT и ID его подписанного DataItem; подписывает вторым ANS-104 тем же ключом с тегами `App=test5595`, `n`, условным `l`.
3. Проверяются обе подписи (ANS-104 deep-hash), разрешённый для эпохи owner, ID, хеш содержимого, теги и семантическая связность. Проверка одного CORE не означает валидность всей пары.

`blockHash = SHA256(CORE payload)`, `contentHash = SHA256(CONTENT payload)`, `dataItemId = SHA256(signature)`. Эти значения нельзя взаимозаменять. Форматы сетевых тегов и публикации: [транспорт](17_ANS104_Arweave_Transport.md).

## Внутренний контейнер

`[u32 BE длина CORE DataItem][полный CORE ANS-104][полный CONTENT ANS-104]` — формат `blockBytesB64`, `block_bytes`, не отдельный ANS-104 и не публикуется в Arweave. Границы CORE item: 116..65865 байт, CONTENT item: 116..8388608 байт, сумма с префиксом не более 8454477 байт. CONTENT payload не более 8388491 байт; транспортные и семантические лимиты могут быть ниже. Одна строка PostgreSQL на пару, `block_hash`, `block_signature`, `data_item_id` относятся к CORE.

Реализация: `CoreRecord`, `ContentRecord`, `ContentBodyParser`, `CoreContentContainer`, `CoreContentTransport`, `Ans104DataItem`, `BchBlockEntry`. [Тестовые векторы](vectors/core-content-v1.tsv). [AddBlock](../API/04_Add_Block_to_Blockchain_API.md).

## Уровни валидности

`CoreRecord.parse` проверяет структуру: номер предшественника линии строго меньше номера текущего блока; для положительного канального кода номер корня меньше текущего номера, предшественник не раньше корня. Значения времени проверяются отдельно `checkTimestamp(nowSeconds)`. Допустимый signed `lineCode` дополнительно ограничивается `CoreContentTransport.lineTag` и `ContentBodyParser`.

`CoreContentTransport.verifyPair` проверяет криптографию пары, но не глобальный хвост, права на ключ или актуальность ветки без внешнего контекста. `BchBlockEntry.fromCoreContent` использует owner самого CORE при первичной проверке и разбирает body; доверие к этому owner устанавливается вызывающим кодом по реестру/состоянию цепочки (`BchCryptoVerifier.verifyBlock`). Нельзя считать self-claimed owner доказательством личности.

`verifyPayload` сверяет только hash и бинарную оболочку CONTENT; он не проверяет подпись CONTENT или его DataItem ID. Дополнительные ANS-104 теги, не входящие в зарезервированный набор, не запрещены серверным проверяющим кодом. Штатный клиент создаёт ровно предусмотренные CORE-теги и CONTENT без тегов. Имена тегов сравниваются с учётом регистра.

Пошаговая процедура: [создание и проверка](21_Block_Creation_and_Validation.md).
