# API для разработчиков: Технические запросы

> В [Core/Data 1.0](../Blockchain/core-data-v1.md) GetServerInfo добавляет coreProtocol, GetUser добавляет requiresHeaderRecreation. AddBlock принимает новый контейнер Core/Data. Запись ротации ключей отключена.

Этот файл описывает технические WebSocket-запросы, которые нужны для служебной работы клиента с сервером. Часть операций доступна без авторизации, часть требует успешной авторизованной сессии.

Сейчас здесь восемь методов:

- `Ping` — keep-alive запрос для поддержания живого WebSocket-соединения;
- `GetServerInfo` — запрос базовой публичной информации о сервере для выбора узла в децентрализованной сети;
- `ListBlockchainHeads` — краткая сводка по всем локальным блокчейнам сервера для диагностики и тестового издателя;
- `SendSignal` — общий межсессионный технический сигнал в одну конкретную сессию или сразу во все активные сессии пользователя;
- `GetCallIceConfig` — выдача STUN/TURN конфигурации для звонков;
- `ClientErrorLog` — отправка клиентской ошибки в серверный лог;
- `ClientDebugLog` — отправка клиентского debug-события в серверный буфер;
- `CallDeliveryReport` — диагностический отчёт клиента о доставке/установке звонка.

Логика раздела такая:

- `Ping` нужен для регулярной проверки, что соединение всё ещё живо;
- `GetServerInfo` нужен до авторизации и до работы с данными, чтобы клиент понял, что сервер доступен, и показал пользователю краткую карточку этого узла.
- `ListBlockchainHeads` — read-only операция для диагностики и тестового издателя, не запускающая репликацию.
- `SendSignal` нужен для доверенных межсессионных команд одного пользователя. Первое практическое применение — `remote AddBlock via homeserver session`, но формат задуман как общий transport на вырост.

Ниже сначала описаны назначение методов, затем точные форматы запросов и ответов.

## 1. `Ping`

### Назначение

Служебный keep-alive запрос.

Клиент может отправлять его периодически, чтобы:

- поддерживать активное WebSocket-соединение;
- понимать, что сервер отвечает;
- при необходимости получать текущее серверное время.

### Запрос

```json
{
  "op": "Ping",
  "requestId": "ping-001",
  "payload": {
    "ts": 1774700000123
  }
}
```

Поле `ts` в запросе необязательно для логики сервера. Сервер его не валидирует и не использует для принятия решения.

### Успешный ответ

```json
{
  "op": "Ping",
  "requestId": "ping-001",
  "status": 200,
  "ok": true,
  "payload": {
    "ts": 1774700000456,
    "uiBuildHash": "build-hash-or-empty",
    "serverVersion": "1.16.49"
  }
}
```

### Специфические коды ошибок `Ping`

`uiBuildHash` сервер читает из настроенного UI index (или fallback-конфига), а `serverVersion` — из `server.version`; при недоступности/отсутствии значений строки пустые.

- У `Ping` нет специальных прикладных ошибок.
- Если произойдёт непредвиденная проблема, сервер вернёт общую ошибку из раздела `00`, обычно `500 / INTERNAL_ERROR`.

---

## 2. `GetServerInfo`

### Назначение

Запрос публичной информации о сервере.

Он нужен клиенту для выбора сервера в децентрализованной сети. По этому запросу клиент может:

- проверить, что сервер вообще доступен;
- показать URL и версию сервера;
- показать физический регион или адрес размещения;
- показать описание сервера;
- показать поле `origin` как комментарий о природе этого узла;
- показать дополнительную текстовую информацию.

Этот запрос доступен без авторизации.

### Источник данных

- `version` берётся из Gradle build и подставляется в `application.properties`;
- `aboutText` читается при каждом запросе из публичного файла `ABOUT.txt` в рабочем каталоге сервера (UTF-8, до 16 КиБ). Это многострочные сведения о владельце конкретного узла, одинаковые для всех языков; подписи интерфейса в файл не включаются. При отсутствии, пустом содержимом, превышении размера или некорректном UTF-8 возвращается пустая строка;
- остальные поля читаются из настроек сервера;
- если значение в конфиге не задано, сервер возвращает пустую строку.

