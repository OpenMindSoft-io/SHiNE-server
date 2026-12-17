# REACTION блоки (`type=2`, `version=1`)

## Подтипы

1. `subType=1` — `REACTION_LIKE`
   - лайк на целевой блок;
   - хранит target: `toLogin`, `toForkNumber`, `toBlockGlobalNumber`, `toBlockHash32`.
2. `subType=2` — `REACTION_UNLIKE`
   - снятие лайка с целевого блока;
   - хранит target: `toLogin`, `toForkNumber`, `toBlockGlobalNumber`, `toBlockHash32`.

## Назначение

- реакция на текстовые сообщения (и потенциально другие target-блоки, если это разрешено бизнес-логикой).


## Формат target

```text
[1]  toLoginLen (uint8)
[N]  toLogin UTF-8
[2]  toForkNumber (uint16, BigEndian)
[4]  toBlockGlobalNumber
[32] toBlockHash32
```

`toForkNumber` — только историческая метка и всегда находится в диапазоне `1..999`. Логическая идентичность реакции: `toLogin + toBlockGlobalNumber + toBlockHash32`. При fork номер fork может измениться; если number+hash сохранены в новой ветке, LIKE/UNLIKE продолжает указывать на тот же логический блок.

REACTION не содержит линию: Core 206 байт, `l` отсутствует. `ReactionBody` проверяет структуру, ненулевой hash и коды 1/2. Наличие цели не является условием общего AddBlock: LIKE может прийти до публикации целевого блока. Публичный основной счётчик учитывает Primary, отдельные производные счётчики могут содержать все категории. См. [логические цели](19_STAGE2_LOGICAL_TARGETS_AND_FORK_STORAGE.md).
