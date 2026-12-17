# API для разработчиков: параметры пользователя

Документ описывает операции для записи и чтения пользовательских параметров.

Текущие операции:

- `UpsertUserParam`
- `GetUserParam`
- `ListUserParams`

## 1. `UpsertUserParam`

### Запрос

```json
{
  "op": "UpsertUserParam",
  "requestId": "param-upsert-001",
  "payload": {
    "login": "alice",
    "param": "display_name",
    "time_ms": 1774700000123,
    "value": "Alice",
    "client_key": "BASE64_DEVICE_PUBLIC_KEY",
    "signature": "BASE64_SIGNATURE"
  }
}
```

### Успешный ответ

```json
{
  "op": "UpsertUserParam",
  "requestId": "param-upsert-001",
  "status": 200,
  "ok": true,
  "payload": {
  }
}
```

### Типовые ошибки

- `400 / BAD_FIELDS` — некорректные обязательные поля.
- `400 / account_type_immutable` — попытка записать `account_role` или `official`; тип задаётся только при регистрации.
- `422 / BAD_SIGNATURE` — подпись не прошла проверку.
- `501 / DB_ERROR` — ошибка БД.

---

## 2. `GetUserParam`

### Запрос

```json
{
  "op": "GetUserParam",
  "requestId": "param-get-001",
  "payload": {
    "login": "alice",
    "param": "display_name"
  }
}
```

### Успешный ответ

```json
{
  "op": "GetUserParam",
  "requestId": "param-get-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "alice",
    "param": "display_name",
    "time_ms": 1774700000123,
    "value": "Alice",
    "client_key": "BASE64_DEVICE_PUBLIC_KEY",
    "signature": "BASE64_SIGNATURE"
  }
}
```

Если параметр не найден, сервер возвращает `404` с пустым `payload`; отдельный прикладной код ошибки текущий handler не задаёт.

---

## 3. `ListUserParams`

### Запрос

```json
{
  "op": "ListUserParams",
  "requestId": "param-list-001",
  "payload": {
    "login": "alice"
  }
}
```

### Успешный ответ

```json
{
  "op": "ListUserParams",
  "requestId": "param-list-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "alice",
    "params": [
      {
        "login": "alice",
        "param": "display_name",
        "time_ms": 1774700000123,
        "value": "Alice",
        "client_key": "BASE64_DEVICE_PUBLIC_KEY",
        "signature": "BASE64_SIGNATURE"
      }
    ]
  }
}
```

## Примечание

Имена JSON-полей `time_ms` и `client_key` сейчас соответствуют Java-модели ответа/запроса и должны передаваться именно в таком виде.

Для HEADER 1.0 ответ `ListUserParams` дополнительно содержит `accountType` (0/1/2/3/4) и `previousAccounts` (массив логинов). Это производные поля подписанного HEADER, не редактируемые параметры профиля. При V1/V2 тип отсутствует или null: аккаунт не является Primary. Исторический `account_role`/`official` может присутствовать в старых данных, но не определяет статус. Список не меняет статус указанных аккаунтов.

Начиная с Server 1.16.43, `gender` отключён: новые записи отклоняются (`gender_disabled`), чтение через `GetUserParam` возвращает 404, `ListUserParams` не возвращает поле. Старые подписанные блоки сохраняются, но не восстанавливают активный параметр.

`accountType`: 0 Alternative, 1 Primary, 2 Organization, 3 Bot, 4 AI. Новая запись `shine` для Bot/AI и аккаунтов без известного HEADER отклоняется (`shine_declaration_not_allowed`).
