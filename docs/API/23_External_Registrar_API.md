# Аппаратный регистратор 1.1 и публичный статус сервера

Используется существующий `/ws` (production: WSS с проверкой CA и hostname). Операции регистратора обрабатываются непосредственно `RegistrarSocket` в `BlockchainWsEndpoint`, отдельно от `JsonHandlerRegistry`. Роль `AUTH_STATUS_REGISTRAR` изолирована от обычных пользовательских операций. Один активный регистратор на настроенный namespace; новый подключается после закрытия или истечения тайм-аута старого. Ожидание регистрации вынесено из общего WS-пула в отдельный ограниченный пул; ответы ESP обслуживаются независимо.

## Авторизация

1. ESP → `{"op":"RegistrarChallenge","requestId":"1","payload":{"namespace":"free"}}`.
2. Server → `status:200`, `payload:{nonce,expiresAtMs,serverLogin}`. Nonce — 32 случайных байта Base64URL без padding, живёт 30 секунд и связан с конкретным WS.
3. ESP подписывает UTF-8 строку `SHINE_REGISTRAR_CONNECT_V1_1:<serverLogin>:<namespace>:<timeMs>:<nonce>` и отправляет `RegistrarConnect` с `payload:{version:"1.1",namespace,timeMs,signatureB64}`. Подпись — стандартный Base64 Ed25519 64 байт; время — Unix ms, допустимое расхождение 60 секунд. Сервер сверяет актуальный `registrar_pubkey`, type=2 и `default_server_login` в синхронизированной Solana БД. Challenge одноразовый. При ошибке авторизации WS закрывается. Прошивка 1.0 не допускается: версия и домен подписываемого challenge изменены.
4. После `status:200` ESP отправляет стандартный `Ping` каждые 45 секунд, ожидает ответ 10 секунд. Сервер фиксирует активность, после 100 секунд без Ping закрывает WS. ESP переподключается автоматически. Никаких дополнительных heartbeat-операций.

## Выдача сертификата

Server → ESP:

```json
{"op":"RegistrarSignRegistration","requestId":"unique-request-id","payload":{"login":"Example@free","rootPublicKey":"base64-32","blockchainPublicKey":"base64-32","clientPublicKey":"base64-32","emailSha256":"base64-32"}}
```

Namespace извлекается из логина; отдельного поля нет. ESP не получает исходный email и не подписывает произвольные bytes. Ответ ESP → Server:

```json
{"op":"RegistrarSignResult","requestId":"unique-request-id","status":200,"payload":{"dataItemB64":"base64-of-signed-ANS-104"}}
```

В случае ошибки `payload:{}` и один из статусов 400 (формат), 403 (namespace), 409 (логин занят другим набором полей), 429 (10 новых сертификатов за последние 5 часов), 500 (SD/подпись), 503 (отключён, пауза, время). Сервер не отвечает на `RegistrarSignResult`. Только ответ от того же авторизованного WS с ожидающим requestId принимается. Сервер ждёт до 25 секунд, при disconnect завершает ожидание 503; поздний ответ игнорируется. Перед публикацией проверяются обе подписи, формат, все поля исходной заявки и действующий namespace. Повтор идентичного запроса возвращает сохранённый DataItem, не расходуя квоту. Данные разных заявок на один логин не переподписываются. Сертификат обязан содержать ровно `App`, `t=reg`, `Login` (lowercase полного логина); старые записи SD с `Protocol` при повторном запросе дают 409 и не переподписываются автоматически.

## Публичный HTTP

- `GET /status` — HTML, обновляет `/api/status` каждые 60 секунд.
- `GET /api/status` — JSON: `serverVersion`, `serverStatus`, `updatedAtMs`, `registered:{total,free,paid,namespaces:[{namespace,total,free,paid}]}`, `online:{users,sessions}`, `registrar:{mode,namespace,connected}`.

Агрегаты регистраций берутся из `user_identity_current` и `shine_namespace_current`, включая legacy аккаунты без namespace. `FREE_CERT` — бесплатные, `PAID` — платные (включая upgrade). Кэш DB 10 секунд. Онлайн — уникальные логины и sessionId открытых авторизованных WS конкретного сервера, без регистратора. `connected` означает авторизованный живой WS, не обещает готовность SD или доступную квоту. При отказе БД JSON HTTP 503. Не раскрываются IP, логины, идентификаторы сессий или ключи. Для доступа через reverse proxy нужно направить оба пути в Jetty.
