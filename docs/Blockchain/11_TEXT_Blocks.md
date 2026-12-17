# TEXT блоки (`type=1`, `version=1`)

TEXT-тип хранит сообщения, материалы и редактирования. Line-поля для канальных подтипов находятся только в CORE. В описании ниже body означает исключительно байты CONTENT после его 7-байтного заголовка. Текст в CONTENT кодируется как u16 BE длина + UTF-8 (после target, если он предусмотрен).

## Подтипы

1. `subType=10` — `TEXT_POST`
   - пост в линии канала;
   - body: текст.

2. `subType=11` — `TEXT_EDIT_POST`
   - редактирование поста;
   - compact target (`toBlockGlobalNumber`, `toBlockHash32`) на оригинальный POST + новый текст.

3. `subType=20` — `TEXT_REPLY`
   - ответ на сообщение;
   - target (`toLogin`, `toForkNumber`, `toBlockGlobalNumber`, `toBlockHash32`) + текст.

4. `subType=21` — `TEXT_EDIT_REPLY`
   - редактирование ответа;
   - compact target (`toBlockGlobalNumber`, `toBlockHash32`) на исходный REPLY + новый текст.
   - допускается пустой `text` для логического удаления сообщения (без физического удаления блока).

5. `subType=30` — `TEXT_RATING`
   - target-based отзыв на конкретный блок;
   - содержит target (`toLogin`, `toForkNumber`, `toBlockGlobalNumber`, `toBlockHash32`) + текст отзыва;
   - не является сообщением линии канала.

6. `subType=50` — `TEXT_REPOST`
   - репост сообщения в линию канала;
   - содержит target на оригинальное сообщение + текст комментария;
   - на текущем этапе продуктовой логики репост не редактируется (версии не накапливаются);
   - временно отключён для записи через `AddBlock` до будущей реализации репостов.

7. `subType=90` — `TEXT_CHANNEL_META`
   - скрытый технический снимок профиля канала;
   - содержит текст с тегами `S:title`/`S:ava` и описанием;
   - не отображается как обычное сообщение ленты;
   - применяется сервером к текущему состоянию канала.

8. `subType=92` — `TEXT_CHANNEL_DELETE`
   - скрытый технический soft-delete канала;
   - содержит обязательный пустой `text`;
   - становится хвостом той же линии канала;
   - новый самостоятельный channel-пост автоматически делает канал активным снова; `CHANNEL_META` и `EDIT_POST` не оживляют канал.

9. `subType=100` — `TEXT_ENTRYPOINT`
   - входная страница канала;
   - line-based сообщение с тем же body, что у `TEXT_POST`;
   - не редактируется через `TEXT_EDIT_POST`: новая версия создаётся новым `TEXT_ENTRYPOINT`.

10. `subType=110` — `TEXT_EXERCISE`
   - line-based материал упражнения;
   - использует тот же body, что у `TEXT_POST`.

11. `subType=120` — `TEXT_SERVICE`
   - line-based материал услуги / процедуры;
   - использует тот же body, что у `TEXT_POST`.

12. `subType=130` — `TEXT_COURSE`
   - line-based материал курса;
   - использует тот же body, что у `TEXT_POST`.

Подробные спецификации: [16_TEXT_Channel_Meta.md](./16_TEXT_Channel_Meta.md) и [17_TEXT_Channel_Delete.md](./17_TEXT_Channel_Delete.md).


## Канонический target-формат TEXT

Внешние цели (`TEXT_REPLY`, `TEXT_RATING`, `TEXT_REPOST`) используют:

```text
[1]  toLoginLen (uint8)
[N]  toLogin UTF-8
[2]  toForkNumber (uint16, BigEndian)
[4]  toBlockGlobalNumber
[32] toBlockHash32
```

`toForkNumber`: строго `1..999` — fork, который видел автор действия. Поле информационное и **не входит в логическую идентичность цели**. Цель определяется только `toLogin + toBlockGlobalNumber + toBlockHash32`; несовпадение текущего fork само по себе не инвалидирует ссылку.

Собственные edit (`TEXT_EDIT_POST`, `TEXT_EDIT_REPLY`) используют компактный target:

```text
[4]  toBlockGlobalNumber
[32] toBlockHash32
```

Login/fork для edit не подписываются: edit может ссылаться только на собственный блок текущей цепочки.

## Правило для edit

`EDIT_POST` и `EDIT_REPLY` должны ссылаться на **оригинальный** блок, а не на предыдущий edit.

Важно:

- `TEXT_EDIT_POST` — технический edit для line-based сообщений канала;
- `TEXT_EDIT_REPLY` — технический edit для reply-сообщений;
- `TEXT_ENTRYPOINT` через `TEXT_EDIT_POST` не редактируется.

## Пустой text в edit

- Для `TEXT_EDIT_POST` и `TEXT_EDIT_REPLY` допустим `textLen=0`.
- Такой edit трактуется как логическое удаление содержимого сообщения.
- Для удаления отдельного сообщения используется именно edit-блок; отдельного `DELETE`-подтипа сообщения нет. `TEXT_CHANNEL_DELETE=92` относится только к soft-delete всего канала.

## Вложения в текстовых сообщениях

Для новых публичных вложений используется [S:att v3](15_TEXT_Attachments.md) с ID Arweave и одним или двумя хешами.

## Проверки текста и целей

Длина текста в байтах — 0..65535, с проверкой корректного UTF-8. POST, REPLY, RATING, REPOST и материал 100/110/120/130 требуют непустой и не blank текст. EDIT_POST, EDIT_REPLY и CHANNEL_META допускают пустое значение; CHANNEL_DELETE требует ровно пустое значение. Префикс вложения сам является текстом и может удовлетворять требованию непустого текста.

Внешняя цель кодируется как 1..255 байт непустого, не blank UTF-8 login, fork 1..999, неотрицательный int32 номера блока и ненулевой 32-байтный hash. EDIT использует неотрицательный int32 и ненулевой hash. Сервер требует, чтобы EDIT_POST ссылался именно на оригинальный TEXT_POST (10), EDIT_REPLY — на TEXT_REPLY (20), а цель существовала в канонической истории автора. Коды материалов 100/110/120/130 не являются допустимыми целями EDIT_POST в текущем обработчике. Для внешнего REPLY/RATING наличие цели не является обязательной общей проверкой AddBlock. REPOST декодируется, но отклоняется обработчиком, включая replay (`repost_disabled`).
