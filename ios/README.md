# Hisaab Kitaab for iPhone

Local SwiftUI development build based on Rose 0.7.7, Android commit `3336d67`. Use a test ledger until device testing, distribution and migration coverage are complete.

[Home](Preview/Home.png) · [Dark mode](Preview/Dark.png) · [Keypad](Preview/Keypad.png) · [Review](Preview/BankReview.png) · [Split image](Preview/SplitSummary.png)

## Run

Open [HisaabKitaab.xcodeproj](HisaabKitaab.xcodeproj) in Xcode and run the HisaabKitaab scheme on an iPhone simulator running iOS 17 or later. For a physical device, configure signing for the app, Share extension and widgets with the same Apple team. All three targets need the shared App Group in [Config/Shared.entitlements](Config/Shared.entitlements). The current bundle identifiers are provisional.

The normally launched app uses its own ledger. The simulator preview uses a separate UUID-named file with fictional data from [Tests/Demo.swift](Tests/Demo.swift). On a normal relaunch the app returns to its regular ledger. Simulator tests use isolated ledgers and skip scheduling real reminders, writing widget amounts and collecting shared transactions.

## What to try

| Area | Available in this build |
| --- | --- |
| Home | Rose awning, Anek fonts, responsive balance scale, animated weight layers, live payment preview, month selection, grouped activity and hidden amounts |
| Add and Activity | Expense and income keypad, calculator, favourites, notes, receipt photos, filters, custom categories, transfers, fees, refunds, edit history, undo and reversals |
| Wallets | Cash, banks, digital wallets, cards, broker targets and valuations, transfers in transit, balance checks and account archiving |
| People | Loans, instalments, partial and full repayments, alert linking, split conversion, editable people and amounts, recurring shares, original-share PNG, Save to Photos and sharing |
| Planning | Budgets, bills, regular income, weekly through yearly schedules, skip and pause, reminders, savings and held funds, events and available-to-spend estimates |
| Insights | Category charts, trends, day and account filters, cash flow, scale replay, monthly review snapshots and a two-page monthly PDF |
| Review | Bank message parsing, duplicate checks, transaction matching, rules with previews and undo, editable suggestions and payment linking |
| Settings | Appearance, month start, optional authentication, notification choices, backup reminders, CSV export, CSV and Notion column mapping, supported text statements, encrypted backups and Android migration |
| Widgets | Quick payment links and opt-in combined balance with this month’s spending. Amounts are suppressed with app lock or Hide amounts. |

## Bank messages and reminders

Paste a payment message into Review, share text with Hisaab Kitaab, or configure a personal Message automation in Shortcuts. Choose a bank sender and pass the message content into **Send bank message to Review**. Authentication may be requested. The app stores parsed fields and a duplicate identifier. Check the amount, direction, date and account before saving.

iOS provides no general notification listener for other apps. The Shortcuts route needs setup and a real-device test. It cannot collect push-only alerts from a banking app. Local bill, split and loan reminders use the app’s own notification permission. The app can open notification settings after a denial. Loan and split reminders are opt-in.

## Data compatibility

- An iPhone export uses a separate recovery key for each encrypted backup. Keep the key separately. Save the verified export before relying on it. A restore replaces the current ledger after confirmation.
- Android Rose 0.7.7 migration reads encrypted schema 10 backups using the existing passphrase and compares computed balances with Android postings before offering a restore. It imports supported active payments, accounts, categories, repayments, shares, plans, valuations, snapshots and compatible rules. Keep the original Android backup. Receipt photos, pending items, prior transaction versions, source-specific and fund-based rules and app preferences do not migrate. Unsupported records or inconsistent balances can stop migration. There is no reverse export to Android.
- CSV import previews the first 100 payments and totals for the whole import. Check the column mapping and sign convention. Duplicate checks use account, day, title, direction and amount. Text PDF support covers a subset of chronological layouts with running balances. Scanned statements and other bank layouts need separate validation. A CSV cannot reproduce the full ledger.

## iPhone updates

The local build has no App Store listing. Automatic network checks stay off until an actual numeric `HKAppStoreID` is configured in the app target. The settings check explains this when unconfigured. No iPhone release has been published by this work.

For a future App Store release, the client reads the Ravyn Labs GitHub release manifest at `releases/latest/download/HisaabKitaab-update.json`. It requires a separate `ios` object containing `appStoreID` as a string, `version`, `versionCode`, `minimumSupportedVersionCode` and `minimumIOSMajor`. The ID must match the configured listing. Android-only manifests do not prompt an iPhone update. Optional updates can be deferred and are flagged on Settings. Major and unsupported versions offer an App Store link. Apple handles installation. This path has fixture coverage only.

## Verification

Run these commands in the ios directory.

```sh
swiftc Common/Ledger.swift Common/BankMessage.swift Common/PlanningModel.swift \
  Rose/PadMath.swift Rose/Tarazu.swift Rose/AndroidBackup.swift Rose/Archive.swift \
  Rose/Statement.swift Tests/main.swift -o /tmp/rose-ledger-tests
/tmp/rose-ledger-tests
xcodebuild -project HisaabKitaab.xcodeproj -scheme HisaabKitaab \
  -destination 'platform=iOS Simulator,name=iPhone 17e' -parallel-testing-enabled NO test
xcodebuild -project HisaabKitaab.xcodeproj -scheme HisaabKitaab \
  -configuration Release -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO build
```

For the encrypted Android test, compile the Android debug classes first. Run [Tests/AndroidFixture.java](Tests/AndroidFixture.java) with the Kotlin standard library and Android debug classes on its classpath and a temporary output path. Pass a temporary JSON path as the Swift test executable’s first argument and that encrypted fixture as its second argument.

## Remaining verification

The simulator can verify ledger calculations and selected screens. It cannot establish exact cross-platform visual or motion parity. Native pickers, keyboards, permission dialogs and some editing screens differ. Verify app lock, Photos access, Shortcuts, Share Sheet, WidgetKit refresh and notification delivery on a signed device. Full bank-template, statement and Android migration coverage remains open.

## Repeat the demo

With the simulator booted, install the current build by running the app from Xcode. Use these commands from the ios directory with one booted iPhone. They launch a fresh sample without replacing the regular ledger.

```sh
set -e
app=labs.ravyn.HisaabKitaab
run=$(uuidgen)
work=$(mktemp -d)
swiftc Common/Ledger.swift Common/BankMessage.swift Common/PlanningModel.swift Tests/Demo.swift -o "$work/demo"
data=$(xcrun simctl get_app_container booted "$app" data)
mkdir -p "$data/Library/Application Support"
"$work/demo" "$data/Library/Application Support/$run.json"
SIMCTL_CHILD_ROSE_UI_TEST="$run" xcrun simctl launch --terminate-running-process booted "$app"
```
