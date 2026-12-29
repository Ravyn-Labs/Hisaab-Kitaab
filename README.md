<div align="center">

<img src="docs/images/header.svg" width="100%" alt="Hisaab Kitaab. Your money, weighed on a shop scale. A payment drops onto a pan and the scale moves.">

**The private money tracker for Pakistan.** It tracks your money offline and reads your bank alerts on your own phone.

[<img src="docs/download-button.svg" height="52" alt="Download for Android">](https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/latest/download/HisaabKitaab.apk)

[![Release](https://img.shields.io/github/v/release/Ravyn-Labs/Hisaab-Kitaab?label=release&color=A62757)](https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/latest)
[![Build](https://github.com/Ravyn-Labs/Hisaab-Kitaab/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Ravyn-Labs/Hisaab-Kitaab/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-682943?logo=android&logoColor=white)
![Offline ledger](https://img.shields.io/badge/ledger-offline-04585C)
[![Licence GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-682943)](LICENSE)

[Film](#the-film) · [How it works](#from-a-bank-message-to-the-scale) · [Features](#features) · [Install](#install) · [Privacy](#privacy) · [Build](#build-from-source) · [Contribute](#contributing)

</div>

## Launch Video

<img src="docs/images/film.webp" width="100%" alt="The launch film. A bank message opens into a payment, the payment is approved, and it lands on the scale as a weight.">

<div align="center"><b><a href="docs/film/hisaab-kitaab.mp4?raw=true">Download it with sound</a></b> · 33 seconds, 9 MB · The bank, names and amounts are invented</div>

## Why a scale

Track payments and balances on your phone without an account or a live connection to your bank.

It works like the *tarazu* on a shop counter. What you earn goes on one pan, what you spend goes on the other, and you see at a glance which way the month is leaning. It is made for how money moves here: cash, banks, JazzCash and Easypaisa, bills split among friends, and money lent to a cousin.

<img src="docs/images/hero.png" width="100%" alt="Four screens: Home with a scale, adding an expense, a payment, and Home in the dark theme">

<img src="docs/images/awning.svg" width="100%" alt="">

## From a bank message to the scale

<img src="docs/images/journey.svg" width="100%" alt="Four steps. Your bank texts you. The app reads it on the phone, and the message text is thrown away. You approve. It is on the scale.">

Nothing is recorded until you say so, and nothing leaves the phone.

## Features

| | |
|---|---|
| **The scale** | Every payment is a weight that drops onto a pan. While you type an amount, the scale already shows what it would do. |
| **Bank alerts** | Alerts wait in Review with the amount, name and account filled in. |
| **Two taps to add** | Type the amount and save. A category is already chosen, and can be changed later. |
| **All your accounts** | Cash, banks, wallets and credit cards in one balance, with the accounts behind it. |
| **People** | Split a bill, share it as a picture, and see who has paid. Money lent and borrowed, instalments, and reminders you send yourself. |
| **Bank statements** | Import PDF or CSV. They are checked against their own running balance and against what you already have. |
| **Planning** | Budgets, regular bills, savings funds, events and a monthly review. |
| **Insights** | Where the money went, what changed since last month, what is coming, and a PDF report of the month. |

<details>
<summary><b>Everything it does</b></summary>

<br>

**Everyday**
- Expenses, money received, transfers with fees, card payments and refunds linked to what was bought
- Editing with the history kept, undo and reversal, notes, and receipt photos
- Search, and filters by type, account, category, date and amount
- Calculator on the number pad, favourite categories, home screen widgets and launcher shortcuts

**People and shared money**
- Split equally, by amount or by percent, and bills someone else paid for you
- Loans one by one, with due dates, instalments, write-offs and a statement
- Funds for your own goals, and money held for someone else that never counts as yours

**Planning**
- Budgets for each category, and a month that can start on any day from 1 to 28
- Subscriptions and bills with optional reminders, matched to alerts when they are paid
- Rules that remember a category or account for a shop, and say why they did
- Money sent to a broker, dividends and values, kept apart from everyday money

**Your data**
- Encrypted backups, opened again after saving to prove that they work
- CSV export, and import from Notion or any CSV with a preview and undo
- App lock, hidden amounts, light and dark theme

</details>

<img src="docs/images/awning.svg" width="100%" alt="">

## Install

1. On your phone, tap **Download for Android** above or download `HisaabKitaab.apk` from the [official Ravyn Labs release](https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/latest).
2. Open the APK. If Android asks, allow your browser to install apps from this source. If Play Protect offers to scan the APK, let it finish.
3. Tap **Install**. Once installation finishes, you can turn off **Allow from this source** for your browser.

Install updates over your existing copy to keep your records. Uninstalling deletes them, so make a backup first.

### If Google Play Protect shows a warning

Hisaab Kitaab is distributed through GitHub, outside the Google Play Store. It also offers **optional notification access** to pick up bank alerts on your phone. Google may run extra checks on apps from outside the Play Store that request sensitive permissions. You can use Hisaab Kitaab without granting notification access.

**Keep Play Protect on whenever possible.** If it blocks installation or identifies the APK as harmful, stop and [report the exact warning](https://github.com/Ravyn-Labs/Hisaab-Kitaab/issues). Leave personal and banking details out of screenshots. The official APK is signed, and each release includes a SHA-256 checksum you can compare with your download.

<details>
<summary><b>How to turn Google Play Protect off and back on</b></summary>

This setting affects every app on your phone. [Google recommends keeping it on](https://support.google.com/googleplay/answer/2812853). You can allow browser installs or grant notification access separately.

1. Open the **Google Play Store** and tap your **profile picture** in the top right.
2. Tap **Play Protect → Settings** (the gear icon).
3. To pause scanning, switch **Scan apps with Play Protect** off and confirm if prompted.
4. **Turn it back on immediately** after the installation attempt, even if it failed. Return to the same screen, switch **Scan apps with Play Protect** on, then go back to **Play Protect** and tap **Scan**.

</details>

### Automatic bank alerts

In Hisaab Kitaab, open **Settings → Capture and reminders → Notification capture**. Choose your bank apps and SMS senders, then grant **notification access** in Android. New supported alerts appear in **Review** for you to approve. SMS capture needs your default messaging app to show the message in a notification.

Android may restrict notification access for an app installed from a browser. If Android offers **Allow restricted settings** for the official signed APK you trust, follow [Google’s instructions](https://support.google.com/android/answer/12623953) and return to grant notification access. You can also paste or share alerts.

## App updates

After installing a build with the updater, open Hisaab Kitaab to check for new releases. Choose **Install update** to download and verify the signed APK. Android may first ask you to allow app installs from Hisaab Kitaab and will ask you to confirm the update. Optional updates can wait. Major releases and releases that raise the minimum supported version require an update to continue once detected, including after closing and reopening the app.

## Privacy

| | |
|---|---|
| **Internet for updates** | The app checks and downloads official releases from GitHub. Financial records and bank alerts stay on the phone. |
| **No SMS permission** | And no account, no ads and no analytics. |
| **Encrypted on the phone** | SQLCipher, with a key held in the Android Keystore. |
| **Messages are thrown away** | Only the facts of a payment are kept, never the text. |

Read more in [Privacy](PRIVACY.md) and [Security](SECURITY.md). There has been no independent security review yet.

<img src="docs/images/awning.svg" width="100%" alt="">

## Build from source

You need JDK 21 and Android SDK 36.

```bash
git clone https://github.com/Ravyn-Labs/Hisaab-Kitaab.git
cd Hisaab-Kitaab
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # rules, parsing and money
```

`./gradlew connectedDebugAndroidTest` runs the device tests. They delete the app's records, so use an emulator or a spare phone.

To try alerts without a bank, paste this in Review:

```text
Your account ****1234 was debited PKR 1,250.00. Ref TEST-001.
```

## How it is built

Kotlin, Jetpack Compose, Material 3, Room and SQLCipher. Underneath the plain words is a double-entry ledger in whole paisa, so every rupee has a place it came from and a place it went.

```text
app/src/main/kotlin/com/example/hisaabkitaab/
├── domain/      rules without Android: ledger, alerts, budgets, loans, the scale
├── data/        database, repositories, statements, backups
├── feature/     screens
└── platform/    notifications, widgets, reminders, PDF reading
```

Start with the [ledger rules](docs/ledger-invariants.md) and the [decisions](docs/decisions.md). Everything else is in the [documentation](docs/README.md), and what changed in each version is in the [changelog](CHANGELOG.md).

## Status

This is an early version, tested on emulators with invented data. Only Meezan Bank alerts were measured on real messages. Every other bank is read by a general parser, so check each one. See the [supported alerts](docs/supported-alerts.md).

Still to come: Urdu, backups that make themselves, PDF statements on older phones, and tablet layouts.

## Contributing

Ideas, bug reports and bank alert formats are welcome. Start with [Contributing](CONTRIBUTING.md), and never post a real bank message.

## Licence

The code is free software under the [GNU General Public License, version 3](LICENSE). You may use, change and share it, and a version you share must come with its code.

The name, the mark and the launch film stay with the authors, see the [notice](docs/notice.md). Libraries, font and music have [their own licences](docs/third-party.md). Bank names and logos belong to their owners, and the app is not connected to any bank.

<img src="docs/images/awning.svg" width="100%" alt="">

<div align="center">

Made by [Malik Abdullah](https://github.com/malikabdulah) and [Arham Shakeel](https://github.com/arhamshakeel1)

</div>
