# BudgetSync

A private, on-device budget tracker for Android that reads your bank messages, so logging spending takes a tap instead of a spreadsheet.

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84)
![Version](https://img.shields.io/badge/version-1.27-blue)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)
![Data](https://img.shields.io/badge/data-stays%20on%20device-2E7D32)

## Overview

BudgetSync keeps your whole budget on your phone: entries, accounts, plans, categories and the dates each month covers. It needs no account, no cloud service and no spreadsheet. Home shows one number, what is left to spend across all your accounts, with a safe daily amount and a forecast of where the month is heading.

When you allow it, BudgetSync reads the SMS your bank sends and the payment notifications of supported apps, and turns each one into a card in To review: amount, place, account and a suggested category, ready to confirm with a swipe. Transfers between your own accounts, cash withdrawals and reversed transactions are recognised, so they never inflate your spending or income.

## Key features

- **Know what you can spend today.** Left to spend is the sum of your account balances, and BudgetSync spreads it over the days left in the month as a safe daily amount, with a forecast that warns you before a category goes over plan.
- **Your accounts, your way.** Start with "Main account" and "Cash", then rename, add, reorder or remove accounts. Tap the star to make any one the main account, drag to reorder, give each a usual category that its spending starts in, an icon, a colour, an emoji, a photo or its bank app's icon.
- **Bank messages become entries.** Spending, incoming transfers, salary and refunds from the senders you choose wait in To review with the merchant cleaned up and a category suggested from your history. Telda transfers, whose notifications leave the amount out, wait in To review with an "Amount needed" card.
- **Card numbers map to accounts.** The last digits in a message ("card ending 1234") can be linked to an account once, in Settings or when you first confirm a message, and every later message from that card lands in the right place.
- **Transfers stay out of your totals.** Money moved between your own accounts, including cash withdrawals and the two halves of a transfer seen in two different messages, is recorded once as a transfer.
- **Balances checked against the bank.** When a bank message states your available balance, BudgetSync compares it with its own figure and points out a possibly forgotten expense.
- **Plans and categories that fit you.** A clean default set of categories, any number of your own, a plan per category, emoji, drag-to-reorder, and OK / WATCH / OVER statuses.
- **Flexible months.** A month can start or end early, for example to follow a payday, without losing its name or statistics.
- **Quick to use.** Quick-add chips for what you repeat, a home-screen widget, launcher shortcuts, an evening reminder and optional category alerts.
- **Statistics at a glance.** Six months of spending and income, what stood out in each month (spent against planned, saved, anything over plan, the biggest expense) and where the money went, with the change from the month before. Search by shop, note or category and filter by type, period, account and category.
- **Weekly check-in.** From Statistics, look over the last seven days in one place: the bank messages (including any you dismissed), your cash spending and every account's balance. Fix what is wrong or add what is missing on the way.
- **Debts and split bills.** The Debts tab keeps who owes you and whom you owe: lend, borrow, record a repayment in full or in part, and see each person's history. Split a bill from Add expense: only your share counts as spending, and the rest goes into Debts whether you or a friend paid.
- **Looks the way you like.** Light, dark or system mode, eight colour themes, a custom theme and wallpaper colours on Android 12 and later.
- **Automatic updates.** BudgetSync checks GitHub Releases once a day (switch it off, or check by hand, in Settings, Updates), shows what is new and installs the new version over the old one after verifying it is signed with the same key. BaseCamp can still be used as the update source.
- **Try before you commit.** On a fresh install, "Try with sample data" fills the app with invented accounts, entries and budgets; clear it any time in Settings, Data and privacy, Sample data.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" alt="Left to spend, across accounts" width="200"><br><sub>Left to spend, across accounts</sub></td>
    <td align="center"><img src="docs/screenshots/to-review.png" alt="Bank messages to confirm" width="200"><br><sub>Bank messages to confirm</sub></td>
    <td align="center"><img src="docs/screenshots/categories.png" alt="Budgets by category" width="200"><br><sub>Budgets by category</sub></td>
    <td align="center"><img src="docs/screenshots/statistics.png" alt="Statistics" width="200"><br><sub>Statistics</sub></td>
  </tr>
</table>

Shown with the built-in sample data; every name and amount is invented.

## Download and install

Get the latest APK from the [Releases page](../../releases/latest).

BudgetSync needs **Android 8.0 (API 26) or later**.

1. On your phone, download `app-release.apk` from the latest release.
2. Open the file. If Android asks, allow your browser or file manager to install unknown apps (Settings, Apps, Special app access, Install unknown apps).
3. Tap Install, then Open.
4. A newer release installs over the old one and keeps your data, as long as both are signed with the same key. From then on the app offers new versions itself (Settings, Updates; the first time, Android asks you to allow BudgetSync to install apps).

## Getting started

1. Open BudgetSync. It starts with two accounts, "Main account" and "Cash", and a default set of categories.
2. Go to **Settings, Accounts** to rename your accounts or add more (for example one per bank card), star the main account, drag them into your order, and set a usual category for each if you like (for example Breakfast for a card you only use for breakfast).
3. Tap an account on Home to set its **opening balance** and the day it applies from. Left to spend becomes accurate from that point.
4. To read bank messages, open **Settings, Bank SMS and Telda**, allow SMS access, tick the senders that are your banks and pick the account each one belongs to.
5. If your bank or wallet sends app notifications instead, switch on reading them in the same section and allow Notification access when Android asks.
6. Review new items in **To review** on Home: swipe left to save a card as suggested, swipe right to dismiss it, or tap it to change the amount, category or account first. The first time a message mentions a card or account number, confirming it links that number to the chosen account.
7. Set a plan for each category from Home, then add the widget to your home screen if you want the daily amount at a glance.

### Moving from the earlier private build

If you used the earlier private Budget Tracker app (package `com.bido.budgetsync`), it can't be updated in place, because it is a separate app with its own signing key. You can still bring everything over:

1. In the old app, open **Settings** and tap **Back up for the new app**. Save the file somewhere you can find it (Downloads is fine).
2. Install this app.
3. Open **Settings, Data and privacy, Import from old version** and pick the file. Check the summary and tap Import. This replaces what is in the new app, keeps a copy of it on the phone first, and restarts the app.
4. Enter the BaseCamp pairing code again if you use BaseCamp. The code is not part of the backup.

Your entries, accounts, categories, plans, items in To review, settings and account photos come across. You can uninstall the old app once you have checked the numbers.

### Supported banks

The message reader understands the usual English and Arabic wording of Egyptian bank and wallet messages, including purchases, ATM withdrawals, InstaPay / IPN transfers sent and received, salary and deposits, refunds, reversals and available-balance lines. Formats tested with sample messages include:

- QNB (SMS)
- HSBC Egypt (SMS)
- Telda (app notifications)
- Other Egyptian banks that use similar English or Arabic wording

Amounts are shown in EGP. One-time codes and declined or failed payments are ignored.

## Privacy and permissions

Everything is stored on the phone in a local database. BudgetSync has no account, no analytics and no cloud backend, and Android backup of its data is turned off. Nothing leaves the phone unless you pair it with BaseCamp on your own network. The one other connection is the update check, a plain request to api.github.com (and the release download from GitHub) that sends no personal data, no budget data and no identifiers; switch it off in Settings, Updates.

| Permission | Why it is needed |
| --- | --- |
| `READ_SMS`, `RECEIVE_SMS` | Read new and recent messages from the bank senders you tick, to offer them in To review. Optional; other senders are ignored. |
| Notification access (`NotificationListenerService`) | Read payment notifications from supported wallet apps such as Telda. Optional; every other app's notifications are ignored. |
| `POST_NOTIFICATIONS` | The evening reminder, category alerts, balance-check notices and update notices. |
| `RECEIVE_BOOT_COMPLETED` | Set the evening reminder again after a restart or an app update. |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Find and talk to BaseCamp on your local network (mDNS discovery and signed requests). Only used once you pair with BaseCamp. |
| `REQUEST_INSTALL_PACKAGES` | Install an update you chose to download (from GitHub Releases, or from your own BaseCamp), after Android asks you. The download is refused unless it is BudgetSync signed with the same key. |
| Launcher app visibility (`<queries>`) | List installed apps so you can use a bank app's icon as an account's icon. |

The optional message log (Settings, Data and privacy, Message log) is off by default. When switched on, it keeps the messages read and what was made of them on the phone, with one-time-code digits masked, so you can export it and report a message the app misread.

## Works great with

- **BaseCamp**, a companion desktop app on the same local network. BudgetSync can send it a read-only copy of your budget (about 10 seconds after a change, when the app opens and every hour) and, if you choose it as the update source in Settings, Updates, receive app updates from it. Requests are signed with a pairing code shown in BaseCamp, and the code itself is never sent. The format is described in [docs/sync-contract-v2.md](docs/sync-contract-v2.md). Pair in Settings, BaseCamp sync.
- **Jarvis**, an Android assistant app. When both apps are signed with the same key, Jarvis can list your categories, accounts and recent entries, read a month summary and add an expense, through a content provider protected by the signature permission `app.budgetsync.permission.ASSISTANT` (authority `app.budgetsync.assistant`).

Both are optional. BudgetSync works fully on its own.

## Roadmap

- A currency setting for budgets outside Egypt
- Export and import of entries as CSV
- Backup and restore to a file
- More bank and wallet message formats
- Recurring entries for rent and subscriptions
- Arabic interface

## Build from source

Requirements: JDK 17 and the Android SDK (platform 35). Point Gradle at the SDK with `sdk.dir` in `local.properties` or the `ANDROID_HOME` environment variable.

```
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`.

The in-app updater looks at the GitHub repository `theofficialbido/BudgetTracker`. A fork can point it at its own releases with `./gradlew assembleRelease -PupdateRepo=owner/repo` (tags such as `v1.23`, with the APK attached to the release).

### Release signing

Release builds are signed with your own key when these four values are set, as environment variables or Gradle properties (for example in `~/.gradle/gradle.properties`):

| Name | Value |
| --- | --- |
| `RELEASE_STORE_FILE` | Path to the keystore (`.jks` or `.keystore`) |
| `RELEASE_STORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias |
| `RELEASE_KEY_PASSWORD` | Key password |

Without them, the release build falls back to the local debug key, which is fine for trying the app but not for publishing. Keep your keystore and its passwords out of the repository; `.gitignore` already excludes keystores, APKs and `signing.env`.

To serve builds through BaseCamp, `./gradlew publishUpdate` builds the release APK and copies it with a `version.json` to BaseCamp's update folder on Windows.

### Tech stack

Kotlin, Jetpack Compose with Material 3, Room, WorkManager, Android App Widgets, NotificationListenerService, mDNS (NsdManager) and HMAC-SHA256 request signing.

## Support

Found a bug or a bank message that is read wrongly? Open an issue on GitHub. For a misread message, include the text with personal details (names, card and account numbers, balances) replaced.
