# BudgetSync

Android budget tracker (Kotlin, Compose, Room). It reads bank SMS and Telda notifications into a "To review" list, keeps
everything on the phone, and can send a read-only copy to BaseCamp, a Windows companion app, over the home network. Jarvis,
another app by the same author, can read totals and add entries through a content provider. The repository is public.

## Commands

- All checks, as in CI: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --continue` (JDK 17)
- One test class: `./gradlew :app:testDebugUnitTest --tests "app.budgetsync.sms.SmsParserTest"`

## Where things are

- `sms/`: `SmsParser` (pure text rules), `MessageIntake` (what a message does to the data), `Matching`, `BalanceCheck`
- `data/`: `AppDatabase` (tables, migrations), `Calc` (every figure on screen), `ReviewActions`, `BackupImport`,
  `BudgetSnapshot` and `BaseCampSync` (the copy for BaseCamp; format in `docs/sync-contract-v2.md`), `Updater`
- `assistant/`: the provider for Jarvis. `ui/`: the screens. `MainViewModel` connects them.

## Rules

- **Money.** Amounts are still `Double` EGP, in the database and in the sync format. Until that moves to whole piastres:
  every amount entering the app goes through `Amounts.whole`, sums go through `Calc.toCents`, and comparisons use piastres
  as `Long`, never `==` on doubles. Do not change the type in one place only: the backup, BaseCamp and Jarvis read it too.
- **Do not trust the other side.** SMS text, notifications, provider extras, backup files and BaseCamp replies are checked
  where they enter: type, range, size, a clear message on failure. Totals are always recomputed with `Calc`.
- **Messages arrive twice** (broadcast, inbox scan, reposted notification). Anything a message does must be safe to repeat;
  go through `insertIfNew` in the same transaction as its effect.
- **Transactions.** Changes that belong together go in one `withTransaction`. To review buttons claim the card with one
  conditional `UPDATE` and check that it changed a row. Files are written beside the target and moved into place.
- **Migrations only.** Raise `AppDatabase.VERSION`, add one migration to `MIGRATIONS`, commit the new file in `app/schemas`,
  and extend `MigrationTest`. Never edit a released migration and never fall back to deleting data.
- **Identity.** BaseCamp requests stay signed and replies checked (`RequestSigner`, kept identical in BaseCamp and ToDo).
  The provider keeps its signature permission and its own check in `call()`. An update is only installed when it is signed
  with the installed app's key.
- **Privacy.** No logging of messages, amounts, names or the pairing code. The code is stored sealed (`SecretBox`). Tests,
  screenshots and commits only use invented messages, names and account numbers.
- **UI.** Icon buttons have a description, touch targets are at least 48 dp, and it must work with large text and TalkBack.
- **Libraries.** Read the documentation of the version in `gradle/libs.versions.toml` before using an API.

## Working

- One branch and pull request per purpose; plain-language commit subjects. Behaviour changes come with tests, including the
  failing and repeated cases.
- Say in the pull request which checks ran and what was not checked. If somebody has to do something, start it with a
  "Needs attention" section.
- Only the repository owner merges to `main` and releases. Never force-push `main`.
- Never weaken or skip a test, lint rule or check to get it to pass.
