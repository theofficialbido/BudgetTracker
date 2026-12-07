# Budget sync, version 2 (phone → BaseCamp → assistant)

One-way: the phone is the only source of truth. It pushes its whole state; BaseCamp stores it and writes summaries;
an optional local MCP server reads what BaseCamp stored and answers an AI assistant. Nothing ever flows back to the phone except a receipt.

## Transport

`POST /api/budget/sync` on BaseCamp (same host/port/discovery as updates), body = the snapshot JSON below,
`Content-Type: application/json`, signed exactly like every other request (`RequestSigner`: HMAC-SHA256 over
method, path, time, nonce and sha256(body); headers `X-BC-Time`, `X-BC-Nonce`, `X-BC-Sig`; BaseCamp replies with
`X-BC-Proof`). Bodies up to 16 MB.

Reply `200 {"ok":true,"version":2,"receivedAt":<epoch ms>}`. Any non-2xx = not stored; the phone retries later.
A snapshot whose `version` is 1 keeps its old behaviour on BaseCamp (workbook path); version 2 never touches the workbook.

## Snapshot (version 2)

All money is a JSON number in the app's currency (EGP by default). Days are ISO `yyyy-MM-dd` strings (phone's local date). Times are epoch millis.

```json
{
  "version": 2,
  "device": "phone",
  "appVersion": "1.22",
  "appVersionCode": 123456,
  "generatedAt": 1796030869000,
  "today": "2026-11-30",
  "accounts": [
    { "name": "Main account", "hub": true,  "openingBalance": 10000, "openingDay": "2026-11-01", "balance": 7450.5 },
    { "name": "Savings",      "hub": false, "openingBalance": 0,     "openingDay": "2026-11-01", "balance": 1200 },
    { "name": "Sample Card",  "hub": false, "openingBalance": 0,     "openingDay": "2026-11-01", "balance": 300 },
    { "name": "Cash",         "hub": false, "openingBalance": 0,     "openingDay": "2026-11-01", "balance": 850 }
  ],
  "entries": [
    {
      "id": "uuid",
      "day": "2026-11-30",
      "kind": "EXPENSE",
      "category": "Dining out",
      "description": "Dinner",
      "place": "Sample Cafe",
      "amount": 320,
      "account": "Sample Card",
      "toAccount": null,
      "source": "TELDA",
      "createdAt": 1796030000000
    }
  ],
  "categories": [ { "name": "Dining out", "planned": 2000, "emoji": "🍕" } ],
  "closings":   [ { "month": "2026-10", "reset": false, "invested": 0, "splurged": 0 } ],
  "summary": {
    "month": "2026-11",
    "monthStart": "2026-11-01",
    "monthEnd": "2026-11-30",
    "leftToSpend": 2450,
    "carriedIn": 0,
    "received": 15000,
    "spent": 12850,
    "planned": 14000,
    "spentToday": 320,
    "safePerDay": 2450,
    "daysLeft": 1,
    "projectedSpend": 13100,
    "categories": [ { "name": "Dining out", "planned": 2000, "actual": 1850, "status": "WATCH" } ],
    "atRisk": [ { "name": "Dining out", "projected": 2300, "planned": 2000 } ]
  }
}
```

### Field rules

- `kind`: `EXPENSE`, `INCOME` or `TRANSFER`.
  - INCOME is what the app stores as category "Income".
  - TRANSFER moves money between two of the user's own accounts. It is never spending and never income.
- `account`:
  - For an expense, the account it was paid from.
  - For income, the account it arrived in.
  - For a transfer, the account it left.
  - `null` for old entries that predate accounts.
