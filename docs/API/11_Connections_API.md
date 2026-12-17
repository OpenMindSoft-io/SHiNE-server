# API для разработчиков: связи пользователей

Документ описывает операции чтения и записи пользовательских связей.

Текущие операции:

- `GetFriendsLists`
- `ListContacts`
- `GetUserConnectionsGraph`
- `AddCloseFriend`

## 1. `GetFriendsLists`

### Запрос

```json
{
  "op": "GetFriendsLists",
  "requestId": "friends-001",
  "payload": {
    "login": "alice"
  }
}
```

### Успешный ответ

```json
{
  "op": "GetFriendsLists",
  "requestId": "friends-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "Alice",
    "out_friends": ["Bob"],
    "in_friends": ["Kate"]
  }
}
```

---

## 2. `ListContacts`

`ListContacts` использует текущую авторизованную сессию. В payload нет дополнительных полей.

### Запрос

```json
{
  "op": "ListContacts",
  "requestId": "contacts-001",
  "payload": {
  }
}
```

### Успешный ответ

```json
{
  "op": "ListContacts",
  "requestId": "contacts-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "Alice",
    "dialogs": [
      {
        "peerLogin": "Bob",
        "relationFlag": "close_friend",
        "lastMessageBlobB64": "U0hpTkVfRE0B...",
        "lastMessageTimeMs": 1774700000123,
        "unreadCount": 2,
        "hasDialog": true
      },
      {
        "peerLogin": "Kate",
        "relationFlag": "contact",
        "lastMessageBlobB64": "",
        "lastMessageTimeMs": 0,
        "unreadCount": 0,
        "hasDialog": false
      },
      {
        "peerLogin": "Mira",
        "relationFlag": "none",
        "lastMessageBlobB64": "U0hpTkVfRE0B...",
        "lastMessageTimeMs": 1774700000555,
        "unreadCount": 1,
        "hasDialog": true
      }
    ]
  }
}
```

### Примечание

- `dialogs` это серверный inbox-проекционный список диалогов;
- `relationFlag` возвращается как `close_friend`, `contact` или `none`;
- если один и тот же человек есть и в `contact`, и в `close_friend`, в `dialogs` он приходит как `close_friend`.
- `lastMessageBlobB64` содержит полный signed DM block последнего контентного сообщения в base64;
- для чатов без сообщений поле `lastMessageBlobB64` пустое.

---

## 3. `GetUserConnectionsGraph`

### Запрос

```json
{
  "op": "GetUserConnectionsGraph",
  "requestId": "graph-001",
  "payload": {
    "login": "alice"
  }
}
```

### Успешный ответ

```json
{
  "op": "GetUserConnectionsGraph",
  "requestId": "graph-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "Alice",
    "outFriends": ["Bob"],
    "inFriends": ["Kate"],
    "outCloseFriends": [],
    "inCloseFriends": [],
    "outOfficialAccounts": [],
    "inOfficialAccounts": [],
    "outContacts": [],
    "inContacts": [],
    "outFollows": [],
    "inFollows": [],
    "outSpouses": [],
    "inSpouses": [],
    "outParents": [],
    "inParents": [],
    "outChildren": [],
    "inChildren": [],
    "outSiblings": [],
    "inSiblings": [],
    "outKnownPersons": [],
    "inKnownPersons": [],
    "outShineConfirmed": [],
    "inShineConfirmed": [],
    "outShineSeen": [],
    "inShineSeen": [],
    "parents": [],
    "children": [],
    "siblings": [],
    "spouses": [],
    "allUsers": [
      {
        "login": "Bob",
        "avatar": { "ar": "...", "pr": "..." },
        "relationType": "friend",
        "primaryConfirmed": false,
        "shineConfirmed": false,
        "primaryConfirmationsCount": 0,
        "shineConfirmationsCount": 0,
        "official": false,
        "shine": true,
        "officialLabel": "",
        "shineLabel": "shine",
        "avatar": { "ar": "..." }
      }
    ]
  }
}
```

