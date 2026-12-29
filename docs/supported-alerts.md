# Alert support

| Source | Status |
|---|---|
| Meezan Bank SMS | **Observed.** 877 real payments read, see [the capture report](capture-report.md). Still reviewed by the user. |
| Other banks and wallets, including JazzCash, Easypaisa and SadaPay | **Unverified.** A general parser may recognise alerts; every result needs review. |
| Pasted or shared text | Generic parser, always reviewed. |
| SMS inbox | Not supported. No SMS permission. |
| SMS notifications | The main source, after opting in. Reads messages from known bank numbers (see [SMS senders](sms-senders.md)) and senders the user adds; the default SMS app cannot be selected as a whole. Generic parser, always reviewed. On Android 15 and later, the system hides a whole conversation from the app while its notification contains a one-time code, so alerts after a code can be missed until it is cleared. |

Tests in this repository use invented messages only. A format becomes "verified" after testing redacted, consented samples on a real device.

## By channel

| Channel | Automatic? | Build |
|---|---|---|
| App notification | Yes, from apps the user picks | Every build since 0.7.1 |
| Bank SMS | Yes, from its notification and from senders the user adds | Every build since 0.7.1 |
| Email | No. A mail notification shows only the start, so the email is shared or pasted | Every build |
| CSV statement | No. The user opens the file | Every build |
| PDF statement with text | No. The user opens the file. Android 15 and later, or Android 12 to 14 with current system modules | Every build |
| Scanned PDF, spreadsheet | Not supported. CSV is suggested | |

PDF import was tested with invented statements only. No real bank's layout has been tried.
