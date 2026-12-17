# Регистрация

После регистрации первый HEADER записывается в Core/Data 1.0 операцией AddBlock. Сервер выдаёт бесплатный регистрационный DataItem с тегами `App=SHiNE` (production) или текущим `protocolNamespace` (test), `t=reg`, `Login=<ASCII lowercase полного логина>`. При будущем импорте допускаются четыре точных набора тегов в указанном порядке: `App,t,Login`; `App,t,Protocol`; `App,t,Protocol,Login`; `t,Protocol,Login`. Значение `Protocol` должно быть `SHiNE-Free-Registration-V1`, значение `t` — `reg`, а `App`, когда он есть, должен совпадать с текущим namespace. Тег `Login`, когда он есть, должен совпадать с логином внутри подписанных данных. Для всех вариантов проверяются обе подписи и текущий ключ регистратора namespace. Поиск регистраций в Arweave использует `t=reg`, поэтому находит и вариант без `App`. При переходе production v51 → v53 существующие сертификаты не перевыпускались и не удалялись; подробнее в [порядке миграции](../Blockchain/core-data-v1.md). Действующая модель создания и изменения Solana PDA 1.0 требует root-подпись; оплата транзакции — отдельная роль.

Точка входа для работы с текущей реализацией регистрации. Сервер генерирует случайный шестизначный код подтверждения и отправляет письмо через Resend. Успешный ответ отправки письма сам по себе не завершает регистрацию: дальше нужны подтверждение кода, публикация сертификата и проверенный импорт.

| Тема | Действующий документ | Код |
| --- | --- | --- |
| WS-операции | [индекс API](../API/09_Operations_Index.md), [контракт регистрации](WS_REGISTRATION_API.md) | `JsonHandlerRegistry.java`, `Net_Registration_Handler.java` |
| Email и подтверждение | [настройка и проверка Resend](RESEND_EMAIL_VERIFICATION.md) | `FreeRegistrationWorkflow.java`, `RegistrationEmailCode.java` |
| Конфигурация регистратора | [параметры](REGISTRAR_CONFIGURATION.md) | `FreeRegistrationApiBootstrap.java` |
| Аппаратный регистратор и статус | [специальный WS и HTTP API](../API/23_External_Registrar_API.md) | `ExternalRegistrar`, `RegistrarSocket`, `ServerStatusServlet` |
| Сертификат Arweave | [бинарный формат](../Протоколы/SHINE_FREE_REGISTRATION_CERTIFICATE_V1.md) | `FreeRegistrationCertificateV1.java` |
| Solana PDA | [namespace](../../shine-solana/shine/doc/formats/shine-namespace-pda-format-v1.md), [User PDA 1.0](../Solana/user_pda/README.md), [регистрация сервера](SERVER_PDA_SETUP.md) | `programs/shine_users/src/lib.rs` |
| UI регистрации | [три шага](REGISTRATION_UI_3_STEPS_2026-11-04.md) | `shine-UI/js/` |

[Локальные тесты регистрации](../../shine-solana/shine/tests/README.md) проверяют формат данных без обращения к сети.

## Согласие с лицензиями

После выбора типа аккаунта и предыдущих аккаунтов пользователь видит экран лицензирования публичных материалов. Он открывается до email-подтверждения или оплаты в обеих ветках регистрации. Нажатие «Принять и продолжить» сохраняет согласие только в текущем черновике и разрешает следующий шаг; прямой переход к email или оплате без него перенаправляет обратно к экрану лицензий. Новый черновик сбрасывает согласие. После завершения регистрации клиент подписывает HEADER 1.0 с идентификаторами английских текстов лицензий. Если публикация HEADER не удалась, регистрация уже созданного аккаунта остаётся действительной, а клиент повторит создание HEADER перед первым пользовательским блоком.
