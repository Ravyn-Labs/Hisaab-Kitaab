# Handoff

Everything a new developer or AI assistant needs to carry on with this app. Written 26 December 2026.

**To start in ChatGPT:** attach this file, or connect the GitHub repository and choose the branch `arhamshakeel`. Then paste:

> Read docs/handoff.md first, then README.md, docs/decisions.md and the rest of docs/. We are working on the branch `arhamshakeel`. Follow the rules in docs/handoff.md. Before changing anything, tell me in plain words what you understood and what you suggest doing next.

## What this is

Hisaab Kitaab is an offline money tracker for Android, for everyday people in Pakistan. It records what one person earns, spends, moves, lends and sets aside. There is no account or app server. The GitHub build uses network access for app updates only.

- Kotlin, Jetpack Compose, Material 3. Room with SQLCipher, so the database is encrypted. Android 8.0 and later (minSdk 26, compileSdk 36).
- Money is always a whole number of paisa in a `Long`. Never use floating point for money.
- Double-entry ledger underneath, plain words on top. Entries are reversed, never erased.

## Where things stand

- Branch: `arhamshakeel`, merged into `main` when the owner asks for it.
- `main` holds this design too, since 28 December 2026. The island design is kept on the branch `island-design`, and in the older repository.
- Database version 21. Versions 1 to 12 and the island design's 20 upgrade automatically, and there are tests for both. The column `bank` of a draft comes from the island design and is called `islandBank` in the code; the bank an alert is from is the extension `bank`.

| Restore point | What it brings back |
|---|---|
| tag `before-opening` | 0.7.2 with the still H when the app starts |
| tag `before-old-parts` | Shopfront Home before the original scale and Home sections came back |
| tag `before-shopfront` | Rose Home with two cards under the scale and a six-sided + |
| tag `home-before-gulabi` | Green Home with the shop scale |
| tag `home-before-tarazu` | Wavy blue balance card |
| tag `home-before-waves` | The original simple Home |

## Rules the owner of this branch has set

1. Push only to `arhamshakeel`. Never push to `main`, and do not make more branches.
2. Do not put the name of any AI assistant in commits, pull requests or files.
3. Upload work to GitHub, with a tag before any big change, so it is easy to go back.
4. Show a picture or sample of a design first. Build it only after a clear yes.
5. Test on the emulator with made-up data. Do not read messages on a real phone unless asked in that moment.
6. Explain things simply. The owner is not a programmer.
7. Ask before adding a permission, a library, or anything that changes how data is kept.
8. New app screens follow these 18 principles: left-align text, one icon set, real names and pictures, color comes last, one-line titles, short labels, equal spacing, fewer lines, names wrap, no gradients, one card style, same crop, status bar, keyboard-safe, group settings, human dates, pressed states, real app icon.

## Promises the app makes

These must stay true after every change.

- Internet is used only by the official GitHub updater. SMS capture uses opt-in notification access.
- Nothing is recorded without the user confirming it.
- The text of a bank message is never stored or logged, only the few facts read from it.
- Existing records and older backups keep working. Every new database shape gets a new version number.
- Money moved between the user's own accounts is never income or spending.

## The look

- "Gulabi": rose at the top, dark plum for buttons, petrol for income, pomegranate for spending. Everything else is neutral and leans towards rose. All colours are in `core/ui/Theme.kt`.
- Font: Anek Latin, bundled in `res/font`.
- The mark is a book that makes an H, in `res/drawable/ic_launcher_foreground.xml`. The + is a round button that opens the Add sheet, `feature/AddMenu.kt`.
- The opening is `feature/OpeningUi.kt`. Its first part, while the app is still loading, is played by Android from `res/drawable-v31/opening_line.xml`. `docs/OpeningLine.java` writes that file and the caption.
- The scale is `domain/scale/Tarazu.kt` (rules, tested) and `Scale` in `feature/HomeUi.kt` (drawing). One weight per transaction, new ones on top.

## Where the code is

All under `app/src/main/kotlin/com/example/hisaabkitaab/`.

Which alerts can be one payment is decided in `data/repository/CaptureRepository.kt`, which account an alert belongs to in `domain/capture/AccountResolver.kt`, and which phones need extra settings in `platform/notifications/PhoneCare.kt`.

| Folder | What it holds |
|---|---|
| `domain/` | Rules without Android: ledger, alerts, budget, loans, insights, scale. Start here. |
| `data/local/` | Tables and queries |
| `data/repository/` | The only place that writes to the ledger |
| `data/importexport/` | CSV, bank statements, backups |
| `feature/` | Screens. `AppShell.kt` connects them, `HomeUi.kt` is Home, `AddBar.kt` is the bar and number pad |
| `platform/` | Notifications, widgets, reminders, PDF reading |