### Запрос

```json
{
  "op": "GetServerInfo",
  "requestId": "srv-001",
  "payload": {}
}
```

Переданное старым клиентом поле `language` допускается, но не влияет на ответ.

### Успешный ответ

```json
{
  "op": "GetServerInfo",
  "requestId": "srv-001",
  "status": 200,
  "ok": true,
  "payload": {
    "url": "wss://node.example.org/ws",
    "version": "1.0",
    "physicalRegion": "Грузия, Тбилиси",
    "description": "Public community SHiNE node",
    "origin": "Community-operated node",
    "extraInfo": "IPv4 + IPv6",
    "testMode": true,
    "protocolNamespace": "test5511",
    "coreProtocol": "test5511-C",
    "solanaCluster": "devnet",
    "aboutText": "OpenMindSoft LLC (Georgia)"
  }
}
```

### Поля ответа

- `url` — публичный URL сервера.
- `version` — версия сервера из Gradle build.
- `physicalRegion` — физический регион или адрес размещения сервера.
- `description` — человекочитаемое описание сервера.
- `origin` — комментарий о том, какой это сервер.
- `extraInfo` — любая дополнительная информация о сервере.
- `testMode` — признак тестового сервера.
- `protocolNamespace` — основа тега `Protocol` для Core/Data: в тестовом режиме значение `blockchain.protocolNamespace` (по умолчанию `test5511`), в production всегда `SHiNE`.
- `coreProtocol` — значение `protocolNamespace` с суффиксом `-C`; клиент проверяет согласованность полей.
- Сертификаты бесплатной регистрации используют тег `App` со значением `protocolNamespace`. Отдельное поле `arweaveAppTag` сервер не возвращает.
- `solanaCluster` — производный кластер: `devnet` или `mainnet-beta`.
- `aboutText` — публичные сведения о владельце конкретного сервера для раздела «О приложении»; дополнительное поле, старые клиенты могут его игнорировать. Не включать секреты или приватные данные.

### Специфические коды ошибок `GetServerInfo`

- У `GetServerInfo` нет специальных прикладных ошибок при штатной работе.
- Если произойдёт непредвиденная проблема, сервер вернёт общую ошибку из раздела `00`, обычно `500 / INTERNAL_ERROR`.

---

## 3. `ListBlockchainHeads`

### Назначение

Запрос краткой сводки по всем локальным блокчейнам сервера.

Используется для диагностики и получения текущей вершины тестовым издателем. Не инициирует синхронизацию.

Этот запрос доступен без авторизации.

### Запрос

```json
{
  "op": "ListBlockchainHeads",
  "requestId": "heads-001",
  "payload": {}
}
```

### Успешный ответ

```json
{
  "op": "ListBlockchainHeads",
  "requestId": "heads-001",
  "status": 200,
  "ok": true,
  "payload": {
    "blockchains": [
      {
        "blockchainName": "alice_main",
        "lastBlockNumber": 124,
        "lastBlockHash": "aabbccdd00112233445566778899aabbccddeeff00112233445566778899aabb",
        "fileSizeBytes": 58720
      }
    ]
  }
}
```

### Поля ответа

- `blockchains` — массив текущих heads всех цепочек сервера.
- `blockchainName` — имя блокчейна.
- `lastBlockNumber` — последний номер блока в этой цепочке.
- `lastBlockHash` — последний хэш блока в HEX-формате `64` символа.
- `fileSizeBytes` — текущий размер файла блокчейна в байтах.

### Специфические коды ошибок `ListBlockchainHeads`

- У `ListBlockchainHeads` нет специальных прикладных ошибок при штатной работе.
- Если произойдёт непредвиденная проблема, сервер вернёт общую ошибку из раздела `00`, обычно `500 / INTERNAL_ERROR`.

