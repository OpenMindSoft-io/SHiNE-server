# Блокчейн SHiNE 1.0

Действующий формат — [Core/Data 1.0](core-data-v1.md). Одно событие состоит из двух подписанных ANS-104 DataItem. Префикс Data хешируется без обратной ссылки. Хеш префикса Core (78 или 118 байт) подписывается ключом блокчейна и добавляется в Data. Итоговый Core занимает 206 или 278 байт. [Контрольные примеры](vectors/core-data-v1.b64).

Клиент передаёт пару через AddBlock с актуальной вершиной. Публикация идёт в порядке Data → Core. Другие серверы находят Core по Protocol и получают Data по ID. Сертификаты бесплатной регистрации обнаруживаются отдельно по t=reg. См. [регистрацию](../registration/README.md).

Ротация с двумя событиями остаётся проектом. Прежний сценарий TECH_FORK не реализует такой переход. В тестовом режиме запуск отключён.

## Материалы реализации и предыдущей редакции

Таблица ниже сохраняет ссылки для разработчиков. Старые описания CORE v2 / CONTENT v1, теги App для блоков и алгоритм подписи от ноября несовместимы с Core/Data 1.0. Наличие типа в декодере не означает, что он входит в публичную редакцию.

| Что нужно понять | Документ |
| --- | --- |
| Предыдущая редакция алгоритма записи | [Пошаговая спецификация записи](21_Block_Creation_and_Validation.md) |
| Реестр бинарных body всех типов | [Таблица форматов](22_Content_Body_Reference.md) |
| Предыдущий формат CORE/CONTENT | [Общий формат блока](01_Common_Block_Format.md) |
| Виды блоков и логические линии | [Индекс типов](00_Blockchain_Formats_and_Block_Types.md), [линии](02_Blockchain_Kinds_and_Lines.md) |
| TECH, TEXT, реакции, связи, профиль, статусы | [TECH](10_TECH_Blocks.md), [TEXT](11_TEXT_Blocks.md), [REACTION](12_REACTION_Blocks.md), [CONNECTION](13_CONNECTION_Blocks.md), [USER_PROFILE](14_USER_PROFILE_Blocks.md), [STATUS_ACTION](15_STATUS_ACTION_Blocks.md) |
| Каналы, метаданные и удаление | [Создание канала](01_Channel_Types_and_CreateChannel.md), [команды](02_Channel_Commands.md), [метаданные](16_TEXT_Channel_Meta.md), [soft-delete](17_TEXT_Channel_Delete.md) |
| Вложения в TEXT | [Формат вложений](15_TEXT_Attachments.md) |
| Публикация и импорт | [Arweave транспорт](17_ANS104_Arweave_Transport.md), [синхронизация серверов](sync-between-servers.md) |
| Ротация и fork | [Ротация ключей](18_KEY_ROTATION_AND_FORK_TARGETS.md), [логические цели](19_STAGE2_LOGICAL_TARGETS_AND_FORK_STORAGE.md) |
| История изменений | [CHANGELOG.md](CHANGELOG.md) |
