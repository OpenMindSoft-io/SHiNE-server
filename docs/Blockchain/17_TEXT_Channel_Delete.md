# TEXT_CHANNEL_DELETE: soft-delete канала

`TEXT_CHANNEL_DELETE` — технический `TEXT`-блок линии канала, который помечает канал удалённым без удаления его истории или адреса.

## Код подтипа

- `type = 1` (`TEXT`)
- `subType = 92` (`TEXT_CHANNEL_DELETE`)
- `version = 1`

## Body

Используется обычный line-based `TextLineBody` канала:

```text
[2]  textLen = 0
```

Поле `text` обязано быть пустым. Блок участвует в той же строгой линии канала, что `TEXT_POST`, `TEXT_EDIT_POST`, `TEXT_REPOST`, `TEXT_CHANNEL_META` и контентные типы. Поэтому после удаления именно `TEXT_CHANNEL_DELETE` является текущим хвостом линии.

CORE содержит lineCode (номер корня), ссылку на хвост и signed `l=<номер корня>`; CONTENT не содержит line-полей или поисковых тегов. Новая запись выполняется через `AddBlock`. Для линии 0 («Публикации пользователя») прямой AddBlock отклоняет удаление (`cannot_delete_publications`); исторический replay не использует этот запрет.

## Семантика состояния

После валидного `TEXT_CHANNEL_DELETE` канал имеет состояние `deleted`. Физически ничего не удаляется:

- root канала и slug сохраняются;
- все старые блоки и сообщения остаются читаемыми;
- старые/прямые ссылки продолжают открывать канал;
- подписки сохраняются;
- slug не освобождается для создания нового канала.

Канал автоматически возвращается в активное состояние при следующей новой самостоятельной публикации одного из типов:

- `TEXT_POST (10)`
- `TEXT_REPOST (50)` — предусмотрен проекцией, но AddBlock/replay сейчас отклоняют этот подтип
- `TEXT_ENTRYPOINT (100)`
- `TEXT_EXERCISE (110)`
- `TEXT_SERVICE (120)`
- `TEXT_COURSE (130)`

`TEXT_CHANNEL_META` и `TEXT_EDIT_POST` состояние удаления не снимают. Отдельного `CHANNEL_RESTORE` нет.

## SQL-проекция

`channel_names_state` хранит только производное текущее состояние:

```text
is_deleted BOOLEAN NOT NULL DEFAULT FALSE
deleted_at_ms BIGINT NOT NULL DEFAULT 0
deleted_block_number INTEGER
```

Для активного канала: `is_deleted=false`, `deleted_at_ms=0`, `deleted_block_number=NULL`.

Для удалённого: `is_deleted=true`, `deleted_at_ms` содержит timestamp delete-блока в миллисекундах, `deleted_block_number` — его глобальный номер.

Эти поля не являются источником истины: bootstrap/rebuild обязан детерминированно восстановить их из канонических blockchain-блоков. Это правило действует и для каналов, root которых создан в более раннем fork: логический владелец определяется по `login`, а физический `owner_bch_name` root сохраняется как часть selector канала.

## UI / counters

- обычные списки скрывают `deleted` каналы;
- профиль может запросить их через `includeDeleted=true`;
- сам канал остаётся доступен и помечается как удалённый;
- deleted-каналы не входят в обычные channel counters и общий unread;
- подписки при soft-delete не удаляются.
