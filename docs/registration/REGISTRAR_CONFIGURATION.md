# Регистратор SHiNE — local / external

Модуль выдаёт полный signed ANS-104 DataItem 1.0; workflow публикует его через Turbo и импортирует. Внешний режим описан в [API регистратора](../API/23_External_Registrar_API.md).

## Конфигурация

- `freeRegistration.enabled=false` по умолчанию. Для включения обязательно одновременно задать `freeRegistration.namespace=<namespace>`: это единственный type-2 namespace, в котором данный сервер выдаёт бесплатные аккаунты. Если namespace не задан или `enabled=false`, сервер публикует только платные namespace и не показывает в UI вариант бесплатной регистрации.
- При включении сервер до начала работы сверяет type 2, `default_server_login` и существование корректного `registrar_pubkey`. В режиме local дополнительно проверяется seed, в external — владение ключом при WS-авторизации. При несовпадении запуск прекращается; чужой namespace нельзя случайно обслужить.
- Только для local: `freeRegistration.registrarSeedFile` — абсолютный путь к файлу вне Git, внутри одна Base64-строка **32-byte Ed25519 seed**. Пример имени `/var/lib/shine/secrets/registrar-seed.b64`; не создавать файл с тестовым ключом внутри репозитория.
- `LocalRegistrarSigner.fromConfig(AppConfig)` проверяет enabled и наличие пути, не печатает секрет или bytes в лог.
- Публичный ключ signer должен совпадать с `shine_namespace_current.registrar_pubkey` (из on-chain namespace), иначе `FreeRegistrationIssuer.issue` отказывает.
- При включённой бесплатной регистрации обязательно задать `RESEND_API_KEY` в окружении процесса (или `freeRegistration.email.apiKey` в защищённом внешнем конфиге). Настройки: `freeRegistration.email.allowTestCode=false` — временный обход `777777`, `freeRegistration.email.allowReuse=false` — запрет повторного использования одного email, `freeRegistration.email.from=SHiNE <noreply@shineup.me>` — отправитель. `allowReuse=true` допустим только в закрытом тестовом окружении: при этом один email может завершить несколько регистраций. Тестовый обход включать исключительно в закрытом тестовом окружении. 6-значный код отправляется на email через Resend и проверяется до выдачи сертификата. Подробности: [RESEND_EMAIL_VERIFICATION.md](RESEND_EMAIL_VERIFICATION.md). Регистрация окончательно не активируется до Turbo ACK и проверенного импорта.

**Безопасность:** на реальном сервере ограничить права файла регистратором/пользователем Java-процесса (0600), не сохранять секрет в stdout, crash reports, Git, backup без шифрования. В production использовать `external`, а `local` оставлять только для разработки.

В `issue()` проверяются текущие известные login/email и namespace; эта проверка сама по себе не резервирует имя. Этап 8 обязан транзакционно повторить проверки и гарантировать уникальность с `UNIQUE` индексами БД.

## Внешний регистратор (production)

```properties
freeRegistration.enabled=true
freeRegistration.namespace=free
freeRegistration.signerMode=external
```

В режиме external seed-файл не читается, локальный fallback запрещён. Удалите старую настройку и секрет с сервера. Для обратной совместимости отсутствие `signerMode` означает `local`. Сервер запускается без подключённого ESP, если namespace настроен корректно. Бесплатная регистрация при попытке выдачи сертификата получает 503, пока ESP не авторизован; остальные функции работают. После изменения registrar_pubkey требуется перезапуск сервера. Прочие настройки email/Turbo прежние.

Скетч и инструкция: [ESP32 Registration Signer](../../ESP32/esp32/ESP32-S3-Touch-AMOLED-2.16/main-device/shine_registration_signer/README.md). Публичные `/status` и `/api/status` показывают агрегаты и состояние подключения. Для reverse proxy (подставить локальный порт Jetty) добавьте отдельный matcher:

```caddyfile
@shineStatus path /status /api/status
handle @shineStatus {
    reverse_proxy 127.0.0.1:7070
}
```

При выпуске сертификата V1 регистратор использует теги App, t и Login. Для авторизации регистратора сервер требует версию 1.1. Допустимые варианты импорта описаны в [правилах регистрации](README.md). Не удаляйте существующие записи БД или SD без отдельного плана миграции. Запускать production только после сборки и аппаратной приёмки.
