# API для разработчиков: индекс операций

> В [Core/Data 1.0](../Blockchain/core-data-v1.md) GetServerInfo добавляет coreProtocol, GetUser добавляет requiresHeaderRecreation. AddBlock принимает новый контейнер Core/Data. Запись ротации ключей отключена.

Этот файл фиксирует полный список публичных JSON/WebSocket операций, зарегистрированных в коде сервера, и ведёт к профильному описанию операций. Сводная навигация по API и отдельным HTTP endpoints находится в [каталоге API](README.md).

Источник истины на момент актуализации:

- `shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/JsonHandlerRegistry.java`.

Если операция есть в `HANDLERS` и `REQUEST_TYPES`, клиент может отправлять её как `op` в общем JSON-конверте из `00_Common_API_Format.md`.

## Актуальные операции

| Операция | Раздел документации | Кратко |
| --- | --- | --- |
| `GetNamespaces` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | список namespace для регистрации |
| `CheckRegistrationLogin` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | проверка полного логина |
| `CheckRegistrationEmail` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | проверка доступности email |
| `StartFreeRegistration` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | начало бесплатной регистрации с email-кодом |
| `ConfirmFreeRegistration` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | подтверждение кода и выпуск сертификата |
| `GetRegistrationStatus` | [`WS_REGISTRATION_API.md`](../registration/WS_REGISTRATION_API.md) | статус регистрации |
| `GetUser` | [`01_User_Registration_API.md`](01_User_Registration_API.md) | чтение/проверка пользователя + server-состояние его блокчейна |
| `SearchUsers` | [`01_User_Registration_API.md`](01_User_Registration_API.md) | поиск логинов и публичных имён пользователей |
| `SearchChannels` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | поиск публичных каналов по названию, slug и логину владельца |
| `ResolveLoginForAuth` | [`02_Authentication_API.md`](02_Authentication_API.md) | проверка login перед входом: LOCAL / REMOTE / NOT_FOUND / NO_ACCESS_SERVER + URL правильного access server |
| `AuthChallenge` | [`02_Authentication_API.md`](02_Authentication_API.md) | challenge для создания новой сессии |
| `CreateAuthSession` | [`02_Authentication_API.md`](02_Authentication_API.md) | создание новой авторизованной сессии |
| `SessionChallenge` | [`02_Authentication_API.md`](02_Authentication_API.md) | challenge для входа в существующую сессию |
| `SessionLogin` | [`02_Authentication_API.md`](02_Authentication_API.md) | вход в существующую сессию |
| `UpsertEspPairingSettings` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя настройки pairing; тот же обработчик, что `UpsertTrustedDeviceLoginSettings` |
| `StartEspPairing` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя начала pairing |
| `ListEspPairingRequests` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя списка заявок |
| `ApproveEspPairing` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя подтверждения |
| `RejectEspPairing` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя отклонения |
| `CancelEspPairing` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя отмены |
| `GetEspPairingStatus` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | альтернативное имя чтения статуса |
| `GetTrustedDeviceLoginSettings` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | чтение текущего режима входа через доверенное устройство |
| `UpsertTrustedDeviceLoginSettings` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | включение/обновление pairing-настроек доверенной сессией |
| `StartTrustedDeviceLogin` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | создание pairing-заявки для нового устройства |
| `ListTrustedDeviceLoginRequests` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | список активных pairing-заявок для доверенной сессии |
| `ApproveTrustedDeviceLogin` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | подтверждение pairing-заявки доверенной сессией |
| `RejectTrustedDeviceLogin` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | отклонение pairing-заявки доверенной сессией |
| `CancelTrustedDeviceLogin` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | отмена pairing-заявки со стороны нового ожидающего устройства |
| `GetTrustedDeviceLoginStatus` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | чтение статуса и результата pairing-заявки |
| `ListSessions` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | список активных сессий |
| `CloseActiveSession` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | закрытие активной сессии |
| `CloseOtherSessions` | [`03_Session_Management_API.md`](03_Session_Management_API.md) | закрыть все остальные сессии текущего пользователя |
| `AddBlock` | [`04_Add_Block_to_Blockchain_API.md`](04_Add_Block_to_Blockchain_API.md) | добавление пары CORE/CONTENT одним событием |
| `BlockPublication` | [`04_Add_Block_to_Blockchain_API.md`](04_Add_Block_to_Blockchain_API.md) | список ожидающих Turbo публикаций и сообщение клиента о попытке |
| `GetBlockchainBlock` | [`04_Add_Block_to_Blockchain_API.md`](04_Add_Block_to_Blockchain_API.md) | чтение одного события (контейнер двух DataItem) |
| `KeyRotationStart` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | начать смену ключей сразу в состоянии `COPYING_CHAIN` |
| `KeyRotationStatus` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | получить текущий этап и прогресс смены ключей |
| `KeyRotationAddBlock` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | добавить подписанный новым blockchain key candidate-блок будущего fork |
| `KeyRotationFinishChain` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | проверить полную публикацию candidate-chain и перевести её в `CHAIN_READY` |
| `KeyRotationRotatePda` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | зафиксировать отправленную Solana-ротацию PDA и ждать подтверждения sync |
| `KeyRotationContinue` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | зафиксировать wallet migration или завершить DM migration после серверной проверки |
| `KeyRotationAbort` | [`19_Key_Rotation_API.md`](19_Key_Rotation_API.md) | прервать ротацию до отправки Solana PDA-ротации |
| `GetMyBlockchain` | [`20_Get_My_Blockchain_API.md`](20_Get_My_Blockchain_API.md) | постранично читать текущую активную собственную цепочку для аудита и выбора fork point |
| `ServerHello` | [`16_Server_Connection_Pool_API.md`](16_Server_Connection_Pool_API.md) | объявление server-to-server соединения и возможностей peer без криптографической проверки |
| `Ping` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | keep-alive |
| `GetServerInfo` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | публичная информация о сервере, сведения о владельце конкретного узла из ABOUT.txt |
| `ListBlockchainHeads` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | список heads всех локальных блокчейнов |
| `SendSignal` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | общий межсессионный технический сигнал в одну или все сессии пользователя |
| `GetCallIceConfig` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | STUN/TURN конфигурация звонков |
| `ClientErrorLog` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | логирование клиентской ошибки |
| `ClientDebugLog` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | клиентский debug-лог |
| `CallDeliveryReport` | [`05_Technical_Requests_API.md`](05_Technical_Requests_API.md) | диагностика доставки/установки звонков |
| `ListSubscriptionsFeed` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | лента каналов/подписок |
| `GetChannelMessages` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | сообщения канала |
| `GetMessageThread` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | тред сообщения |
| `GetMessageLikes` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | списки пользователей, поставивших лайк сообщению |
| `GetSupportTotals` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | подтверждённые суммы поддержки канала и публикаций |
| `GetSupportStats` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | три кешированных счётчика поддержки Paid-пользователя в Stars |
| `GetSupportHistory` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | постраничная история финализированных донатов (Stars и SOL) |
| `GetPersonalDiary` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | виртуальный канал `Личный дневник` из STATUS_ACTION |
| `ListUserProfileChannels` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | публичные каналы профиля |
| `ListUserProfileRelations` | [`11_Connections_API.md`](11_Connections_API.md) | связи пользователя в профиле |
| `GetUserCounters` | [`17_User_Counters_API.md`](17_User_Counters_API.md) | счётчики пользователя |
| `GetChannelsCounters` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | счетчики разделов каналов |
| `SetChannelReadState` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | подписанный watermark чтения канала |
| `ListGroupChats200` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | список групповых чатов типа `200` |
| `GetGroupDialog` | [`06_Channels_Read_API.md`](06_Channels_Read_API.md) | сообщения группового чата типа `200` |
| `UpsertUserParam` | [`10_User_Params_API.md`](10_User_Params_API.md) | запись параметра пользователя (`gender` отключён) |
| `GetUserParam` | [`10_User_Params_API.md`](10_User_Params_API.md) | чтение одного параметра пользователя (`gender` → 404) |
| `ListUserParams` | [`10_User_Params_API.md`](10_User_Params_API.md) | список параметров пользователя (без `gender`) |
| `UpsertUserSetting` | [`13_User_Settings_API.md`](13_User_Settings_API.md) | запись пользовательской настройки |
| `DeleteUserSetting` | [`13_User_Settings_API.md`](13_User_Settings_API.md) | подписанное удаление настройки |
| `GetUserSetting` | [`13_User_Settings_API.md`](13_User_Settings_API.md) | чтение одной пользовательской настройки |
| `ListUserSettings` | [`13_User_Settings_API.md`](13_User_Settings_API.md) | список пользовательских настроек |
| `GetFriendsLists` | [`11_Connections_API.md`](11_Connections_API.md) | входящие/исходящие друзья |
| `ListContacts` | [`11_Connections_API.md`](11_Connections_API.md) | контакты текущего пользователя |
| `GetUserConnectionsGraph` | [`11_Connections_API.md`](11_Connections_API.md) | граф связей пользователя (без поля пола) |
| `AddCloseFriend` | [`11_Connections_API.md`](11_Connections_API.md) | добавить близкого друга |
| `GetNotifications` | [`15_Notifications_API.md`](15_Notifications_API.md) | ответы, связи, события и unread-watermark |
| `SetNotificationState` | [`15_Notifications_API.md`](15_Notifications_API.md) | подписанное состояние просмотра уведомлений |
| `UpsertPushToken` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | регистрация WebPush-токена |
| `SendTestWebPush` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | тестовая push-доставка |
| `SendMessagePair` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | отправка пары входящий/исходящий DM |
| `ReceiveIncomingMessage` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | внутренняя доставка входящего DM-блока на единственный сервер получателя |
| `DeleteMessage` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | tombstone одного личного сообщения у обеих сторон |
| `DeleteConversation` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | tombstone удаления истории переписки |
| `GetDirectMessages` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | постраничная загрузка истории личного диалога; опциональный фильтр `reencryptedBeforeMs` |
| `ReencryptDirectMessage` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | сохранить локальную перешифрованную type=1/2 копию без federation |
| `AckSessionDelivery` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | подтверждение доставки в сессию |
| `CallInviteBroadcast` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | broadcast приглашения к звонку |
| `CallSignalToSession` | [`12_Direct_Messages_Push_Calls_API.md`](12_Direct_Messages_Push_Calls_API.md) | сигнал звонка в конкретную сессию |

