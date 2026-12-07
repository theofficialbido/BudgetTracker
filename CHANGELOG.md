# Changelog

## 1.22

The balance check first built as 1.17 on the phone-only line, brought onto this line (1.17 here is the new look).

### Added
- **Balances checked against the bank:** when a QNB, HSBC or Telda message says what the account holds now ("Available balance EGP 4,000", "رصيدك الحالي 1,500 جنيه"), the app compares that figure with its own balance for that account. Items still waiting in To review count as already saved, since the bank's figure includes them, and a waiting message you already typed in by hand isn't counted twice.
  - **The bank says more:** the app raises that account's balance (its opening balance) to match, and a notification says by how much. Left to spend, being the accounts added up, goes up with it.
  - **The bank says less:** Home shows "Did you forget an expense?" (a compact line, like "27 to review", that opens To review) and To review gets a card for the missing amount, marked with a warning sign. Open it to save what it went on, like any other expense, or tap **Only fix the balance** (also in the card's ⋮ menu) to lower the balance without adding spending, with Undo. If later messages show more money, the card shrinks or goes away before any raise.
  - A missing-expense card is never saved in passing: swiping it left, "Confirm all" and a selection's Confirm leave it for you to decide. Swiping it right dismisses it. Like any other card, it is saved or fixed only once, however often it is tapped.
  - Only messages from the last 30 minutes are compared, each account once per message, newest first, so looking back through the inbox never changes a balance. Gaps under 1 EGP are ignored. Cash isn't checked.
- "3 bank messages detected, 1 missing expense" at the top of To review, and the Home count of messages to review leaves missing-expense cards out.

### Changed
- Database version 10: waiting items can store the balance the bank reported. Nothing existing changes, and an upgrade from 1.21 keeps all data.

## 1.21

Fixes from the training log exported on 7 Dec (60 messages from QNB, HSBC and Telda).

### Fixed
- **HSBC purchases read the right amount:** "06DEC26 CHILLOUT NEW CAPITAL Purchase from 012-345\*\*\*-678 EGP 295.00-" was read as 678 EGP (the end of the masked account number). The tail of a masked number is never an amount now, and the merchant is read from between the date and "Purchase".
- **A card confirmed twice is saved once.** A double tap, a swipe plus a tap, or the same card twice in one "Confirm all" could save two entries for one message (it happened with a Telda "Sent you EGP 100"). Only a card still waiting is saved.
- "ATM withdrawal of EGP 2,000" no longer gets "M withdrawal of EGP 2" as its merchant ("at" has to be a word of its own).
- Merchant names padded with spaces ("ALXB                  CA") are shown with single spaces.

### Changed
- **A new place starts on the account's usual category:** spending from QNB starts on Going out, from Telda on Breakfast and from HSBC on Moto, when the merchant has never been saved before. A place you saved before keeps the category you gave it. If the usual category doesn't exist (add Moto to use it), the card starts on Other as before.
- **Category suggestions recognise the same place across banks.** Telda shows "Kashier C Z Coff" and cuts names short ("Ben H Fo"), QNB sends "KASHIER\*C Z COFFEE" and "PAYMOB-\*Ben H for proj". The processor word is ignored and a name that starts like a known one (5 letters or more) gets its category. A processor written with a dash ("PAYMOB-\*") is dropped from the shown name too.
- Telda money sent to you with a note ("Sent you EGP 100 for "Spotify sub."") starts with the note as its description when no sender is named.
- Training log: moving money between Telda spaces ("Your transfer from Main Account to Zeit space was successful") is logged as not money; a failed withdrawal mentioning a wrong PIN is logged as failed rather than a one-time code. A message first logged as ignored and later picked up by a look back through the inbox now shows the new verdict and what was saved for it.

## 1.20

### Changed
- BaseCamp now receives your account looks (icon, colour, emoji, app icon or photo), your category order and your theme, so it can mirror the app. Changing any of them sends a fresh copy. Still sync contract version 2 with all new fields optional; see `docs/sync-contract-v2.md`.

## 1.19

### Changed
- **Left to spend is now the total of your accounts.** The big number on Home is QNB + HSBC + Telda + Cash, exactly the four balances under it added together, instead of a running balance for the month. Under the number a small line says "From your 4 accounts"; until you set a starting balance it says "From your accounts · set starting balances", so a small negative number is not mistaken for a real total. The widget, the daily allowance ("About X a day"), the forecast, Jarvis (`monthSummary` now also returns `leftToSpend`) and the copy sent to BaseCamp all use the same total.
- "0 in · 21 out · N days left", the spent against planned bar, the category statuses and the forecast of spending against plan are still per month and unchanged.
- **History:** a month's "left" is now what your accounts held at the end of that month (opening balances count from their opening day). Months that end before your earliest opening day show "—".
- `summary.carriedIn` in the BaseCamp copy is now always 0 (kept so older readers keep working), and `summary.leftToSpend` is the account total. See `docs/sync-contract-v2.md`.

### Removed
- **The month-end decision:** no more "carry it over" or "invest or treat yourself and start at 0" card on Home, and no more "Includes X carried over" or "Starts X in the red" line under the number. Decisions saved earlier are kept in the database but no longer change any figure.

## 1.18

### Added
- **Themes:** Settings, Appearance has a new section at the top.
  - **Mode:** System, Light or Dark. Light or Dark wins over the phone's own setting everywhere in the app, including the navigation bar's icons.
  - **Colour themes:** eight, shown as small preview cards (the banner's gradient, an accent dot and the name; the chosen one has a check mark): Emerald (the 1.17 look, unchanged and still the default), Ocean, Plum, Sunset, Graphite, Forest, Rose and Midnight (black surfaces in dark mode, for OLED screens). Each one colours the banner on every screen, buttons, selected chips, the + button and the History chart.
  - **Custom:** choose an accent from 16 colours or any hue on a slider, and let the banner follow it or pick its two colours yourself. The rest of the theme is worked out from the accent, and colours are adjusted where needed so text stays readable.
  - **Use my wallpaper colours** (Android 12 and later): the app takes its colours from the wallpaper, and the banner follows.
  - Changes show at once and are kept. Income green, the OVER coral and the WATCH amber stay the same in every theme so they always mean the same thing, and every theme keeps body text and text on the banner at least 4.5:1.
  - **The widget** uses the chosen theme's banner colours (a Custom theme uses the closest of the eight; wallpaper colours are not followed there).

### Changed
- **Settings reorganised** into short groups, in this order: Appearance, Accounts, Categories, Bank SMS and Telda, Reminders and alerts, Sync and updates, Data and privacy, About. Each row shows its current value under its name ("Dark · Ocean", "QNB EGYPT → QNB", "9pm"), and the whole row is the button or switch.
  - The details you rarely need open in a sheet from a row with an arrow: **Senders and accounts** (tick senders, pick each one's account, Refresh), **Connection** (find BaseCamp automatically, address, code, Save and test connection), **Training log** (keep it, Export, Clear) and **Custom colours**. The reminder time is chosen in a small dialog.
  - **Categories** points to Home, where categories are added, renamed and reordered; plans are set on each category's screen.
  - **About** shows the version and build. The banner under "Settings" shows the theme and version.


## 1.17

### Changed
- **A new look ("refined emerald"):** the same emerald and petrol colours, calmer. One clear type scale, even spacing, softer cards with rounder corners and a fine edge instead of a shadow, matching section headers and one icon style throughout. Works in the light and dark themes, with body text kept readable (at least 4.5:1).
- **Home banner:** the month name with two small buttons (Month dates, Settings), then "Left to spend" as the one big number, a slim bar of spent against planned with "21 / 5,600" beside it, and one quiet line "0 in · 21 out · 32 days left" instead of three tiles. A negative amount shows in a soft coral. History has moved to the "History" link beside Categories.
- **Accounts on Home:** four small tiles, each with the account's icon in its colour, its name and balance. Large balances are shortened ("12.3k") so they fit. Until any balance is set, "Set your starting balances" opens QNB to set it.
- **To review on Home** is one compact line ("27 to review") and the whole card opens the list. The update notice works the same way.
- The daily allowance card is shorter and calmer.
- **Cleaner merchant names on screen:** quick add chips and entry rows drop payment-processor prefixes and stop shouting, so "GEIDEA*DEUTSCH REST" reads "Deutsch Rest" (also KASHIER*, PAYMOB*, FAWRY* and other short all-capitals prefixes). Only the display changes: what was saved, the training log and SMS matching keep the original text.
- The list on Home leaves room at the bottom, so the + button no longer covers "Add category" or the last entry.
- The widget uses the new banner colours and shows a negative amount in the same soft coral.

### Added
- **Account icons and colours:** choose an icon (24 plain icons such as a bank, card, wallet, banknotes, piggy bank or phone) and a colour (10 that read well in both themes and never look like income green or the over coral) for each of QNB, HSBC, Telda and Cash. Open an account and tap its icon or the palette button, or use the palette button in Settings, Accounts. The sheet shows a live preview, and Save or Cancel. The choice shows everywhere the account does: Home, the account screen, entry rows, the account chips on Add, in the entry editor and in To review, Settings and transfers ("QNB → HSBC"). To start with, QNB is a purple bank, HSBC a crimson bank, Telda a teal card and Cash an amber wallet. No bank logos are used.

## 1.16

### Added
- **Accounts:** QNB, HSBC, Telda and Cash, always in that order. QNB is the main account that funds the others. Every entry now says which account it was paid from (or, for income, which account it arrived in): pick it with the chips on Add, in the entry editor and on each card in To review. Each kind starts on the account you used last time (Cash for spending and QNB for income the first time). Quick-add chips keep their account. Income rows show it, for example "Salary · QNB".
- **Balances:** Home shows the four balances just under the banner. Tap one to see its balance, change its opening balance and day, and list everything paid from or into it. Settings, Accounts sets the same. A balance is the opening balance plus every entry from the opening day on. Entries saved before this update have no account and move no balance.
- **Transfers:** Add has a third choice, Transfer, with From (QNB unless changed) and To. A transfer shows as "QNB → HSBC" in grey and is never counted as spending or income: totals, statuses, left to spend, the daily allowance, the forecast, quick add, History, the category screens and the widget all leave it out.
- **Bank SMS and accounts:** each sender you tick in Settings gets an account. Senders called QNB or HSBC get theirs straight away; choose the others. Telda notifications are always Telda.
  - A cash withdrawal from QNB waits in To review as a transfer from QNB to Cash, with "It's spending instead" if it was not.
  - Money sent from QNB and the same amount arriving on HSBC or Telda within 3 days, in either order, become one transfer card. If one half was already saved, the card offers "This is a transfer from QNB to HSBC", which turns the saved entry into the transfer.
  - Any spending or income card has "It's a transfer between my accounts".
- **Reversals:** a bank SMS or Telda notification saying a transaction was reversed ("has been reversed", "reversal", "تم عكس العملية", "تم إلغاء العملية") is no longer saved as income.
  - If the reversed transaction is still waiting in To review (same amount within 14 days), it is removed automatically and a notification says so.
  - If it was already saved, To review asks "Reversal of 500 EGP. Delete the matching expense (Dinner, Talabat, 28 Nov)?" with Delete expense and Keep.
  - Otherwise the reversal is only kept in the training log. Refunds and cashback still count as incoming money.
- **Your budget on BaseCamp:** the app sends BaseCamp a read-only copy of the budget (entries with their accounts, categories, plans, month-end decisions, account balances and the same numbers Home shows), so Claude can read it on the laptop. It goes out about 10 seconds after any change, when the app opens and every hour. It never holds up the app. Settings, BaseCamp has the switch, "Send my budget to BaseCamp" (on unless switched off), and shows when it was last sent. The format is in `docs/sync-contract-v2.md` (`POST /api/budget/sync`, signed like every other request).
- Jarvis: `addExpense` takes an optional `account`, and `listAccounts` returns each account's name, whether it is the hub, and its balance.
- The training log export's entries.csv has account, toAccount, place (merchant or payer) and source (MANUAL, SMS, TELDA, QUICK_ADD, ASSISTANT, LEGACY) columns. The reasons in messages.jsonl now include REVERSAL and REVERSAL_NO_MATCH, and the outcomes include REVERSED and MERGED.

### Changed
- Settings explains that BaseCamp is now used for app updates and for receiving a copy of the budget.
- "Transfer" is reserved, like "Income", and can't be used as a category name.

## 1.15

### Added
- **Incoming money from bank SMS:** IPN (InstaPay) transfers, salary and deposits from the senders you ticked now show up in To review as income. They are saved as Income, never as an expense, and start with who sent the money (for example "IPN from AHMED MOHAMED"). Switch it off in Settings, Bank SMS detection, Detect incoming money. Turning it on (and the first launch after this update) looks back over the last week, so recent transfers appear straight away.
- **Telda notifications:** switch on Settings, Bank SMS and Telda, Read Telda notifications, then allow Notification access for Budget Tracker. Payments and transfers you send in Telda wait in To review as spending; money you receive waits as income. Only Telda's notifications are read, on the phone only, and any still showing are picked up when access is allowed. If Android calls the setting restricted, open App info for Budget Tracker, tap the three dots and choose Allow restricted settings.
- **Training log** (Settings, Training log; on unless switched off): keeps the text of every bank SMS from your ticked senders and every Telda notification the app reads, what the parser made of it and why (spending, incoming, or the reason it was ignored), and what you saved or dismissed in To review. **Export** packs it into one zip (`budgetsync-training/`: messages.jsonl, entries.csv, categories.json, settings.json, README.txt) and opens the share sheet, so it can be saved to Files or sent to the laptop. One-time codes have their digits masked, the BaseCamp address and code are never included, and the newest 5,000 messages are kept. **Clear** deletes it.
- IPN transfers you send are picked up as spending ("IPN transfer of EGP 500 to ...", "تم تحويل ... إلى ...").

### Fixed
- Declined or failed card payments and transfers are no longer offered for review.

## 1.14

### Added
- Assistant API for Jarvis (signature-protected): lets the Jarvis app read categories, month summaries and recent entries, and add expenses.

## 1.13

### Added
- **Month dates:** start a month early or end it early (Home, calendar button). The month keeps its name and statistics; the neighbouring month picks up the days.
- **Emoji for new categories:** when adding a category, tap an emoji or type any other from the keyboard. It replaces the category's icon on every screen. Categories you already have keep their icon.
- **Edit any category:** open a category and tap the pencil to change its name, plan or emoji. A new name carries its past entries and plan with it. Other keeps its name because it collects entries whose category no longer exists.

### Fixed
- The keyboard no longer covers what you are typing. Add, Settings, the entry editor and the category dialog now move up with it.

### Changed
- **The app no longer uses Budget.xlsx.** Entries, plans, categories and month-end decisions live on the phone only. On the first launch after updating, the last cached copy of the workbook is imported once so history is kept.
- Settings talks about BaseCamp only for app updates. "Sync now", pull to refresh and the "waiting to sync" labels are gone.
- Entries from the workbook can now be edited and deleted on the phone like any other.

### Removed
- The laptop helper and the snapshot contract. BaseCamp can no longer receive budget data from this app, and its "Update phone" button no longer pushes builds; use Check for update in Settings.

## 1.12

### Added
- **Choose when the evening reminder comes** (6pm to 11pm, 9pm unless changed) in Settings, Alerts and reminders, and a **Send a test notification** button, as in the ToDo app.
- A short vibration when a quick-add chip logs an entry, like ticking off a task in the ToDo app.

### Changed
- The laptop app ToDoDesk is now called **BaseCamp**. Settings asks for the "BaseCamp code". The address, port and code are the same, so nothing needs to be entered again.

## 1.11

### Changed
- **New look, in the same family as the ToDo app:** every screen now opens with a gradient banner (emerald into petrol, so it never looks like ToDo's indigo and teal), soft translucent tiles for the key figures, rounded white cards, section titles and empty states. Home's banner holds Left to spend, the month's progress and Received / Spent / Planned; History, the category screen and Settings put their own figures and the month switcher in it.
- Fixed colours instead of the phone's wallpaper colours (light and dark), and edge-to-edge drawing under the status bar.
- Each category keeps its own colour on every screen (icon badge, tag, chips); income stays green. Statuses show as coloured pills.
- Editing an entry opens a bottom sheet instead of a dialog. Bank messages to review, updates and the month-end decision show as tinted notice cards.
- The home-screen widget uses the same gradient.

Nothing was removed: every screen, action, setting and shortcut works as before.

## 1.10

### Added
- **Updates pushed from the laptop:** the snapshot now reports the installed build (`appVersionCode`). When you press **Update phone** in ToDoDesk, the receipt of the next sync carries an `update` offer. The app then downloads the APK in the background and installs it through Android's package installer. On Android 12+ this needs no tap after the first update done this way; before that, the install dialog opens (or an "Update ready" notification, when the app is not on screen). Right after the update the app syncs, so the laptop sees the new version.
- "Check for update" in Settings uses the same installer.

### Changed
- **One helper for both apps:** the app now talks to the ToDoDesk helper (port 8765, routes under `/api/budget`, the same code as the ToDo app). The standalone `helper/` is retired; `start-helper.cmd` only points to ToDoDesk.

## 1.9

### Changed
- **The phone now syncs the way the ToDo app does:** one versioned snapshot in a single `POST /api/sync`, instead of a series of small requests. The snapshot is everything the phone knows (entries, categories, plans, month-end decisions, and its own numbers for this month). The laptop applies what is new, answers with a receipt of what it took (the phone marks exactly those as synced) and sends the workbook's current numbers back in the same response.
- **Safer helper:** every request needs the pairing code (`Authorization: Bearer` or `X-Token`); only loopback, private, link-local and Tailscale addresses are answered; a wrong code is answered after 300 ms; bodies up to 16 MB (was 1 MB). New `GET /api/ping`.
- **The laptop keeps a copy of the snapshot** (`%LOCALAPPDATA%\BudgetSync\snapshot.json`, written through a temp file) that does not depend on Excel, and rewrites a briefing after every sync (`briefs\budget.md` for reading, `briefs\budget.json` for programs) with the phone's own left-to-spend, per-category status, latest entries and month-end decisions.
- **Sync can be switched off** (Settings, "Sync with the laptop"). The app works fully without it.

### Added
- **`contract` module** shared by the app and the helper (`SyncModels.kt`: snapshot, receipt, JSON, `VERSION`), with round-trip tests, so the two sides cannot drift apart.
- The earlier endpoints (`/state`, `/expenses`, `/categories`, `/plans`, `/closings`, `/entries`, `/app`) still work, so older app versions and ToDoDesk are unaffected. A new app talking to an older helper falls back to them automatically.

## 1.8

### Fixed
- **"Laptop not reachable" on the phone's own hotspot.** Automatic discovery (mDNS) is unreliable over a phone's hotspot, and the address remembered from home is no use there. When mDNS finds nothing, the app now looks for the helper's port on the phone's own Wi-Fi / hotspot / tethering network (its /24 only, private addresses only, never the mobile-data interface) and connects to whatever answers with the right pairing token. The order is: last working address, mDNS, that scan, then the manual address.

## 1.7

### Changed
- **The 9pm reminder to log the day's expenses is on by default and always sent.** Before, it was off until switched on and stayed quiet if anything had been logged. Now every evening at 9pm it says either "Nothing logged today yet" or "You've logged 3 expenses (410 EGP) so far. Anything else to log?", since you may have entered some but not all. Tapping it opens Add expense.
- It is a real alarm (set again after each reminder, after a reboot and after an app update), not just the periodic check, with the periodic check kept as a backup until midnight.
- The app asks once for permission to send notifications (Android 13 and later need it).

## 1.6

### Changed
- **Left to spend is now a running balance worked out entirely in the app:** all income declared in the app minus all spending declared in the app, counted from the last month you chose to start at 0. It needs no connection; the laptop only keeps a copy for redundancy and for the briefs.
- **Month-end decision.** When a month ends with money left, Home asks: carry it into the new month, or invest / treat yourself and start the new month at 0 (a slider splits the leftover between investing and treating yourself). An overspent month asks whether to carry the shortfall or start at 0. Until you decide, the money carries over. The decision is kept on the phone and copied to a new "Month closing" sheet.
- The daily allowance is now what is left to spend divided by the days left, not the unused part of the plan.
- The widget says "left to spend" and shows the same running balance.

### Added
- **Plans are edited in the app** (open a category, Change plan). They apply at once, drive progress and alerts, and are copied to the workbook on the next sync: for the Tracker categories into the Plan sheet's unit cost (keeping times per month), for your own categories into the More categories sheet.
- **Tracker row "Left to spend (running balance)"** (Tracker!A14:C14) in the workbook, calculated the same way, so the morning and evening briefs can quote the same number as the app. The balance start date is kept in 'Month closing'!I2.

### Fixed
- Two workbook backups taken in the same second no longer collide on their file name.

## 1.5

### Added
- **Edit and delete saved entries.** Tap any entry to change its amount, description, category or date, or delete it. Entries still waiting to sync change on the phone; entries already in Budget.xlsx are changed there through the laptop. The helper refuses a change if the row was edited in Excel meanwhile (the phone sends what it saw), deleting twice is harmless, and the Tracker numbers follow.
- **Quick add.** Entries you repeat (same category, description and amount, at least twice in 90 days) appear as one-tap chips on Home and as "Your usual ones" on the Add screen. A quick add is held for six seconds so Undo can take it back before it is sent.
- **Home-screen widget and launcher shortcuts.** The widget shows what is left after spending (worked out on the phone) with + Expense and + Income buttons. Long-press the app icon for the same shortcuts.
- **Daily allowance and month-end forecast.** "About X EGP a day is safe" from what is left of the plan and the days remaining, and "at this pace you'll spend Y of Z", plus categories heading over their plan before they get there. A single big entry, like a subscription, is treated as a one-off, not a daily habit.
- **Alerts and reminders** (Settings, both off by default): a notification when a category reaches WATCH or OVER (once per step up), and a 9pm reminder if nothing was logged today. They work without the laptop.
- **History and trends.** A six-month bar chart of spending with income marks, the chosen month compared with the one before, and a category breakdown that opens each category for that month.
- **Automatic daily backups** of Budget.xlsx to `%LOCALAPPDATA%\BudgetSync\backups\daily` (outside OneDrive), taken when the workbook has changed since the last one; the newest 30 are kept.

### Fixed
- **Dates were one day early on any time zone east of UTC** (Cairo included): the helper turned Excel dates into days through UTC. Dates now come straight from Excel's serial number. This could put entries on the wrong day, and around month ends in the wrong month.
- A backup is dated when it was made, not when the workbook was last edited.

## 1.4

### Changed
- The app is now a proper release build (not debuggable), named `BudgetTracker.apk`. It is signed with the same key as before, so it installs over the current app and keeps its data. The package name is unchanged on purpose: changing it would make Android treat it as a different app and lose all data.

### Fixed
- **Amounts:** typing `1,200` was read as 1.2. Thousands separators, decimal commas and Arabic digits are now understood everywhere an amount is typed.
- **"Saved and synced" message** could never appear: the save did not wait for the sync before checking. It now waits and reports the real result.
- **Sync spinner** turned off as soon as the first of several overlapping syncs finished.
- **Month rollover:** the home screen kept showing last month's numbers if the app stayed open across midnight on the 1st.
- **A failed refresh after a successful send** was reported as a failed sync. It is now reported as synced, and the entries stay counted from the phone until fresh numbers arrive.
- **Slow retries:** the update check repeated the full slow search for the laptop right after a sync had failed to find it, delaying saves; it now skips for 20 seconds.
- **Retried entries:** a retry could be mistaken for a different entry with the same amount; the date is now compared too.
- **SMS:** a credit notice that mentioned a purchase limit was read as spending. A message about money coming in now needs a clear debit word.
- **Bank message review** defaulted to the most recently added category instead of "Other".
- **Pre-filled amounts** in bank message review could appear in scientific notation.
- **Update button** did not refresh after granting "install unknown apps".
- The helper now refuses request bodies over 1 MB, and sync cancellation is no longer swallowed.

## 1.3

### Fixed
- **Updates lost data.** Every build had versionCode 1, so Android could refuse to install over the existing app and the app had to be uninstalled, wiping settings and queued entries. The build number now comes from the clock and the signing key stays the same, so each build installs in place. The app can fetch and install updates from the laptop (Settings, App updates).
- **Bank SMS read twice.** The broadcast receiver and the inbox scan recorded one message with different timestamps, so duplicates slipped through. A message is now identified by sender and text within 10 minutes, checked and saved in one transaction. Duplicates already saved are removed by the database migration.
- **Sync stopped after switching networks.** The app used one saved laptop address. The helper now announces itself over mDNS and the app finds it automatically, falling back to the last working address and then the manual one.
- **Stale helper rejected the pairing token** after a restart; fixed by restarting on the current build.
- **Plan and Tracker income** were fixed typed figures. Income is logged on its own Income sheet and the Tracker and Plan follow what was actually received this month.

### Added
- Totals, statuses, income and "left after actual spending" are worked out on the phone, so the app works without the laptop.
- Custom categories, kept on a "More categories" sheet that feeds the Tracker and Plan totals.
- Tapping a category shows where the money went (grouped by description, then every entry), with month navigation.
- Income entry, and an expense/income quick-add menu.
- Automatic workbook upgrade with a backup before any change.

### Notes
- Plans and alert levels come from the laptop and are remembered after the first sync.
- Debug keystore backup: `C:\Users\Abdul\Projects\BudgetSync-keys` (keep a copy off this PC).