---

## 4. Удалённый метод

`GetSyncUserProfile` удалён вместе с прямой репликацией блоков.

---

## 5. `SendSignal`

Доступно только после успешной авторизации.

### Назначение

Общий межсессионный технический сигнал.

Этот метод нужен для случаев, когда одна активная сессия пользователя должна быстро передать служебную команду другой сессии того же пользователя или сразу всем его активным сессиям.

Первый целевой сценарий:

- `remote AddBlock via homeserver session`
- межсессионная доставка звонковых `call_*` сигналов между устройствами пользователя

То есть телефон без локального `blockchain.key` может:

- подготовить только сырой payload операции без текущей вершины цепочки;
- подписать сам `SendSignal` своим `session key`;
- дополнительно подписать его `client key`, чтобы принимающая сессия могла проверить подпись клиента того же пользователя;
- отправить запрос в выбранную `homeserver`-сессию;
- получить от неё ответ после настоящего `AddBlock`, который homeserver соберёт и подпишет уже сама.

### Режимы доставки

- `targetMode = "single_session"` — доставка в одну конкретную `targetSessionId`.
- `targetMode = "all_sessions"` — доставка во все активные сессии указанного логина.

### Важное правило подписи

Сам `SendSignal` не подписывает поле `data` отдельной вложенной подписью. Вместо этого сервер проверяет подписи по общему preimage сигнала, в который входит:

- `fromLogin`
- `fromSessionId`
- `toLogin`
- `targetMode`
- `targetSessionId`
- `signalType`
- `signalRequestId`
- `timeMs`
- `sha256(data)`

Поддерживаются две подписи:

- `sessionSignatureB64` — обязательная подпись текущей авторизованной `session key`;
- `clientSignatureB64` — необязательная подпись `client key`.

Для сценария `remote AddBlock via homeserver` текущая договорённость такая:

- запрос должен идти только своему же логину;
- запрос должен быть подписан и `session key`, и `client key`;

Для звонковых сигналов `signalType = call_*` правило строже:

- `clientSignatureB64` обязателен;
- сервер отклоняет такой `SendSignal`, если `client key` подпись не передана;
- это правило действует и для `single_session`, и для `all_sessions`.

### Запрос в одну сессию

```json
{
  "op": "SendSignal",
  "requestId": "ws-req-001",
  "payload": {
    "toLogin": "alice",
    "targetMode": "single_session",
    "targetSessionId": "sess-hs-001",
    "signalType": "remote_addblock_request",
    "signalRequestId": "remote-addblock-001",
    "data": "{\"operation\":\"remote_addblock_request\",\"signalRequestId\":\"remote-addblock-001\",\"blockchainName\":\"alice_main\",\"blockBodyB64\":\"...\"}",
    "timeMs": 1774700000123,
    "sessionSignatureB64": "BASE64_64",
    "clientSignatureB64": "BASE64_64"
  }
}
```

### Успешный ответ

```json
{
  "op": "SendSignal",
  "requestId": "ws-req-001",
  "status": 200,
  "ok": true,
  "payload": {
    "deliveredCount": 1,
    "deliveredSessionIds": ["sess-hs-001"],
    "deliveredWsSessions": 1,
    "deliveredFcmSessions": 0,
    "deliveredWebPushSessions": 0
  }
}
```

Звонок доступен только пользователю с активной WebSocket-сессией. Если у адресата нет ни одной такой сессии, `SendSignal` возвращает `NO_TARGET_SESSIONS`; UI показывает «Абонент не в сети». Web-push не считается активной сессией и не доставляет `call_invite` автономно.

### Событие на принимающей стороне

