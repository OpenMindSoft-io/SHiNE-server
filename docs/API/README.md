# API сервера SHiNE

[Публичный HTML по HTTPS](Public_HTML.md) охватывает профили, связи, каналы и публикации.

Здесь собраны контракты WebSocket API и отдельных HTTP endpoints сервера. Общая архитектура и компоненты описаны в [карте документации](../README.md). Зарегистрированные имена WebSocket `op` перечислены в [индексе операций](09_Operations_Index.md); индекс сверяется с `JsonHandlerRegistry.java`.

## WebSocket: общий формат и индекс

- [Общий формат JSON-конверта](00_Common_API_Format.md)
- [Полный индекс операций и ссылки на контракты](09_Operations_Index.md)

## WebSocket: профильные контракты

| Тема | Документы |
| --- | --- |
| Регистрация, поиск и вход | [регистрация и поиск пользователей](01_User_Registration_API.md), [регистрация](../registration/WS_REGISTRATION_API.md), [аутентификация](02_Authentication_API.md), [сессии и pairing](03_Session_Management_API.md) |
| Блокчейн и ключи | [AddBlock и чтение блока](04_Add_Block_to_Blockchain_API.md), [собственная цепочка](20_Get_My_Blockchain_API.md), [ротация ключей](19_Key_Rotation_API.md) |
| Каналы и профиль | [чтение каналов, поиск, группы и поддержка](06_Channels_Read_API.md), [связи](11_Connections_API.md), [счётчики](17_User_Counters_API.md) |
| Личные сообщения и звонки | [DM, push и сигналы звонков](12_Direct_Messages_Push_Calls_API.md), [соединение серверов](16_Server_Connection_Pool_API.md) |
| Настройки и уведомления | [параметры пользователя](10_User_Params_API.md), [настройки пользователя](13_User_Settings_API.md), [уведомления](15_Notifications_API.md) |
| Системные операции | [технические операции](05_Technical_Requests_API.md) |

## HTTP endpoints

| Назначение | Документ | Статус по назначению |
| --- | --- | --- |
| Публичные файлы и подготовка загрузки в R2 | [публичное файловое хранилище](21_Public_File_Storage_API.md) | R2 — текущий поток; локальный SHA-256 маршрут — legacy |
| Зашифрованные DM-файлы | [хранилище файлов DM](18_DM_File_Storage_API.md) | R2 — текущий поток новых DM v3; локальный `/dm-files` — legacy |
| Поиск файлового сервера пользователя | [описание маршрута в техническом API](05_Technical_Requests_API.md#http-endpoints) | Используется UI для маршрутизации загрузок |
| Статус сервера и аппаратный регистратор | [регистратор 1.0](23_External_Registrar_API.md) | `/status`, `/api/status`, специальная роль WS |
| HTTP debug endpoints | [диагностика WebSocket](22_HTTP_Debug_API.md) | Внутренний диагностический интерфейс |
| Solana JSON-RPC gateway | `/solana-rpc` в `SHiNE-server/src/main/java/server/ws/WsServer.java` | Транспортный gateway; контракт Solana JSON-RPC задаёт upstream RPC |

HTTP endpoints не используют WS-конверт `op/requestId/payload`. Документы этого каталога описывают API последней версии сервера; профильные контракты сверяются с её реализацией. Устаревшие версии и миграционная история не задают текущий контракт.

При изменении `JsonHandlerRegistry` обновляйте профильное описание и [индекс операций](09_Operations_Index.md). После правки документации запустите `python3 scripts/check_docs.py` из корня репозитория.