- `toAccount`: the account a transfer arrived in. It is `null` unless `kind` is TRANSFER.
- `place`: where the money was spent, or who it came from. Taken from the bank SMS or app notification (merchant or payer). It is `""` when unknown.
- `source`: `MANUAL`, `SMS`, `TELDA`, `QUICK_ADD`, `ASSISTANT` or `LEGACY`.
- `category` for a transfer is `"Transfer"`.
- `accounts`:
  - Lists the user's own accounts, in the order set in the app. The names are chosen by the user; a fresh install has "Main account" and "Cash".
  - Exactly one account is the main account (`hub: true`): the one that usually receives income and funds the others.
  - `balance` is the phone's own figure: `openingBalance` plus everything dated on or after `openingDay` that moved money in or out of that account.
  - Consumers must show this `balance` as given and never recompute it.
- `summary.leftToSpend` (from app 1.19) is the total of all `accounts` balances, not a monthly running balance. It can be negative, and it is only meaningful once opening balances are set (all `openingBalance` 0 means it is just what the entries moved). `received`, `spent`, `planned`, the categories and the forecast stay monthly.
- `summary.carriedIn` is deprecated and always 0 from 1.19 (nothing carries over any more). The field stays so older readers keep working. Do not use it.
- `closings` lists month-end decisions saved by older versions. They no longer affect any figure; treat them as history only.
- `summary` carries the phone's own numbers, so every reader quotes exactly what the app shows. `projectedSpend` is `null` during the first days of a month (the phone forecasts from day 5); readers must say "not available yet", never treat it as 0.
- `status` is one of `OK`, `WATCH` (≥ 80% of plan), `OVER` (≥ 100%) or `UNPLANNED`.
- Unknown fields must be ignored by readers, so the format can grow without raising `version`.

## Additions for mirroring the app on BaseCamp (phone app 1.20+, still `version: 2`)

All additive and optional: readers must treat each as absent when missing (older phones).

```json
{
  "accounts": [
    { "name": "Main account", "hub": true, "openingBalance": 6000, "openingDay": "2026-11-29", "balance": 5401,
      "look": { "kind": "app", "icon": "account_balance", "color": "purple", "emoji": "",
                "image": "<base64 PNG, square, 96x96, only for kind app|photo>" } }
  ],
  "categories": [ { "name": "Groceries", "planned": 3200, "emoji": "", "order": 0, "colorIndex": 2 } ],
  "theme": { "mode": "SYSTEM", "preset": "midnight", "accent": "#4F5BD5",
             "bannerStart": "#24306E", "bannerEnd": "#0B1026", "dynamicColor": false }
}
```

- `accounts[].look`: `kind` is `icon`, `emoji`, `app` or `photo`. `icon` and `color` are the stable ids from `AccountLooks` (icon ids such as `account_balance`, colour ids such as `purple`). `emoji` is set for `emoji`. `image` is set only for `app` or `photo`: the app icon or photo exactly as drawn on the phone, as a square 96×96 PNG in base64 (keep it under about 20 KB). A reader that can't use a kind falls back to `icon` + `color`.
- `categories[].order`: the user's drag order, starting at 0. The array itself is also sent in that order. `colorIndex` is the category's palette slot on the phone, so the colours match on both. `emoji` is the category's emoji, or empty.
- `theme`: the theme chosen on the phone. `preset` is one of `emerald`, `ocean`, `plum`, `sunset`, `graphite`, `forest`, `rose`, `midnight` or `custom`. The resolved `accent`, `bannerStart` and `bannerEnd` are always filled in as `#RRGGBB`, so a reader doesn't have to know the presets. With `dynamicColor` on, they are the colours the phone actually used.

## Where BaseCamp keeps it

`%LOCALAPPDATA%\BudgetSync\`:
- `snapshot.json`: the last snapshot, exactly as received. It is written atomically, through a temp file and a move.
- `sync-status.json`: `{"receivedAt": <ms>, "generatedAt": <ms>, "appVersion": "...", "version": 2}`.
- `briefs\budget.md` and `briefs\budget.json`: human- and program-readable summaries. They are rewritten on every sync and include the accounts and today's spending.

The MCP server reads `snapshot.json` and `sync-status.json` directly. It does not need BaseCamp to be running.
