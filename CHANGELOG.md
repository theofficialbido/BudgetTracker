# Changelog

## Unreleased

- **Each day's total.** Next to each day on Home and in a category's entries: what came in that day minus what you spent, green when more came in and red when more went out. Transfers, debts and other people's shares don't count. Switch it off in Settings, Appearance.
- Importing a damaged or foreign backup is refused before anything is replaced, and an interrupted import can no longer leave the app without its data.
- Pressing a To review button twice does it once, and Undo always brings back the original entry.
- Amounts are kept to whole piastres and impossible figures are ignored, so a category that is exactly on plan shows as such.
- The BaseCamp pairing code is stored encrypted.

## 1.28

### Added
- **Weekly check-in.** A button in Statistics opens the last seven days in three steps: bank messages, cash spending and account balances. It reads the week's inbox again for anything missed, sends you to To review for what is still waiting, and lists the messages you dismissed so one can be put back. If an account holds something else than the app says, type the real figure and either add the missing expense or income, or only correct the balance (with Undo). Statistics shows when you last did it.
- **Swipe between tabs.** Swipe left or right on Home, Statistics and Debts to move between them; the tab bar follows your finger.

### Changed
- **History is now Statistics, with less on it.** Search and filters are behind the search button. The month's summary only shows what the banner and the category list do not, and the categories share one card, the top five first.
- Back from a category, a setting or another screen returns to the tab you came from, where you left it.

### Fixed
50 fixes from a full review of the app. The ones you are most likely to notice:
- **Balances.** The balance check no longer raises a balance after a split, loan or withdrawal you typed in yourself, and an empty account no longer shows -0.00.
- **Transfers and reversals.** Two halves of a transfer arriving together no longer both vanish, a second Telda transfer to the same person is kept, transfers into an account number are read as money in, and a reversal only removes the payment it belongs to.
- **Messages and Undo.** They now show on every screen, and more actions can be undone. A To review card comes back properly after Undo.
- **Typing.** Amounts are kept when the phone rotates or changes theme, and a mistyped plan is no longer saved as no plan.
- **Debts.** Totals match the rows under them, equal shares add up exactly, renaming a person asks before merging, and paying back too much says so.
- **Home.** The number of accounts, days left and daily amount are right, also after midnight.
- **Updates.** A skipped version is no longer offered on Home.
- **Settings and looks.** Switches react when Android refuses a permission, and dialogs follow the app's own theme.

## 1.27

### Added
- **Tab bar.** Home, History and Debts are now tabs on a floating bar at the bottom of the screen. The current tab is highlighted and shows its name.
- **Debts.** A new tab for money between you and other people. Lend and Borrowed record a loan, through one of your accounts or not. Tap a person to see everything between you, record that they paid you back or that you paid them back (all of it or part), lend or borrow more, rename them or delete a row. Money through your accounts shows as a transfer to or from that person: it changes the balance but is never spending or income.
- **Split with friends.** In Add expense, turn on Split with friends, add who shared it and who paid. Everyone shares equally unless you type someone's share. Only your share counts as spending. If you paid, the others' shares are added to what they owe you; if a friend paid, your share is added to what you owe them and your accounts don't change.
- **Search and filters in History.** Search by shop, note or category, and filter by type (spending, income, transfers); under Filters, also by period, account and category. Results are grouped by day and open in the editor.
- **Monthly summary.** History shows a summary of the chosen month: spent against planned, income, what was saved, the top three categories, anything over plan, the biggest expense and the change from the month before. Tap a month in the chart to see its summary.
- **Telda transfers without an amount.** Telda's transfer notifications leave the amount out, so they used to be dropped. They now wait in To review as "Amount needed": type the amount and confirm. A transfer to one of your own accounts starts as a transfer to that account.

## 1.26

### Added
- **Main account and order right in the list.** Settings, Accounts shows a star on each account: tap it to make that account the main account. Drag the handle on the right to change the order (screen readers get Move up and Move down actions). Edit still has both.

### Changed
- **An account's usual category now applies to all its spending.** Set it under Settings, Accounts, Edit (for example Breakfast for Telda). Every payment from that account starts in that category, in To review and in Add expense, even at a place you have categorised before. You can still change each one. Accounts without one work as before.

## 1.25

### Fixed
- **Import from old version keeps your categories and account order.** An import from the earlier private build now keeps that build's own categories (Claude subscription, Breakfast, Going out, Other) with their plans, instead of showing this app's generic ones and putting that spending under Other. The accounts keep the old order, QNB, HSBC, Telda, Cash, with QNB as the main account. If you already imported, import the same backup file again.

## 1.24

### Added
- **Import from old version.** Settings, Data and privacy, Import from old version reads the backup file made by the earlier private build (Settings, Back up for the new app) and takes over its entries, accounts, categories, plans, items in To review, settings and account photos. It shows what the file holds before anything changes, keeps a copy of the current data in the app's private storage, and restarts the app when done. The BaseCamp pairing code is not part of the backup and is entered again.

## 1.23

### Added
- **Automatic updates.** Settings, Updates checks GitHub Releases at most once a day (switch it off, or use Check now), shows a notification and an in-app prompt with the release notes and Update, Later and Skip this version. The download is only installed if its package name and signing key match the installed app. BaseCamp stays available as an optional update source.
- **Sample data.** "Try with sample data" on an empty Home, and Settings, Data and privacy, Sample data, to load or clear invented accounts, about two months of entries, budgets and items to review. It is only offered while the app has no data of its own and removes only what it added.