```json
{
  "op": "IncomingSignal",
  "eventId": "evt-001",
  "payload": {
    "fromLogin": "alice",
    "fromSessionId": "sess-phone-001",
    "toLogin": "alice",
    "targetMode": "single_session",
    "targetSessionId": "sess-hs-001",
    "signalType": "remote_addblock_request",
    "signalRequestId": "remote-addblock-001",
    "data": "{\"operation\":\"remote_addblock_request\",\"signalRequestId\":\"remote-addblock-001\",\"blockchainName\":\"alice_main\",\"blockBodyB64\":\"...\"}",
    "timeMs": 1774700000123,
    "sessionSignatureB64": "BASE64_64",
    "clientSignatureB64": "BASE64_64",
    "dataSha256B64": "BASE64_32"
  }
}
```

### Специфика `remote AddBlock`

Для `remote_addblock_request` поле `data` теперь содержит:

- `blockchainName`
- `blockBodyB64`

Где `blockBodyB64` — это не финальный блок и не почти готовый preimage, а компактный бинарный контейнер:

- `msgType` (`u16`)
- `msgSubType` (`u16`)
- `msgVersion` (`u16`)
- `bodyBytes`

После этого homeserver сама:

- вызывает `GetUser(login)` и получает `serverLastGlobalNumber/serverLastGlobalHash`;
- вычисляет новый `blockNumber = last + 1`;
- подставляет актуальный `prevBlockHash`;
- ставит текущее время;
- досчитывает полный preimage;
- подписывает его своим `blockchain key`;
- и только потом делает настоящий `AddBlock`.

### Специфические коды ошибок `SendSignal`

- `422 / NOT_AUTHENTICATED` — требуется авторизация.
- `400 / BAD_FIELDS` — не хватает обязательных полей или нарушено правило `single_session/all_sessions`.
- `400 / BAD_TARGET_MODE` — передан неизвестный `targetMode`.
- `400 / TIME_SKEW` — `timeMs` отличается от серверного более чем на 30 секунд.
- `500 / NO_CLIENT_KEY` — для текущего пользователя не найден `client key`.
- `404 / USER_NOT_FOUND` — логин адресата не найден.
- `400 / BAD_DATA` — сервер не смог обработать `data`.
- `400 / BAD_SESSION_SIGNATURE` — некорректная подпись `session key`.
- `400 / CLIENT_SIGNATURE_REQUIRED` — для `call_*` сигнала не передана обязательная подпись `client key`.
- `400 / BAD_CLIENT_SIGNATURE` — некорректная подпись `client key`.
- `404 / SESSION_NOT_FOUND` — при `single_session` целевая сессия не найдена или не онлайн.
- `404 / NO_TARGET_SESSIONS` — при `all_sessions` у пользователя сейчас нет активных онлайн-сессий.
- `404 / DELIVERY_FAILED` — сервер не смог отправить событие ни в одну из целевых сессий.

---

## 6. `GetCallIceConfig`

Доступно только после успешной авторизации.

### Запрос

```json
{
  "op": "GetCallIceConfig",
  "requestId": "ice-001",
  "payload": {
  }
}
```

### Успешный ответ

```json
{
  "op": "GetCallIceConfig",
  "requestId": "ice-001",
  "status": 200,
  "ok": true,
  "payload": {
    "stunUrls": ["stun:stun.example.org:3478"],
    "turnUrls": ["turn:turn.example.org:3478?transport=udp"],
    "turnUsername": "user",
    "turnPassword": "password",
    "turnServers": [
      {
        "id": "primary",
        "urls": ["turn:turn.example.org:3478?transport=udp"],
        "username": "user",
        "password": "password"
      }
    ],
    "turnEnabled": true,
    "generatedAtMs": 1774700000123,
    "expiresAtMs": 1774700300123,
    "ttlSec": 300
  }
}
```

### Специфические коды ошибок `GetCallIceConfig`

- `422 / NOT_AUTHENTICATED` — требуется авторизация.

---

## 7. `ClientErrorLog`

### Запрос

