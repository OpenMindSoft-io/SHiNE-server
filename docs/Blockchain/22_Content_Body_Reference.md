# Реестр бинарных body пользовательских событий

Для обеих сетей используйте [Core/Data 1.0](core-data-v1.md). Различия между чтением и созданием приведены после таблицы.

Сверен с `ContentBodyParser`, `MsgSubType` с классами `blockchain/body/*.java` и `Net_AddBlock_Handler`. Содержит bytes после заголовка CONTENT `[1] contentCode + [2] type + [2] subType + [2] version`. Не включает CORE, ANS-104, lineSeq, back32 или старые структурные префиксы body.

## Обозначения

Все целые BigEndian. `u8/u16` — беззнаковые; `i32/i64` — знаковые Java int/long с дополнительными ограничениями поля. `str8` = `u8 byteLength + UTF-8 bytes`, `str16` = `u16 byteLength + UTF-8 bytes`. Длина всегда в байтах. `hash32` — ровно 32 байта. `text` — str16. Не дописывать padding, terminator или произвольные поля.

```text
externalTarget = str8(toLogin) || u16(toForkNumber) || i32(toBlockGlobalNumber) || hash32(toBlockHash32)
compactTarget  = i32(toBlockGlobalNumber) || hash32(toBlockHash32)
```

Для externalTarget login 1..255 UTF-8 байт, не blank; fork 1..999. Для обоих target номер неотрицательный, hash ненулевой. Собственные edit не содержат login/fork. Оба target используют CORE hash. Поля линии подписываются только в CORE.

## Таблица всех типов

| type | subType | Событие | Линия CORE | Body (в порядке полей) |
|---:|---:|---|---|---|
| 0 | 0 | HEADER | нет | HEADER 1.0 (ниже) |
| 0 | 1 | TECH_CREATE_CHANNEL | T | str8(name), str16(description), u16(channelType), u16(channelTypeVersion) |
| 0 | 2 | TECH_FORK | T | fork body (ниже) |
| 1 | 10 | TEXT_POST | канал | text |
| 1 | 11 | TEXT_EDIT_POST | канал | compactTarget, text |
| 1 | 20 | TEXT_REPLY | нет | externalTarget, text |
| 1 | 21 | TEXT_EDIT_REPLY | нет | compactTarget, text |
| 1 | 30 | TEXT_RATING | нет | externalTarget, text |
| 1 | 50 | TEXT_REPOST | канал | externalTarget, text; запись отключена |
| 1 | 90 | TEXT_CHANNEL_META | канал | text |
| 1 | 92 | TEXT_CHANNEL_DELETE | канал | u16(0) |
| 1 | 100 | TEXT_ENTRYPOINT | канал | text |
| 1 | 110 | TEXT_EXERCISE | канал | text |
| 1 | 120 | TEXT_SERVICE | канал | text |
| 1 | 130 | TEXT_COURSE | канал | text |
| 2 | 1/2 | LIKE / UNLIKE | нет | externalTarget |
| 3 | 10/11 | CLOSE_FRIEND / UNCLOSE_FRIEND | C | externalTarget |
| 3 | 14/15 | FRIEND / UNFRIEND | C | externalTarget |
| 3 | 20/21 | CONTACT / UNCONTACT | C | externalTarget |
| 3 | 30/31 | FOLLOW / UNFOLLOW | C | externalTarget |
| 3 | 40/41 | SPOUSE / UNSPOUSE | C | externalTarget |
| 3 | 50/51 | PARENT / UNPARENT | C | externalTarget |
| 3 | 52/53 | CHILD / UNCHILD | C | externalTarget |
| 3 | 54/55 | SIBLING / UNSIBLING | C | externalTarget |
| 3 | 60/61 | KNOWN_PERSON / UNKNOWN_PERSON (legacy) | C | externalTarget |
| 3 | 70/71 | SHINE_CONFIRMED / SHINE_UNCONFIRMED | C | externalTarget |
| 3 | 74/75 | SHINE_SEEN / SHINE_UNSEEN | C | externalTarget |
| 3 | 80/81 | OFFICIAL_ACCOUNT_CONFIRMED / UNCONFIRMED | C | externalTarget |
| 4 | 1 | USER_PROFILE (USER_PARAM_TEXT_TEXT) | P | str16(key), str16(value) |
| 5 | 10 | STATUS_DONE_ONCE | нет | externalTarget, text |
| 5 | 20 | STATUS_LEARNED | нет | externalTarget, text |
| 5 | 30 | STATUS_SERVICE_PASSED | нет | externalTarget, text |
| 5 | 100 | STATUS_CONFIRMED | нет | externalTarget, text |
| 5 | 110 | STATUS_INTERESTED | нет | externalTarget, text |
| 5 | 120 | STATUS_STARTED | нет | externalTarget, text |
| 5 | 130 | STATUS_IN_STUDY | нет | externalTarget, text |
| 5 | 140 | STATUS_ABANDONED | нет | externalTarget, text |
| 5 | 150 | STATUS_COMPLETED | нет | externalTarget, text |