## Важные замечания

- UI отправляет полную подписанную пару только через `SendMessagePair`.
- `ReceiveIncomingMessage` вызывается сервером отправителя для доставки одной
  входящей копии на единственный access-сервер получателя.
- Межсерверные DM-операции пока доверяют `sourceServerLogin`; отдельная межсерверная авторизация запланирована позднее.
- `ServerHello` пока принимает заявленный `serverLogin` на доверии и не является криптографической аутентификацией.
- HTTP endpoints зашифрованных DM-файлов (`PUT/GET/HEAD/OPTIONS /dm-files/{fileId}`) не являются WebSocket `op` и описаны отдельно в `18_DM_File_Storage_API.md`.
- HTTP endpoints публичных content-addressed файлов (`PUT/GET/HEAD/OPTIONS /files/{sha256}`) также не являются WebSocket `op` и описаны отдельно в `21_Public_File_Storage_API.md`.
- Закомментированный `ListSubscribedChannels` не зарегистрирован и не входит в публичный API. Классы `Net_MarkChannelMessagesSeen_*` существуют в коде, но операция `MarkChannelMessagesSeen` не зарегистрирована в `JsonHandlerRegistry`, поэтому в публичный список API не входит.
- HTTP debug endpoints из `src/main/java/server/debug/` не входят в этот индекс WebSocket `op`; они описаны отдельно в `22_HTTP_Debug_API.md`.