```json
{
  "op": "ClientErrorLog",
  "requestId": "err-001",
  "payload": {
    "errorId": "err-optional-id",
    "clientVersion": "1.20.77",
    "kind": "global_error",
    "message": "TypeError: failed",
    "stack": "...",
    "sourceUrl": "https://shineup.me/app.js",
    "lineNumber": 10,
    "columnNumber": 20,
    "route": "#/channel-view/own-0",
    "href": "https://shineup.me/#/channel-view/own-0",
    "userAgent": "...",
    "clientTs": 1774700000123,
    "requestOp": "GetChannelMessages",
    "requestIdRef": "GetChannelMessages-123",
    "contextJson": "{\"screen\":\"channels\"}"
  }
}
```

### Успешный ответ

```json
{
  "op": "ClientErrorLog",
  "requestId": "err-001",
  "status": 200,
  "ok": true,
  "payload": {
    "serverTs": 1774700000456,
    "accepted": true
  }
}
```

### Специфические коды ошибок `ClientErrorLog`

- `message` обязателен; `errorId` и `clientVersion` необязательны. Все диагностические поля имеют ограничения длины, приведённые в обработчике.
- `400 / BAD_FIELDS` — `message` отсутствует/пуст или одно из полей превышает допустимую длину.
- При превышении rate limit сервер отвечает `200` с `accepted: false`; отчёт не попадает в лог.

---

## 8. `ClientDebugLog`

### Запрос

```json
{
  "op": "ClientDebugLog",
  "requestId": "dbg-001",
  "payload": {
    "runId": "ui-run-1",
    "level": "info",
    "message": "opened channels tab",
    "details": "{\"route\":\"#/channels\"}"
  }
}
```

### Успешный ответ

```json
{
  "op": "ClientDebugLog",
  "requestId": "dbg-001",
  "status": 200,
  "ok": true,
  "payload": {
    "accepted": true,
    "serverTs": 1774700000456
  }
}
```

### Специфические коды ошибок `ClientDebugLog`

- `400 / BAD_FIELDS` — поле `message` не заполнено.

---

## 9. `CallDeliveryReport`

### Запрос

```json
{
  "op": "CallDeliveryReport",
  "requestId": "call-report-001",
  "payload": {
    "type": "outgoing_failed",
    "value": "{\"reason\":\"ice_failed\",\"callId\":\"call-1\"}"
  }
}
```

### Успешный ответ

```json
{
  "op": "CallDeliveryReport",
  "requestId": "call-report-001",
  "status": 200,
  "ok": true,
  "payload": {
    "serverTs": 1774700000456,
    "accepted": true
  }
}
```

### Специфические коды ошибок `CallDeliveryReport`

- `400 / BAD_FIELDS` — поле `type` не заполнено.

---

## 10. Короткое резюме

- `Ping` нужен для keep-alive и проверки, что WebSocket-соединение живо.
- `GetServerInfo` нужен для выбора сервера в сети и показа публичной информации об узле.
- `SendSignal` нужен для доверенных межсессионных сигналов одного пользователя, включая `remote AddBlock via homeserver session`.
- `GetCallIceConfig` нужен для WebRTC-звонков и требует авторизации.
- `ClientErrorLog`, `ClientDebugLog`, `CallDeliveryReport` используются для диагностики клиента и звонков.

## GET `/api/files/user-server?login=<user@namespace>` (16.11.2026)

Публичный, read-only resolver файлового сервера пользователя. Работает на
access-сервере просмотрщика, без сессии; читает локальную синхронизированную
PostgreSQL-проекцию Solana через `UserAccessServersCurrentDAO.findPrimaryByUserLogin()`.
Отдельный Solana RPC на каждый просмотр вложения не выполняется.

Пример ответа 200:
```json
{"serverLogin":"node2@shine","serverUrl":"node2.example.net"}
```
404 — пользователь/маршрут не найдены; 400 — некорректный логин;
503 — база/справочник недоступны. Все ответы `Cache-Control: no-store`,
`Access-Control-Allow-Origin: *`; клиент хранит маршрут только в RAM.
DNS-имя `serverUrl` используется для построения
`https://files.<hostname>/<PR>` и `https://dm-files.<hostname>/<FileID>`.
Для нового типа R2 нет дополнительных полей в блокчейне.
