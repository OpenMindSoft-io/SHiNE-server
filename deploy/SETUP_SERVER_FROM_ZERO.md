# Настройка SHiNE-сервера с нуля

Инструкция описывает базовую подготовку существующего Linux/VPS-хоста под SHiNE server + UI. Привязка должна идти к домену, а не к IP.

## 1. DNS

Создайте запись DNS для своего узла. В примерах тестовый сервер использует `dev.example.org`, рабочий — `example.org`. Замените их своими доменами.

После смены физического сервера достаточно обновить DNS.

## 2. Пользователь и пакеты

```bash
sudo apt update
sudo apt install -y openjdk-17-jre-headless rsync caddy
sudo useradd -m -s /bin/bash player || true
```

## 3. Каталоги

Production:

```bash
mkdir -p /home/player/SHiNE/shine-server/data
mkdir -p /home/player/SHiNE/shine-server/logs
mkdir -p /home/player/SHiNE/shine-ui
```

Test/devnet:

```bash
mkdir -p /home/player/dev/server/data
mkdir -p /home/player/dev/server/logs
mkdir -p /home/player/dev/UI
```

## 4. application.properties

Каждый сервер должен иметь локальный внешний конфиг в рабочей директории сервиса.

Production-значения храните в локальной конфигурации, не в публичном репозитории.
Ниже именно шаблон для нового контура, а не снимок текущего production.

Production пример:

```properties
server.port=7070
server.SHiNE.login=<SERVER_LOGIN>
db.url=jdbc:postgresql://127.0.0.1:5432/<APP_DB>
db.user=<APP_DB_USER>
db.password=CHANGE_ME
server.ui.indexPath=/home/player/SHiNE/shine-ui/index.html
server.info.url=https://<DOMAIN>
server.info.origin=production
server.testMode=false
```

Test/devnet пример:

```properties
server.port=7102
server.SHiNE.login=<SERVER_LOGIN>
db.url=jdbc:postgresql://127.0.0.1:5432/<APP_DB>
db.user=<APP_DB_USER>
db.password=CHANGE_ME
server.ui.indexPath=/home/player/dev/UI/index.html
server.info.url=https://dev.example.org
server.info.origin=devnet
server.testMode=true
solana.rpcUrl=https://devnet.helius-rpc.com/?api-key=YOUR_HELIUS_API_KEY
```

`YOUR_HELIUS_API_KEY` — только пример. Подставьте реальный ключ **в приватном** `application.properties` на сервере; в Git его не добавляйте. Не вставляйте URL с ключом в публичный UI (`shine-UI/js/deploy-config.js`).

При `server.testMode=true` используется devnet с пространством имён test5511 по умолчанию. При явном `false` используется mainnet-beta и SHiNE. См. [теги блоков и регистрации](../docs/Blockchain/core-data-v1.md). Устаревший `solana.cluster` в новой конфигурации не нужен. Для новой тестовой эпохи создайте отдельную чистую БД и направьте в неё также `solana.users.sync.databaseUrl`, если синхронизация Solana включена. При отсутствии отдельного devnet-регистратора установите `freeRegistration.enabled=false`.

Рекомендуемый образ PostgreSQL для новых контуров: `postgres:18`.
Для `postgres:18+` bind-mount нужно делать на `/var/lib/postgresql`, а не на старый путь `/var/lib/postgresql/data`.

Если указан `db.url` и в выбранной БД ещё нет таблицы `db_schema_version`,
сервер сам создаст runtime-схему PostgreSQL при первом старте.

## 5. Caddy

Минимальный site block:

```caddyfile
dev.example.org {
  encode zstd gzip

  @ws path /ws /ws/* /solana-rpc /api/*
  handle @ws {
    reverse_proxy 127.0.0.1:7102
  }

  # Зашифрованные вложения DM. Этот route должен идти в Java, а не в SPA.
  @dmfiles path /dm-files /dm-files/*
  handle @dmfiles {
    reverse_proxy 127.0.0.1:7102
  }

  @uiImmutable path_regexp uiImmutable \.(css|gif|ico|jpeg|jpg|js|json|mjs|png|svg|ttf|webmanifest|webp|woff|woff2)$
  handle @uiImmutable {
    root * /home/player/dev/UI
    header Cache-Control "public, max-age=31536000, immutable"
    file_server
  }

  handle {
    root * /home/player/dev/UI
    try_files {path} /index.html
    file_server
    header {
      Cache-Control "no-cache, must-revalidate"
      Pragma "no-cache"
    }
  }
}
```

Проверка:

```bash
sudo caddy validate --config /etc/caddy/Caddyfile
sudo systemctl restart caddy
curl -I https://dev.example.org
```

## 6. Первый deploy

Скрипты обновления предполагают, что на узле уже созданы рабочий каталог, внешний application.properties и конфигурация Caddy. Скрипт сервера устанавливает или заменяет службу systemd. Укажите её имя без суффикса .service. Для тестового узла задайте переменные окружения, подставив свои значения.

```bash
export REMOTE_HOST=player@dev.example.org
export TARGET_DOMAIN=dev.example.org
export REMOTE_SERVER_DIR=/home/player/dev/server
export REMOTE_SERVICE_NAME=shine-server
export SERVER_PORT=7102
export REMOTE_UI_DIR=/home/player/dev/UI
export EXPECTED_CADDY_SITE=dev.example.org
export DEPLOY_SERVER_LOGIN='your_server@shine'
export DEPLOY_SERVER_ADDRESS=dev.example.org
export DEPLOY_SOLANA_CLUSTER=devnet
export DEPLOY_SOLANA_ENDPOINT=https://dev.example.org/solana-rpc
bash deploy/scripts/deploy_server.sh
bash deploy/scripts/deploy_ui.sh
```

Скрипт сервера проверяет тестовый режим. Для рабочего узла используйте собственную процедуру обновления с проверкой свежей резервной копии и режима сервера.

## Необязательный R2 file relay

Для резервного скачивания настройте DNS `files-2.<domain>` и `dm-files-2.<domain>` и Caddy по [FILE_RELAY_CADDY.md](FILE_RELAY_CADDY.md). Прямой R2 и серверное API не меняются.
