# Глобальная цепочка и логические линии

> Для обеих сетей действует [новая редакция Core/Data](core-data-v1.md). Описания предыдущего транспорта и примеры App для блоков ниже относятся к старой эпохе.

У пользователя одна логическая глобальная история с последовательными `blockNumber` и подписанным `prevCoreHash32`. Физические fork определяют эпохи ключей; сохранённый префикс остаётся в исходном сегменте. См. [FORK](18_KEY_ROTATION_AND_FORK_TARGETS.md).

## Подписанные линии CORE

| Линия | lineCode | Корень | Тег l | Первый серверный индекс |
|---|---:|---|---|---:|
| Личные публичные публикации (stories) | 0 | HEADER №0 | 0 | 0 |
| Пользовательский канал | global blockNumber CREATE_CHANNEL | CREATE_CHANNEL | десятичный номер корня | 0 |
| PROFILE | 2147483645 | HEADER | P | 1 |
| CONNECTION | 2147483646 | HEADER | C | 1 |
| TECH | 2147483647 | HEADER | T | 1 |

CREATE_CHANNEL сам принадлежит TECH, одновременно служит корнем новой линии канала. HEADER не имеет line-полей. TEXT POST/EDIT_POST/REPOST/CHANNEL_META/CHANNEL_DELETE/ENTRYPOINT/EXERCISE/SERVICE/COURSE относятся к линии канала; REPLY/EDIT_REPLY/RATING, REACTION, STATUS_ACTION не имеют линии. TECH (кроме HEADER), CONNECTION и USER_PROFILE имеют обязательную системную линию.

В конце CORE находятся `[4] lineCode`, `[4] prevLineBlockNumber`, `[32] prevLineCoreHash32`. `prevLineBlockNumber` — глобальный номер предшественника, не локальный индекс. Сервер проверяет корень, номер и SHA-256 CORE актуального канонического хвоста. CONTENT не содержит этих полей.

## Производный порядковый номер

`this_line_number` / `thisLineNumber` не подписывается и вычисляется сервером по каноническому предшественнику: первый индекс из таблицы, далее предыдущий + 1. Полная проверенная история позволяет независимо вычислить этот индекс; по отдельной паре без истории проверить сообщённый сервером индекс невозможно.

В PostgreSQL внутренние системные `line_code=0` и `msg_type` могут оставаться прежними индексами; их нельзя использовать как signed lineCode. Для канала внутренний код соответствует номеру корня. Восстановление и fork пересчитывают производные индексы по канонической истории.

Код: `CoreRecord`, `ContentBodyParser`, `LineIndex`, `LineContinuity`, `Net_AddBlock_Handler`. См. [общий формат](01_Common_Block_Format.md).
