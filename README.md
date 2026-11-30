# Budget Tracker

An Android expense and income tracker. Everything is stored on the phone: entries, accounts, plans, categories and which days each month covers. It needs no laptop and no spreadsheet to work.

BaseCamp, the Windows app that also serves the ToDo app, is used for two things: delivering new builds of this app (Settings, App updates) and receiving a read-only copy of the budget, so Claude can answer questions about it on the laptop. The copy goes one way only: the phone stays the single source of truth and BaseCamp only sends back a receipt. It is sent about 10 seconds after any change, when the app opens and every hour, whenever BaseCamp is reachable (switch: Settings, BaseCamp, Send my budget to BaseCamp; on by default). The format is `docs/sync-contract-v2.md`.

- `app/`: the Android app (Kotlin, Jetpack Compose, Room, WorkManager).

## What it does

- Log expenses and income in a couple of taps, with quick-add chips for what you repeat.
- Totals, statuses, daily allowance and forecast are worked out on the phone.
- Edit or delete any entry, add your own categories, change any category's name and emoji, set a plan per category, see where each category's money went, and browse past months.
- **Left to spend:** the total of your four accounts, the same figure as the four tiles under it added together (opening balance plus every entry from the opening day). It is not a monthly balance and nothing carries over from month to month, so there is no month-end decision. The daily allowance, the forecast, the widget, the Jarvis assistant and the BaseCamp copy all use this total. "0 in, 21 out" and the spent-against-planned bar stay monthly. History shows what the accounts held at the end of each month ("—" before the earliest opening day).
- **Month dates:** a month can start early (e.g. October from 25 September) or end early (October on the 27th, so November starts on the 28th). The month keeps its name and its statistics; only the days it covers change. Use the calendar button on Home.
- **Accounts:** QNB (the main account that funds the others), HSBC, Telda and Cash. Every entry says which account it was paid from or arrived in, and Home shows each balance (opening balance plus everything from its opening day; set both in Settings, Accounts, or by tapping an account). Moving money between your own accounts is a **transfer** ("QNB → HSBC"): it changes the two balances and is never counted as spending or income. Each account has an icon and colour you can change (tap its icon on the account screen, or Settings, Accounts), shown wherever the account appears.
- Bank SMS detection with a review screen and Telda notification reading (spending, plus incoming money such as IPN transfers, which is saved as income), a training log of the messages read that can be exported as a zip from Settings, a home-screen widget, launcher shortcuts, optional alerts and an evening reminder. Each SMS sender is tied to an account; a cash withdrawal from QNB is offered as a transfer to Cash, and money sent from QNB that arrives on HSBC or Telda becomes one transfer.
- **Reversals:** a bank SMS or Telda notification saying a transaction was reversed is never income. It takes the matching item out of To review, or asks whether to delete the matching saved expense.

## Moving off Budget.xlsx

Earlier versions kept a copy of `Budget.xlsx` through BaseCamp. From 1.13 the workbook is no longer used. On the first launch after updating, the app imports the last cached copy (entries, income, plans, extra categories and month decisions, which are kept but no longer used) into its own database, once, so history is kept. `Budget.xlsx` itself is never touched.

## Build

Needs JDK 17 and the Android SDK (platform 35). Set `sdk.dir` in `local.properties`.

```
gradlew :app:testDebugUnitTest
gradlew :app:assembleDebug
```

## Updating the phone app without losing data

Android installs a new APK over the old app, keeping all its data, only if the package name and signing key are the same and the build number is higher. Every build is signed with the debug keystore (`%USERPROFILE%\.android\debug.keystore`, keep a backup) and gets a build number from the clock, so each build is newer than the last.

1. Build and publish: `gradlew :app:publishUpdate` (copies the APK and `version.json` to `%LOCALAPPDATA%\BudgetSync\update`, where BaseCamp serves them).
2. On the phone, with BaseCamp reachable: Settings, App updates, Check for update, then Download and install. The first time, Android asks to allow installs from this app.

BaseCamp serves `GET /api/budget/app/version` and `GET /api/budget/app/apk`, and takes the budget copy at `POST /api/budget/sync`. The app also probes `GET /api/budget/state` to confirm an address is BaseCamp. Every request is signed with the pairing code (HMAC-SHA256 over method, path, time, a one-time nonce and the body; the code itself is never sent), and BaseCamp's reply carries a proof that it knows the code too. The signer is `app/src/main/kotlin/com/bido/budgetsync/data/RequestSigner.kt`, kept identical in BaseCamp and ToDo.

## Pairing (updates and the budget copy)

In BaseCamp, Settings shows the address, port and the pairing code. Enter the code in this app's Settings, under BaseCamp.
