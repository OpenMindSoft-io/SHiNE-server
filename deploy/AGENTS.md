# AGENTS для deploy

## Главное

- Все вопросы деплоя SHiNE решать через эту папку `deploy/`.
- Скрипты лежат в `deploy/scripts/`.
- Новый production-инстанс `shineup.me` размещён на общем хосте с `t2.shineup.me`; старый production-хост снят с эксплуатации. Исторические инструкции для `server2.shineup.me` не считать описанием действующего сервера.
- Test/devnet серверы: `t1.shineup.me`, `t2.shineup.me`, `t3.shineup.me`.
- Отдельный общий тестовый сервер: `test.shineup.me`. На нём уже работают тестовые пользователи; не использовать его для очистки, пересоздания или экспериментального деплоя без отдельного подтверждения.
- TURN-серверы: `turn1.shineup.me`, `turn2.shineup.me`, `turn3.shineup.me`.
- В deploy-документах и скриптах использовать домены, а не IP.

## Production safety

- Любой deploy на `shineup.me` или `server2.shineup.me` выполнять только после отдельного явного подтверждения пользователя.
- Перед production deploy обязательно проверить, что свежий бэкап лежит в `../SHiNE-local/deploy/backup/archive/`.
- Production wrappers требуют наличие `../SHiNE-local/deploy/backup/archive/<date>/MANIFEST.txt`.
- Секреты, `.env`, JWK, TURN shared secrets и приватные ключи не коммитить.

## Скрипты и инструкции

- [Общая инструкция](README.md) описывает подготовку сервера и UI. Скрипт deploy_server.sh предназначен только для тестового режима.
- В этом workspace инструкции отдельных узлов и их скрипты перенесены в `../SHiNE-local/docs/deploy/` относительно корня проекта. Перед работой с конкретным узлом читать локальный AGENTS.md из этой папки. Все требования подтверждения и резервного копирования сохраняются.
- Не путать `server2.shineup.me` и `t2.shineup.me`.
- Инструкции резервного копирования находятся в `../SHiNE-local/deploy/backup/README.md`.

## Gradle

- Gradle deploy-задачи удалены.
- Для сборки jar общий server deploy script вызывает `./gradlew shadowJar`.
- Для локального запуска можно использовать `./gradlew startLocal`.