`allUsers` содержит карточки с признаками `official` и `shine`, подписями `officialLabel` и `shineLabel`, аватаром `{ar, pr}`, эффективным `relationType` и флагами/счётчиками подтверждений. В ответе также есть отдельные массивы `outCloseFriends` и `inCloseFriends`.

---

## 4. `AddCloseFriend`

`AddCloseFriend` использует текущую авторизованную сессию как источник `login`.

### Запрос

```json
{
  "op": "AddCloseFriend",
  "requestId": "close-friend-001",
  "payload": {
    "toLogin": "bob"
  }
}
```

### Успешный ответ

```json
{
  "op": "AddCloseFriend",
  "requestId": "close-friend-001",
  "status": 200,
  "ok": true,
  "payload": {
    "login": "Alice",
    "toLogin": "Bob",
    "relation": "close_friend"
  }
}
```

---

## 5. Profile relation lists (v18)

### `ListUserProfileRelations`

Lightweight paged lists used by clickable counters in a user profile. Supported `listType` values:

- `friends`
- `close_friends`
- `primary_received`
- `primary_given`
- `shine_received`
- `shine_given`

Request:

```json
{
  "op": "ListUserProfileRelations",
  "requestId": "profile-rel-1",
  "payload": { "login": "Alice", "listType": "friends", "limit": 100, "offset": 0 }
}
```

Response payload contains `login`, `listType` and `users[]`. Each item contains a ready-to-render user card: `login`, `firstName`, `lastName`, `avatarAr`, `avatarPr`, `accountRole`, `shineStatus`, effective `relationType`, `primaryConfirmed`, `shineConfirmed`, plus received primary/shine confirmation counters.

Effective relation priority is `close_friend > friend > contact > none`. Effective `70/80` confirmations are filtered by current voting/status rules; raw blockchain connections are not deleted when temporarily ineffective.

### Voting rules

- New `80` requires a Primary actor and a distinct Primary or Organization target (canonical signed HEADER 1.0, `accountType=1` or `2` for target).
- New `70` requires distinct logins, a Primary actor with `shine=shining` (legacy `shine=yes` is normalized), and a target with `shine=shining`, with account type 0, 1 or 2. Turning shine off on either side temporarily removes the confirmation from effective counts; turning it back on restores qualification if the other conditions hold.
- Alternative, Organization, Bot, AI and missing HEADER do not qualify as confirmation senders. Friendship (10/14) requires two personal accounts; family (40/50/52/54) requires two Primary accounts. Invalid new connections return `personal_relation_not_allowed`. Self-confirmation does not qualify, regardless of letter case.
- Withdrawal (`81/71`) may remove historical declarations; it is not a new confirmation. Ordinary friendship/contact and reactions remain available to everyone.
- Archive import/replay preserves signed history without checking the current voting rights at import time. Effective graph lists, profile lists and counts all use `shine_can_confirm_primary(actor,target)` / `shine_can_confirm_shine(actor,target)`. Historical ineligible declarations remain in raw history but do not count. A change of the canonical projection or shine status may affect effective confirmations.
- The declared previous accounts do not change anyone's rights or counts. No personhood analyzer is implemented yet.

### `ListContacts` additions (v18)

Every dialog item now also carries `firstName`, `lastName`, `avatarAr`, `accountRole`, and `shineStatus`. `relationFlag` priority is now `close_friend > friend > contact > none`.

### Действующее кровное родство

`outParents/inParents`, `outChildren/inChildren`, `outSiblings/inSiblings` остаются списками отдельных подписанных заявлений между двумя Primary. Исторические заявления с другими типами сохраняются в блоках, но исключаются из активной проекции. В итоговых `parents`, `children`, `siblings` входят только согласованные пары: `outParents ∩ inChildren`, `outChildren ∩ inParents`, `outSiblings ∩ inSiblings` соответственно; противоречащие типы с любой стороны исключают пару. Сравнение логинов без учёта регистра. Одностороннее родство не образует действующей связи и не отменяет встречное заявление о дружбе. Поля и формат API не изменены; семантика трёх итоговых списков уточнена. Супруги (40/41) сохраняются для совместимости и не включаются в новое UI.
