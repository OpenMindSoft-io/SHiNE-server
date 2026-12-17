# Утилиты и автономные проверки

Команды запускаются из корня проекта.

| Файл | Назначение |
| --- | --- |
| `check_docs.py` | Проверяет локальные ссылки и индекс WebSocket-операций. Запуск после правок документации — `python3 scripts/check_docs.py`. |
| `local_spa_server.py` | Локальный HTTP-сервер интерфейса, используется задачами Gradle. |
| `version_ui_assets.py` | Добавляет версию ресурсам при подготовке UI для развёртывания. Работает с временной копией интерфейса. |
| `shine-ui-gateway.mjs` | Дополнительный локальный сервер UI с проксированием к серверу SHiNE. |
| `check_stars_pyth_rpc.mjs` | Проверяет чтение данных цен Pyth через указанный RPC Solana. Требует сети. |

## Проверки без сети

Для Java-проверок нужны JDK 17+ и Bouncy Castle. Если библиотека находится вне `/usr/share/java/bcprov.jar`, укажите путь к JAR в `BCPROV_JAR`. Для клиентских тестов нужен Node.js 22+.

```sh
bash scripts/tests/core-content-all.sh
bash scripts/tests/app-config-external.sh
bash scripts/tests/core-data-migration.sh
node scripts/tests/test-dm-r2-v3.mjs
node scripts/tests/test-r2-file-preparation.mjs
node scripts/tests/test-r2-upload-audit-schema.mjs
node --test shine-UI/tests/arweave-app-namespace.test.mjs SHiNE-viewer/tests/*.test.js
```

`core-content-all.sh` проверяет [векторы Core/Data 1.0](../docs/Blockchain/vectors/core-data-v1.b64) с тегами `SHiNE-C` и `SHiNE-D`. Он вызывает проверки кодеков, линий, регистрационных сертификатов, архива, клиента и документации. Тест миграции использует имитацию JDBC без соединения с PostgreSQL.
