# How well alerts are read

Measured on 26 December 2026. Real messages were read with permission by a script that kept them in memory only. Only totals and masked structures left it. No real message, name, number or amount is in this repository.

## Real messages, one bank

Meezan Bank SMS (sender 8079). 879 messages about money, of which 877 are payments. The right answer was worked out from the wording by a separate script. Messages with sign-in codes were not opened.

| Read correctly | Before | After | After, newer half only |
|---|---|---|---|
| Recognised as a payment | 877 of 877 | 877 of 877 | 440 of 440 |
| Amount | 877 of 877 | 877 of 877 | 440 of 440 |
| Money in or out | 847 of 877, the rest left open | 877 of 877 | 440 of 440 |
| Account ending | 505 of 868, the rest left open | 868 of 868 | 432 of 432 |
| Reference | 854 of 854 | 854 of 854 | 427 of 427 |
| Fee | 61 of 61 | 61 of 61 | 40 of 40 |
| Date and time | 877 of 877 | 877 of 877 | 440 of 440 |
| Kind | 648 of 800 | 800 of 800 | 403 of 403 |
| Shop or person | 294 of 770 (185 wrong) | 762 of 770 (none wrong, 8 blank) | 381 of 386 found |

The last column was looked at only for its totals. Shop names were improved on the older half. The other changes were made after seeing the structures of the whole set, so only the names are a strict test on unseen messages.

Neither version ever read a wrong amount or a wrong direction.

## Adverts that must not become entries

276 real adverts and service messages from wallets and telecoms that mention rupees.

| | Before | After |
|---|---|---|
| Kept as a payment by mistake | 148 | 0 |

These messages were also used to write the rules, so expect a few new kinds to slip through. They would wait in Review, never in the records.

## By institution

| Institution | What was seen | Evidence |
|---|---|---|
| Meezan Bank, SMS | Card and online purchases, transfers in and out, Raast, ATM, bills, charges, cash deposits, reversals | Observed, 877 payments |
| Meezan Bank, app notification | One transfer in. Same wording as the SMS, no transaction ID, shown in full | Observed, 1 |
| Other wallets, SMS | A few bundle purchases, a cashback and transfers in | Observed, about ten |
| Other banks and wallets, brokers | None | Invented examples only |

No observed payment message states a remaining balance. Reading balances is therefore tested with invented messages only.

## Delivery on Android

Parsing is one thing, receiving is another. Tried on an Android 16 emulator with invented messages and a stand-in SMS app.

| Case | Result |
|---|---|
| One SMS, app in the background | Received |
| Several messages in one conversation, long messages | Each read once |
| Same notification posted again | Ignored |
| Listener switched off and on again | What is still showing is read |
| After a restart, app not opened | Received |
| Sender not approved | Never read |
| **A sign-in code is unread in the same conversation** | **Android hides the whole conversation, payments too.** The app says so in Review and offers to paste |
| Killing the app's process | Android kept it running for the listener, so this was not tried |

A bank's own app is the better source where there is one: each alert is its own notification, so a code does not hide the others.

Emails are never read by themselves. They can be shared or pasted.

## One payment told twice

- Two alerts with the same reference are one payment.
- Two sources that agree on amount, direction, account ending and the minute stated in the message are joined. Each source can tell about a payment once, so two purchases in one minute stay two.
- Anything less is only offered. Of 31 real pairs of equal amounts within ten minutes, 30 had different transaction IDs and were two payments.
- A reversal carries the reference of the payment it undoes (28 cases), so the app can clear both or refund the right one.