Все body, включая основной HEADER 1.0, имеют version=1. Экспериментальный HEADER 2.0 с короткой однобайтовой строкой лицензии не входит в активный runtime. Core с линией — 278 байт, без линии — 206. `T=2147483647`, `C=2147483646`, `P=2147483645`; канал — номер своего root (0 или CREATE_CHANNEL). Неизвестный type/subType/version может быть представлен raw ContentRecord, но не проходит семантический парсинг активного runtime.

## HEADER

```text
v1 = ASCII("SHiNE") || str8(login) || u8(accountType)
     || [str16(previousAccountsCsv) if accountType == 1]
     || str16(license) || initialBlockchainKey32
```

HEADER version=1 использует длину лицензии uint16 BE. Лицензия — произвольная UTF-8 строка 0–65535 байт; значение по умолчанию — строка двух лицензий с SHA-256 и Arweave ID, приведённая в [TECH](10_TECH_Blocks.md). Alternative=0, Primary=1, Organization=2, Bot=3, AI=4; список только для Primary (0–10 логинов). Полный набор правил: [TECH](10_TECH_Blocks.md). Не путать HEADER body version с версией контейнеров CORE/CONTENT.

## TECH_FORK body (экспериментальный)

```text
parentBlockchainKey[32]
i32 forkPointBlockNumber
forkPointBlockHash32[32]
i64 forkPointTimestampMs
i32 parentTipBlockNumber
parentTipBlockHash32[32]
i64 parentTipTimestampMs
i32 discardedBlocksCount
u8 reasonCode
str16 comment
```

Времена здесь в миллисекундах (в CORE — секунды); comment до 1024 UTF-8 байт. `discardedBlocksCount = parentTipBlockNumber - forkPointBlockNumber`; reasonCode 1/2/3/4. Подробно: [TECH](10_TECH_Blocks.md), [fork](18_KEY_ROTATION_AND_FORK_TARGETS.md).

## Дополнительные ограничения

- TEXT: POST/REPLY/RATING/REPOST/ENTRYPOINT/EXERCISE/SERVICE/COURSE не blank; EDIT_POST/EDIT_REPLY/CHANNEL_META допускают пустой текст. CHANNEL_DELETE требует ровно пустой. REPOST декодируется, но AddBlock/replay отклоняет его. EDIT_POST разрешён только на исходный POST, EDIT_REPLY только на исходный REPLY в собственной канонической истории.
- CREATE_CHANNEL: имя 4–32 символа для новой записи; старые 1–3 возможны при чтении/replay; description до 2048 байт. Канал 0 создаётся HEADER, его нельзя удалить новым блоком.
- USER_PROFILE: обе строки не blank, 1..65535 байт; новые `account_role`, `official`, `gender` отклоняются. Роль находится в HEADER.
- REACTION/CONNECTION/STATUS_ACTION: строгая форма target не доказывает существование цели. Для прямого подтверждения 70/80 дополнительно проверяются права. Для STATUS_ACTION тип найденного совпадающего target проверяется сервером, отсутствие совпадающего target не блокирует запись.
- Вложения/аватары — текстовые теги внутри body, а не отдельные типы блоков; новые публичные идентификаторы — PR/Base58. DM и Solana не используют эту таблицу.

Профильные документы: [каналы](01_Channel_Types_and_CreateChannel.md), [TEXT](11_TEXT_Blocks.md), [реакции](12_REACTION_Blocks.md), [связи](13_CONNECTION_Blocks.md), [профиль](14_USER_PROFILE_Blocks.md), [статусы](15_STATUS_ACTION_Blocks.md), [вложения](15_TEXT_Attachments.md), [мета канала](16_TEXT_Channel_Meta.md), [удаление канала](17_TEXT_Channel_Delete.md).