Money rules are in `domain/ledger/PostingFactory.kt` and explained in `docs/ledger-invariants.md`. Reasons for choices are in `docs/decisions.md`.

## What was built most recently

| Area | Works now |
|---|---|
| Home | One combined balance with the accounts behind it, the scale, spending by category, account or shop, activity by day. No plan figures here |
| Payment page | `feature/PaymentSheets.kt`: one page for a recorded payment and one for an alert waiting for review |
| First launch | Welcome, accounts, then automatic capture on three short pages. Can be left and resumed; the step is kept in `UiPrefs` |
| Number pad | A light card. Other is chosen from the start. Opens from Expense or Receive in the Add sheet. It has a description, search or create a category, the balance after saving, calculator, date, add another, favourites |
| Alerts | Reads amount, direction, fee, balance, date and kind. Ignores codes, requests and failed payments. Emails can be shared in. A clear one is recorded in one tap |
| Matching | Same payment from two channels, already typed in, own transfers, cash from an ATM, refunds. Also after one of them was recorded. A cut-off alert is completed by the full one with the same reference. Always offered, never automatic |
| Balances | Start an account from a reported balance, or compare one with the records at that time |
| Statements | PDF and CSV with money in and out, checked against its own running balance. Undo works |
| Brokers | Money on its way, arrived, dividends, charges, values, monthly target, free to invest |
| Loans | Each loan by itself, due dates, installments, write-off, statement and reminder |
| Insights | Income and spending against the same days of the month before, ranked categories, one change worth mentioning, filter by account and dates. Under Reports: months, budgets, events, regular costs, estimate, cash flow, replay, spending plan, monthly review |
| Safety | Receipt photos, backups opened again after saving, backup reminder |

## What moved or went away

| Before | Now |
|---|---|
| Available to spend, Per day, days left, See calculation on Home | Insights, Spending plan |
| "Ahead", "overspent" and "this leaves you" lines | Removed |
| Difference from last month on the two Home cards | Insights, compared with the same days |
| Budgets on Home | Insights |
| Daily budget widget | The same widget shows the combined balance and what was spent this month |

## Tests

- 159 unit tests pass.
- After joining with `main`, every device test ran on an Android 16 emulator, split over two of them. One, `P05_filesThatCannotBeReadChangeNothing`, failed there and then passed three times by itself; the Mac was overloaded at the time. Updating an installed app from database version 12 to 21 kept its records.
- Turn the on-screen keyboard on first (`settings put secure show_ime_with_hard_keyboard 1`), or the keyboard cases in `PracticalUseTest` fail.
- SMS delivery was tried with invented messages and a stand-in SMS app: SMS alone, bank app alone, both in either order, and an unknown sender. The bank numbers in `docs/sms-senders.md` were looked up, not tried with each bank.
- `AcceptanceTest` is a student's whole month: after every step Home, the scale, the widget and Insights must show the same figures.
- `PeopleTest.backupKeepsPeopleAndRejectsOverpaid` failed once in an earlier full run and passed by itself. It expects a fixed order for entries saved in the same instant.

Not checked: a real phone, a screen reader, and statements from a real bank. Alerts were measured on real Meezan SMS only, see `docs/capture-report.md`.

## What is left

Suggested order:

1. Try the app on a real phone, with real SMS and app alerts for one payment.
2. Decide what to do about the two designs, this branch and `main`.
3. Check alert formats against real messages, with names, numbers and references removed first. `docs/alert-formats.md` explains how to add one.
4. Automatic backups. A backup needs a passphrase, which the app does not store. Someone has to decide whether a key protected by the phone may be kept for this.
5. PDF statements on older Android versions. They need a library.
6. A full Urdu version.
7. Smaller items under "Not built yet" in `README.md`.

## Build and test

Needs a JDK (17 was used for this work) and the Android SDK with platform 36 and build tools 36.0.0. Set `JAVA_HOME` and `ANDROID_HOME` first.

```
./gradlew assembleDebug            # the app: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # unit tests, about 15 seconds
./gradlew connectedDebugAndroidTest  # device tests, about 5 minutes
```

Device tests erase the app's data, so run them only on an emulator. Since 0.7.1 the release build can read notifications from chosen apps too, once the user allows it.

Install on a phone with USB debugging on, keeping its records:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Saving work to GitHub

```
git checkout arhamshakeel
git pull
git add -A
git commit -m "Say what changed in plain words"
git push origin arhamshakeel
```

To look at an older version without losing anything: `git checkout home-before-gulabi`, and `git checkout arhamshakeel` to come back.