### Changed
- Settings, "Sync and updates" is now "BaseCamp sync" (the copy for BaseCamp and its connection) plus a separate "Updates" section.
- The update source repository can be set when building with `-PupdateRepo=owner/repo`.

## 1.22 (first public release)

BudgetSync now installs as its own app (`app.budgetsync`). It does not replace or read data from earlier private builds; a fresh install starts with an empty budget.

### Added
- **Accounts you define.** A fresh install starts with "Main account" and "Cash". In Settings, Accounts you can add, rename, reorder and remove accounts, choose which one is the main account (the one that usually receives income and funds the others), and give each one an optional default category for places it has not seen before. An account that still has entries can't be removed, and renaming one carries its entries, links and look with it.
- **Card and account numbers.** Bank messages that mention the last digits of a card or account ("card ending 1234", "from 000-000***-678") can be linked to one of your accounts, in Settings, Cards and account numbers, or automatically the first time you confirm such a message. Linked numbers take priority over the sender's account.
- **Balances checked against the bank.** When a bank message states what the account holds now ("Available balance EGP 4,000", "رصيدك الحالي 1,500 جنيه"), BudgetSync compares it with its own balance for that account, counting items still waiting in To review.
  - If the bank shows more, the account's opening balance is raised to match and a notification says by how much.
  - If the bank shows less, Home shows "Did you forget an expense?" and To review gets a card for the missing amount. Save what it went on, or tap **Only fix the balance** to lower the balance without adding spending, with Undo.
  - Only recent messages are compared, so looking back through the inbox never changes a balance. Gaps under 1 EGP are ignored, and Cash is never checked.
- To review shows a count at the top ("3 bank messages detected, 1 missing expense").

### Changed
- **A new, generic category set:** Groceries, Dining out, Transport, Bills, Shopping, Health, Entertainment, Subscriptions and Other. Add, rename, reorder or remove your own at any time.
- **Category suggestions recognise the same place across banks**, ignoring payment-processor prefixes such as KASHIER, PAYMOB or GEIDEA, and matching shortened names.
- A new place starts on the account's default category, if you set one; a place saved before keeps the category you gave it.
- Merchant names padded with spaces are shown with single spaces, and processor prefixes written with a dash are dropped from the shown name.
- The message log (formerly the training log) is now off until you switch it on.
- BaseCamp pairing starts empty: enter BaseCamp's address and pairing code, or let the app find it on your network.
- Release builds are signed with your own key from `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`, falling back to the debug key.
- The assistant API is protected by its own signature permission, `app.budgetsync.permission.ASSISTANT`, at authority `app.budgetsync.assistant`.

### Fixed
- Purchases from masked account numbers ("Purchase from 000-000***-678 EGP 295.00-") read the right amount instead of the last digits of the number.
- A card confirmed twice (a double tap, or a swipe plus a tap) is saved only once.
- "ATM withdrawal of EGP 2,000" no longer gets a broken merchant name.
- Moving money between spaces of the same wallet is not offered as spending, and a failed withdrawal mentioning a wrong PIN is not treated as a one-time code.

## Earlier development versions (1.3 to 1.21)

These versions were private builds. The highlights that shaped this release:

- **Accounts, transfers and balances:** every entry records the account it was paid from or arrived in; transfers between your own accounts are never counted as spending or income; Home shows each account's balance from its opening balance and day.
- **Left to spend is the total of your accounts**, not a monthly running balance. The daily allowance, forecast, widget, assistant and BaseCamp copy all use the same total. History shows what the accounts held at the end of each month.
- **Bank SMS and wallet notifications:** spending, incoming transfers, salary and refunds wait in To review. Cash withdrawals are offered as transfers to Cash, and the two halves of a transfer between your accounts become one entry. Reversed transactions are never income: they remove the waiting item or offer to delete the matching saved expense. Declined and failed payments are ignored.
- **Month dates:** a month can start or end early and keeps its name and statistics.
- **Categories:** your own categories with emoji, renaming that carries past entries and plans, a plan per category, drag-to-reorder and OK / WATCH / OVER statuses.
- **Quick add, widget and shortcuts:** one-tap chips for what you repeat, a home-screen widget with + Expense and + Income, and launcher shortcuts.
- **Forecast and alerts:** a safe daily amount, a month-end forecast, warnings before a category goes over plan, optional category alerts and an evening reminder at a time you choose.
- **History:** a six-month chart of spending and income, month-to-month comparison and a breakdown by category.
- **Looks:** account icons, colours, emoji, photos or bank-app icons; light, dark or system mode; eight colour themes, a custom theme and wallpaper colours.
- **BaseCamp:** signed, one-way sync of a read-only copy of the budget to a desktop companion on the local network, and in-app updates served by it. See `docs/sync-contract-v2.md`.
- **Assistant API:** a signature-protected content provider that lets a companion assistant app read categories, accounts, summaries and recent entries, and add expenses.
- **Reliable updates:** build numbers come from the build time, so every new build installs over the previous one and keeps its data when signed with the same key.
- **Amounts:** thousands separators, decimal commas and Arabic digits are understood everywhere an amount is typed.