## Действующие связи и подтверждения

Действующими здесь считаются коды, для которых есть разбор и серверная обработка. Наличие кнопки в конкретном клиенте проверяется отдельно. В каждой паре первый код устанавливает связь, второй снимает её. Поля линии находятся только в Core. `externalTarget` содержит непустой логин (1–255 байт строгого UTF-8), ветку 1–999, номер и ненулевой хеш. Не добавляйте длину всего тела, порядковый номер линии или заполнение.

Подписка 30/31 адресуется корню канала. Код 70 подтверждает «сияние», 74 отмечает, что автор его видел, 80 подтверждает основной аккаунт. Это разные действия. Для установки личных связей 10, 14, 40, 50, 52, 54, 60 и для голосов 70, 80 сервер исключает пустую цель и самого автора и проверяет права по текущему состоянию аккаунтов. Отмена не повторяет эту проверку. Подпись сама по себе не доказывает право голосовать.

| Установка | Требования к автору и цели при записи |
| --- | --- |
| 10, 14, 60 | Оба аккаунта личные, тип 0 или 1. Коды 60/61 сохранены для совместимости. |
| 40, 50, 52, 54 | Оба аккаунта основные (1). |
| 70 | Автор основной и объявил «сияние». Цель типа 0, 1 или 2 тоже объявила «сияние». |
| 80 | Автор основной, цель основная или организация (1 или 2). |

При изменении состояния аккаунтов сервер пересчитывает применимость сохранённых связей. Отзыв не удаляет исходный блок.

У типа 5 допускается пустой комментарий. Подтип 100 проверяет тип цели, отдельной проверки на подтверждение собственного действия в validateStatusActionTarget нет. Если сервер нашёл блок по логину, ветке и номеру и подтвердил его хеш, он проверяет соответствие цели.

| Подтип 5 | Смысл в порядке кодов | Допустимая цель |
| --- | --- | --- |
| 10, 20 | Выполнено один раз, освоено | 1/110 |
| 30 | Услуга получена | 1/120 |
| 100 | Действие подтверждено | Любой подтип 5 |
| 110, 120, 130, 140, 150 | Интерес, начало, изучение, отказ, завершение | 1/130 |

При отсутствии совпадающего блока эта проверка пропускается. Поэтому принятый статус ещё не удостоверяет существование цели. Для правок 1/11 и 1/21 сервер требует найденный оригинал соответствующего типа в собственной канонической истории.

## Экспериментальные события и совместимость

- 1/100 ENTRYPOINT, 1/110 EXERCISE, 1/120 SERVICE и 1/130 COURSE разбираются как `text` на линии канала. Строка должна содержать хотя бы один непробельный символ. Сервер понимает эти коды, но они не входят в базовый сценарий клиента.
- 1/50 REPOST на линии канала имеет тело `externalTarget, text` с непустым комментарием. Парсер его читает, AddBlock возвращает `repost_disabled`.
- 0/0 версии тела 2 — прежний HEADER без типа аккаунта и списка прошлых логинов. Парсер поддерживает чтение, для новой записи нужна версия 1. В версии 1 начальный ключ ненулевой, прежние аккаунты не могут повторяться или совпадать с текущим.
- 0/2 TECH_FORK версии 1 на линии T разбирается классом ForkBody по раскладке выше.

Время внутри этого тела задано в миллисекундах. Номер вершины не меньше номера точки ветвления. Их разность равна discardedBlocksCount. Комментарий занимает до 1024 байт UTF-8. Причины 1–4 означают штатную ротацию, возможную компрометацию, подтверждённую компрометацию с откатом и восстановление соответственно.

## Резерв и предложения

0/3 TECH_FORK_END и парный переход с новым телом 0/2 относятся к предложению о ротации. Код 0/3 отсутствует в ContentBodyParser. Предложенное тело 0/2 несовместимо с указанным выше, хотя номер версии совпадает. Теги предложения не входят в действующую проверку. Неизвестные сочетания типа, подтипа и версии нельзя трактовать как валидные события или самостоятельно назначать им смысл.
