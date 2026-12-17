Протокол создания новой сессии
📌 Общие правила JSON-протокола

Любой запрос от клиента имеет формат:

{
"op": "OperationName",
"requestId": "some-id",
"payload": { ... }
}


Ответ от сервера:

{
"op": "OperationName",
"requestId": "some-id",
"status": 200,
"payload": { "ok": true, ... }
}


Ошибка:

{
"op": "OperationName",
"requestId": "some-id",
"status": 4xx/5xx,
"payload": {
"ok": false,
"code": "ERROR_CODE",
"message": "Описание ошибки"
}
}

1. Пользователь уже существует в актуальном PDA snapshot

Назначение: перед началом auth-flow сервер уже должен видеть пользователя
в актуальном `solana_user_pda_current`.

2. Шаг 1 — запрос временного пароля сессии
   AuthChallenge

Назначение: сервер выдаёт клиенту временный sessionPwd.
Он потом будет включён в подписываемую строку.

📤 Запрос клиента
{
"op": "AuthChallenge",
"requestId": "req-2",
"payload": {
"login": "anya4"
}
}

🖥 Действия сервера

Находит пользователя по login.

Генерирует sessionPwd — случайный 32-байтовый base64.

Сохраняет sessionPwd во временный in-memory storage, привязанный к loginId.

📥 Ответ
{
"op": "AuthChallenge",
"requestId": "req-2",
"status": 200,
"payload": {
"ok": true,
"sessionPwd": "BASE64_SESSION_PWD"
}
}

3. Шаг 2 — подтверждение подписью и создание сессии
   CreateAuthSession
   📌 Клиент подписывает строку:
   preimage = "AUTHORIFICATED:" + timeMs + sessionPwd


timeMs — timestamp клиента (UTC).

sessionPwd — строка с шага 1.

signatureB64 — Ed25519‐подпись preimage приватным ключом clientKey.

📤 Запрос клиента
{
"op": "CreateAuthSession",
"requestId": "req-3",
"payload": {
"storagePwd": "BASE64_32_BYTES",
"timeMs": 1765298068436,
"signatureB64": "BASE64_SIGNATURE"
}
}

🔍 Валидация сервера

Проверяет timeMs:

не старше 30 секунд (now - timeMs <= 30s);

не в сильном будущем (опционально).

Восстанавливает preimage.

Находит clientKey пользователя.

Проверяет Ed25519-подпись.

Создаёт sessionId — base64 от 32 байт.

Создаёт запись ActiveSession:

CREATE TABLE active_sessions (
sessionId TEXT PRIMARY KEY,
loginId INTEGER NOT NULL,
sessionPwd TEXT NOT NULL,
storagePwd TEXT NOT NULL,
sessionCreatedAtMs INTEGER NOT NULL,
lastAuthirificatedAtMs INTEGER NOT NULL,
pushEndpoint TEXT,
pushP256dhKey TEXT,
pushAuthKey TEXT
);

📥 Ответ сервера (успех)
{
"op": "CreateAuthSession",
"requestId": "req-3",
"status": 200,
"payload": {
"ok": true,
"sessionId": "BASE64_SESSION_ID"
}
}

📘 Итоговая схема создания сессии
PDA snapshot ready → AuthChallenge → CreateAuthSession → Session Created
