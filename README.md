<div align="center">

<img src="docs/images/icon.svg" width="104" alt="">

# Hisaab Kitaab

**Your money, weighed on a shop scale.**

A private money tracker for Pakistan. It works fully offline and reads your bank alerts on your own phone.

[![Build](https://github.com/Ravyn-Labs/Hisaab-Kitaab/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Ravyn-Labs/Hisaab-Kitaab/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-A62757?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-682943?logo=kotlin&logoColor=white)
![No internet permission](https://img.shields.io/badge/internet%20permission-none-04585C)

[<img src="docs/download-button.svg" height="52" alt="Download for Android">](https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/latest/download/HisaabKitaab.apk)

[Features](#features) · [Install](#install) · [Privacy](#privacy) · [Build](#build-from-source) · [Contribute](#contributing)

<img src="docs/images/hero.png" alt="Four screens: Home with a scale, adding an expense, a payment, and Home in the dark theme">

</div>

## Why

Most money apps want an account, an internet connection and access to your bank. Hisaab Kitaab wants none of them. What you earn goes on one pan of a tarazu, what you spend goes on the other, and you see at a glance which way the month is leaning.

It is made for how money moves here: cash, banks, JazzCash and Easypaisa, bills split among friends, and money lent to a cousin.

## Features

| | |
|---|---|
| **The scale** | Every payment is a weight that drops onto a pan. While you type an amount, the scale already shows what it would do. |
| **Bank alerts** | Alerts wait in a review list with the amount, name and account filled in. Nothing is recorded until you say so. |
| **Two taps to add** | Type the amount and save. A category is already chosen, and can be changed later. |
| **All your accounts** | Cash, banks, wallets and credit cards in one balance, with the accounts behind it. |
| **People** | Split bills, money lent and borrowed, instalments, and reminders you send yourself. |
| **Bank statements** | Import PDF or CSV. They are checked against their own running balance and against what you already have. |
| **Planning** | Budgets, regular bills, savings funds, events and a monthly review. |
| **Insights** | Where the money went, what changed since last month, and what is coming. |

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

## Install

1. On your phone, tap **Download for Android** above.
2. Open the file. Android asks once to allow installs from your browser.

The app is not on the Play Store, so Android may say that it does not know the developer. New versions install over old ones and keep your records. Removing the app deletes them, so make a backup first.

### Automatic bank alerts

In Hisaab Kitaab, open **Settings → Capture and reminders → Notification capture**. Choose your bank apps and SMS senders, then grant **notification access** in Android. New supported alerts appear in **Review** for you to approve. SMS capture needs your default messaging app to show the message in a notification.

Android may restrict notification access for an app installed from a browser. If Android offers **Allow restricted settings** for the official signed APK you trust, follow [Google’s instructions](https://support.google.com/android/answer/12623953) and return to grant notification access. Play Protect may warn or block installation on some devices. You can also paste or share alerts.

## Privacy

- **No internet permission.** The app cannot send your data anywhere. You can check this in the [manifest](app/src/main/AndroidManifest.xml).
- **No SMS permission**, no account, no ads and no analytics.
- **Encrypted on the phone** with SQLCipher and a key held in the Android Keystore.
- **Messages are thrown away.** Only the facts of a payment are kept, never the text.

Read more in [Privacy](PRIVACY.md) and [Security](SECURITY.md). There has been no independent security review yet.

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
domain/      rules without Android: ledger, alerts, budgets, loans, the scale
data/        database, repositories, statements, backups
feature/     screens
platform/    notifications, widgets, reminders, PDF reading
```

| Read this | For |
|---|---|
| [Handoff](HANDOFF.md) | Where things are and what is left |
| [Decisions](DECISIONS.md) | Why it works the way it does |
| [Ledger rules](docs/ledger-invariants.md) | What must always be true of the books |
| [Supported alerts](SUPPORT_MATRIX.md) | Which banks and channels are read |
| [Test results](docs/qa-2026-12-28.md) | What was tested, and what was not |
| [Changelog](CHANGELOG.md) | What changed in each version |

## Status

This is an early version. It is tested on emulators with invented data. Only Meezan Bank alerts were measured on real messages; every other bank is read by a general parser, so check each one.

Still to come: Urdu, backups that make themselves, PDF statements on older phones, and tablet layouts.

## Contributing

Ideas, bug reports and bank alert formats are welcome. Start with [Contributing](CONTRIBUTING.md), and never post a real bank message.

Made by [Malik Abdullah](https://github.com/malikabdulah) and [Arham Shakeel](https://github.com/arhamshakeel1).

## Licence

No licence has been chosen yet, so all rights stay with the authors. The Anek Latin font is under the [SIL Open Font License](licenses/AnekLatin-OFL.txt). Bank names and logos belong to their owners; the app is not connected to any bank.
