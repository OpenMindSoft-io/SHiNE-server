# Синхронизация blockchain между SHiNE-серверами

> Для обеих сетей действует [новая редакция Core/Data](core-data-v1.md). Описания предыдущего транспорта и примеры App для блоков ниже относятся к старой эпохе.

Прямая репликация пользовательских блоков между серверами удалена 2026-11-27. Параметры `blockchain.sync.enabled` и `sync.importUserProfileFromPartner.enabled` больше не используются. Список `sync_servers` не нужен; существующая таблица в старой БД не удаляется автоматически. Общий ServerConnectionPool и межсерверная доставка DM остаются, адреса берутся из актуальных access-server routes.

## Действующая модель

PostgreSQL хранит полные пары CORE/CONTENT в `blocks.block_bytes`; `blockchain_state` содержит вершину. Публикация и восстановление выполняются через Arweave/Turbo (`arweave.blocks.publish.enabled`, `arweave.blocks.sync.enabled`). Хеш цепочки — SHA-256 бинарного CORE. Подробности: [актуальный протокол](01_Common_Block_Format.md).

`ListBlockchainHeads` сохранён как read-only техническая операция для диагностики. Тестовый публикатор удалён. `GetSyncUserProfile` удалён. Синхронизация Solana, обработка форков и доставка личных сообщений не меняются.