## Регистрация

- `GetNamespaces` — список зарегистрированных namespace из Solana-синхронизации;
- `CheckRegistrationLogin` — отдельная проверка `login@namespace`;
- `CheckRegistrationEmail` — отдельная проверка email;
- `StartFreeRegistration` — запрос сертификата по трём публичным ключам;
- `ConfirmFreeRegistration` — подтверждение кода из письма и публикация сертификата;
- `GetRegistrationStatus` — статус и публичные поля сертификата для upgrade.

Точный JSON и ограничения: [контракт регистрации](../registration/WS_REGISTRATION_API.md).

### `GetRegistrationStatus`

Для существующего пользователя `payload.registrationStatus` имеет одно из **двух** значений:
`FREE_CERT` (бесплатная регистрация Arweave) или `PAID` (подтверждённая PDA Solana).
`PAID` применяется и к первоначально платным, и к ранее бесплатным пользователям;
`NOT_FOUND` остаётся техническим ответом для отсутствующего логина.
Поля сертификата для `FREE_CERT` и остальные поля ответа описаны в профильном контракте регистрации.

## Специальный WebSocket-регистратор (отдельный обработчик)

`RegistrarChallenge`, `RegistrarConnect`, `RegistrarSignRegistration`, `RegistrarSignResult` — [контракт аппаратного регистратора 1.1](23_External_Registrar_API.md). Это не обычные операции `JsonHandlerRegistry`; они обслуживаются в `RegistrarSocket`.
