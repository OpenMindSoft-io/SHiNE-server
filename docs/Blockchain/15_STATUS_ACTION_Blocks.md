# STATUS_ACTION блоки (`type=5`, `version=1`)

`STATUS_ACTION` хранит статусные действия пользователя по отношению к конкретному материалу.

## Подтипы

1. `subType=10` — `STATUS_DONE_ONCE`
   - выполнил упражнение один раз.

2. `subType=20` — `STATUS_LEARNED`
   - изучил упражнение / комплекс.

3. `subType=30` — `STATUS_SERVICE_PASSED`
   - прошёл услугу / процедуру.

4. `subType=100` — `STATUS_CONFIRMED`
   - подтвердил чужой status-блок.

5. `subType=110` — `STATUS_INTERESTED`
   - заинтересовался курсом.

6. `subType=120` — `STATUS_STARTED`
   - начал курс.

7. `subType=130` — `STATUS_IN_STUDY`
   - находится в процессе полноценного изучения курса.

8. `subType=140` — `STATUS_ABANDONED`
   - бросил курс.

9. `subType=150` — `STATUS_COMPLETED`
   - завершил курс.

## Формат body

Все `STATUS_ACTION` используют один и тот же бинарный body-формат:

```text
[1]  toLoginLen (uint8)
[N]  toLogin UTF-8
[2]  toForkNumber uint16 (BigEndian)
[4]  toBlockGlobalNumber
[32] toBlockHash32
[2]  textLenBytes (uint16)
[M]  text UTF-8
```

Где:

- `toLogin` — login владельца целевого блока;
- `toForkNumber` — историческая метка fork (`1..999`), не часть identity;
- `toBlockGlobalNumber` — номер целевого блока;
- `toBlockHash32` — хэш целевого блока;
- `text` — опциональное пояснение пользователя к статусу.

## Правила

- Каждый `STATUS_ACTION` всегда является target-based сообщением.
- `STATUS_ACTION` не является line-based сообщением канала.
- Текст может быть пустым: основной смысл задаётся самим `subType`.
- Базовые статусы пользователь ставит сам за себя.
- `STATUS_CONFIRMED` ставится другим человеком на конкретный status-блок.
- Допустимые target-типы:
  - `STATUS_DONE_ONCE` и `STATUS_LEARNED` только для `TEXT_EXERCISE`;
  - `STATUS_SERVICE_PASSED` только для `TEXT_SERVICE`;
  - `STATUS_INTERESTED`, `STATUS_STARTED`, `STATUS_IN_STUDY`, `STATUS_ABANDONED`, `STATUS_COMPLETED` только для `TEXT_COURSE`.

## Что не поддерживается

- Отдельного `EDIT` для `STATUS_ACTION` нет.
- Если нужно изменить смысл статуса, пишется новое статусное событие.

## Что фактически проверяет сервер

`validateStatusActionTarget` ищет физический блок по указанным `toLogin`, `toForkNumber` и номеру. Если блок отсутствует либо hash отличается, дополнительная проверка типа пропускается. Если совпадение найдено, проверяются перечисленные выше типы; для CONFIRMED требуется `msg_type=5`. Требование «другим человеком» описывает назначение функции, но отдельного запрета self-confirmation в этом методе нет. Декодер проверяет синтаксис target и текст (до 65535 UTF-8 байт); неизвестные коды отклоняются.
