# Decisions

| # | Decision | Reason |
|---|---|---|
| 1 | compileSdk/targetSdk 36, Compose BOM 2026.06.01, core 1.18.0 | (also lifecycle 2.10.0) Newest set whose AAR metadata allows compileSdk 36. Later Compose and core releases require platform 37. Revisit before release. |
| 2 | Money is a signed `Long` in minor units; input is parsed with `BigDecimal` and excess precision is rejected | No binary floating point and no silent rounding. |
| 3 | Debit-positive balanced postings, built only by `PostingFactory` | One place enforces type rules; `Entry` refuses to exist unbalanced. |
| 4 | Corrections append a reversal plus a new version, both dated on the original accounting date | Totals for the original period become correct and history is kept. Consequence: an as-of report for a past date changes after a correction, so reconciliations must be marked stale. |
| 5 | Accounting date is stored as an epoch day, separately from the optional instant | Time zone changes cannot move an entry to another period. |
| 6 | Period start day limited to 1–28 | Avoids end-of-month clamping rules. |
| 7 | SQLCipher database; random 256-bit key wrapped by a non-exportable Keystore key without user authentication | Background capture must be able to store encrypted drafts. App lock protects the UI, not the key. A rooted or compromised device is out of scope. |
| 7a | The database key is passed to SQLCipher as a raw key | It is already uniformly random; PBKDF2 stretching added delay to every connection and no security. |
| 8 | If the database exists but its key does not, opening fails with an explanation | Generating a new key would orphan financial records. |
| 9 | No INTERNET or SMS permission | Core features are local; SMS is a separate P2 policy milestone. |
| 10 | Manual dependency wiring in `HisaabApp`, one Gradle module | Small graph; Hilt adds build cost without benefit yet. |
| 12 | Capture never offers one-tap posting | No bank format is verified, so every detection needs review. |
| 13 | A person is a pair of ledger accounts (owes me, I owe), with one running balance per direction | Outstanding amounts are derived from postings and cannot drift. Per-bill claims and due dates would need a claim table; deferred. |
| 11 | Refunds reduce spending in the period they are received | Prior periods are not rewritten silently. |
| 14 | A reconciliation stores the account's posting count up to its date | History is append-only, so any later change to that period changes the count, even when the balance ends up the same. |
| 15 | A balance difference is refused unless the user gives a reason for an adjustment | Never adjusts silently; the adjustment posts to equity, not income or spending. |
| 16 | Archived accounts stay in totals | Archiving must not make money disappear. |
| 17 | Hidden amounts are replaced in the UI text itself | Screen readers do not announce them either. |
| 18 | Repayment and refund limits are read inside the posting transaction | A screen's copy can be stale; concurrent repayments cannot over-settle. |
| 19 | Reversing or shrinking an entry is refused while later repayments or refunds need it | Otherwise a person could "owe" a negative amount or a refund could exceed its purchase. |
| 20 | The two directions with one person are never netted | Offsetting debts is the user's decision, not an assumption. |
| 21 | An alert equal to an outstanding debt only suggests the person | An equal amount does not prove identity. |
| 22 | A refund keeps the category it was recorded under if the expense is later recategorised | Changing it silently would rewrite another period. |
| 23 | A fund balance is derived from allocations plus entries tagged with the fund | Reversals and corrections adjust funds without extra bookkeeping, and nothing can be consumed twice. |
| 24 | A fund cannot go below zero, and money cannot be set aside twice | Spending more than a fund holds needs an explicit choice first. Ordinary spending can still leave funds under-backed; that shows as a shortfall. |
| 25 | Money held for others is a ledger obligation | It is excluded from income, spending and available money. |
| 26 | All card debt is subtracted from available money | A card purchase from a fund lowers the fund and raises the debt; repaying lowers cash and the debt. Available stays the same throughout. |
| 27 | The overall budget caps the daily figure only when the chosen end date is within the current month | This month's budget says nothing about later days. |
| 28 | Unpaid bills due by the chosen date are subtracted from available money, less what their own fund already holds | The same money is not kept back twice. Expected income is never added. |
| 29 | A due date is paid only while its linked entry is effective | Reversing a payment makes the bill due again with no extra bookkeeping; correcting it does not. |
| 30 | Due dates are counted from the first date, not the previous one | An item due on the 31st returns to the 31st after a short month. |
| 31 | Reminders use one inexact daily WorkManager check around 9:00 | No exact alarms or foreground service. Its network-state and foreground-service permissions are removed; wake lock and boot-completed remain. |
| 32 | Suggestions need three monthly or four weekly entries with the same name, steady gaps and amounts within about 10% | Conservative and explainable; dismissed ones are remembered. |
| 33 | Rules only suggest; there is no automatic confirmation | The spec allows it only for verified, high-confidence formats, and none is verified. |
| 34 | The most specific rule wins per field; equally specific rules that disagree leave it blank | Predictable, and a wrong guess is worse than an empty field. |
| 35 | A prefix rule matches only at a word boundary | "car" must not match "careem". |
| 36 | Applying a rule to past entries posts corrected versions in one transaction | History is kept and either all change or none do. Undo lasts until the app closes. Entries on archived accounts are skipped. |
| 37 | Event membership is a link beside the ledger, keyed by the logical event | It survives corrections, allows one event per entry, and does not disturb balance checks or closed months. |
| 38 | Refunds count in the event of the expense they belong to; repayments do not change event totals | An event shows what it cost, not who has settled up since. |
| 39 | Closing a month stores figures and an entry count, and locks nothing | A later change is detected by the count. Closing again adds a version and keeps the old one. |
| 40 | Widgets use RemoteViews, hide amounts by default, and respect "Hide amounts" | They sit outside the app lock. No extra library is needed. |
| 41 | Widget buttons open the app instead of recording anything | The app lock still applies. |
| 42 | Every read of an incoming intent's extras is wrapped against BadParcelableException | A hostile app could otherwise crash the app on launch by planting an unknown class in the intent. |
| 43 | The app clears its taskAffinity | Stops another app from reparenting a phishing activity into Hisaab Kitaab's task (StrandHogg). |
| 44 | Backup restore bounds dates, text length, currency and key uniqueness before writing | A tampered file is refused as invalid, never left to a database constraint to reject mid-restore. |
| 45 | Restore limits are wider than anything the app can create, and a device test proves it | A backup the app itself refuses is the worst failure a finance app can have. |
| 46 | CSV columns may hold some unreadable dates; with any present, day-first and month-first are both offered | One typo should not block a file, but the date order is still never guessed. |
| 47 | Releases are signed on the owner's computer and the signed APK is committed; CI only publishes it | The signing key never leaves that computer. Updates need the same key. |
| 48 | Until 0.7.1: the release build cannot read notifications; only debug builds can | Play Protect blocks browser downloads that declare it. Pasting and sharing cover the same need without the access. |
| 49 | Months without records are skipped, not shown empty | Paging through empty months tells the user nothing. The chart still shows gaps between used months, so time is not distorted. |
| 50 | Unlikely entries get a warning, never a refusal | A person may really have more cash than they recorded. |
| 51 | SMS notifications are read only from senders the user types in, matched on the whole name | Bank SMS are useful, but the SMS app also holds personal messages. Matching part of a name would let look-alike senders in. |
| 52 | From a notification that joins unread SMS, only the newest is read | Read as one text, their amounts mix, and a login code hides the alerts after it. Each message was posted by itself first. |
| 53 | A sentence that warns about sharing a code is set aside only when it holds no digits | "Never share your OTP" ends many real payment alerts. A sentence with digits could hold the code itself, so the whole message is dropped. |
| 54 | A matching amount is only offered as the same payment | Two equal purchases in one shop are normal. A wrong merge hides money; a wrong offer costs one tap. |
| 55 | A reported balance is compared at the time the bank gave it, and later entries are kept | Comparing it with the balance at the end of the day would count the afternoon twice. |
| 56 | An account number's last digits alone never choose an account | Two cards can end alike. The account is filled in only after a payment from that source was recorded against it. |
| 57 | A statement import adjusts the start, not the end | The gap belongs to the time before the statement. Undoing the import takes the adjustment back too. |
| 58 | Money sent to a broker goes through an account of its own until it arrives | It is counted once at every moment and is never spending. What does not arrive is a charge. |
| 59 | Writing off a debt is posted against equity | No cash moved, so neither income nor spending may change. |
| 60 | What is left of each loan is worked out, not stored | It always adds up to the person's total, whatever is edited or reversed. |
| 61 | Replaced by 72 | |
| 62 | A new database version for every shape that was ever pushed | A build with the older shape would refuse to open its own records. |
| 63 | The combined balance counts entries dated up to today, in cash, bank and wallet accounts | It answers "what do I have now". A planned payment has not happened yet. Every screen and the widget use `Figures.kt`, so the words always mean the same. |
| 64 | A balance that was never given is unknown, not zero | A new account with nothing typed in would otherwise make the total look complete. |
| 65 | An alert may match an entry made from another alert only when it came from another source or is the other side of a transfer | Twice from one source is two purchases. |
| 66 | Bank names are shown as initials, not logos | The logos belong to the banks and no permission was given. |
| 67 | An alert needs a sign that something happened: an account, a reference or what is left | Adverts name prices. More than half of the real ones looked like payments to the older rules. |
| 68 | Two sources are joined without asking only when they state the same minute, account, amount and direction | Equal amounts minutes apart were nearly always two payments. |
| 69 | A conversation Android has hidden is reported, not worked around | The protection keeps sign-in codes safe. |
| 70 | The room under the pans is kept for the lowest a pan can go | The tags follow the scale, and nothing below may jump when it tips. |
| 71 | An amount shrinks as far as it must to fit its tag | With very large text it once disappeared and left only "Rs.". |
| 72 | The scale draws one weight per transaction, not one per group | The owner prefers the original. Entries too light to see are still drawn as one, so the pile never looks heavier than it is. |
| 73 | A saved opening balance can be put right only while the account has nothing else in it | After that a difference is an adjustment, with a reason. The old opening is reversed, never changed. |
| 74 | SMS is the main source and a bank's app fills in | SMS says the most and was measured on real messages. Apps are kept because banks may send app alerts in place of SMS for payments made in their app. |
| 75 | An app alert is kept at once, but its prompt waits two minutes | Holding the alert itself in memory could lose it. The SMS joins it in that time, so one payment asks once. |
| 76 | A bank's number is on by default only when the bank itself published it or its alerts were seen; numbers from public lists are offered unticked | A wrong number would read somebody else's messages. |
| 77 | Two alerts are compared by bank first. Different known banks, different account endings or different references of one bank can never be one payment | An equal amount, name, minute or even reference happens by chance. Joining two real payments loses money from the records; asking costs a tap. |
| 78 | The bank of an SMS is kept as a suffix of the draft's existing `template` field | Every bank's SMS arrives through one SMS app, so the source cannot tell them apart. This needs no new database version, and drafts are not in backups. Older drafts have no suffix and count as unknown. |
| 79 | A bank's app is known only by its exact package |  A label can be copied. Other apps can still be chosen by hand. |
| 80 | A renamed account no longer names its bank, so the user is asked once and the answer is remembered by ending | Keeping the link through a rename needs a new column. That waits for a decision. |
| 81 | Capture sources are suggested, ticked, until the user agrees, and never added afterwards | What is read has to be what was agreed to. An update must not start reading something new. |
| 82 | A prompt that waits for an SMS leaves the draft's id and the time in the capture settings | Otherwise it is lost when Android ends the process in those two minutes. Nothing about the payment is stored there. |
| 83 | A dropped listener is asked for again four times, further apart, and then when the app is opened | Android documents `requestRebind` for this. Polling or a permanent service would cost battery and need more permissions. |
| 84 | PDFs are read with Android's own reader, in an isolated process, from memory | No library and no copy on disk. Android 14 and older without the system module cannot do it and are told to use CSV. |
| 85 | A statement's columns are rebuilt from positions, never from the order of the text | The order in a PDF is arbitrary. What does not fit is shown as a problem row. |
| 86 | Only a statement that was read completely and adds up can mark an account as checked | A closing balance alone proves nothing when rows are missing. |
| 87 | The left page of the mark runs one unit under the right one | Two edges that only touch show a hairline at some sizes. |
| 88 | The pages for autostart are opened by their known names, with the app's page in Android's settings behind them | Makers publish no official way and move these pages between versions. Where a name no longer works, the user still lands close by. |
| 89 | Xiaomi's autostart is read through its own unofficial class, then through app permission number 10008. A switch nobody touched counts as off | There is no official way, and asking the user to confirm was a needless step. It only reads. A version that does not answer is called unknown, never on, and is asked about once. |
| 90 | A reminder shows the bank's logo but no name, amount or person, and nothing of the bank on a locked screen | The owner asked for the logo. The bank's own app supplies it, so none is bundled. |
| 91 | An app is listed for a bank only when its Play listing names that bank as the publisher | Checked on 28 December 2026. digiBOP and ZTBL were left out because their publisher was not clear. |
| 92 | Only Xiaomi, Redmi and POCO phones are shown the background settings | The owner reports that other phones work without them, and a needless request worries people. A lost connection still shows in Settings on every phone. |
| 93 | A payment's time is the time in the alert, else when it was first written down, and only if that was on the day itself | An invented time is worse than none. Files give a date only. |
| 94 | "Other" is the starting category instead of the one used last | The owner wants no choice before saving. The last category was often wrong without being noticed; Other is easy to find and change later. |
| 95 | The release manifest names the bank apps it may see | Needed to show their logos. Each app is named by itself; asking to see all apps would need a permission Play reviews. |
| 96 | An alert matched by a rule with a fund opens the full form | A fund can turn a payment into money held for someone else, which the short page cannot show. |
| 97 | Only large buttons, a refused entry, the pages of first launch and its last tick move. Number keys, rows, lists and tabs do not | What is used many times a day should answer at once. The scale is the one thing meant to be watched. |
| 98 | Only apps of listed banks and wallets can be chosen for capture. Those installed are ticked before the user agrees, never afterwards | The owner asked for it. Other apps carry no payments and personal messages. A bank that is missing from the list is read by its SMS until it is added. |
| 99 | Connecting is not shown, and a connection is remembered while capture is off | Android calls once when it connects. Forgetting that made the app wait for a call that never came. A lasting failure is still said, because a switch that is on and does nothing would hide missing payments. |
| 100 | The opening plays on a start by the icon only, has no sound, and closes once Home is built behind it | The owner chose the line and its caption. Nothing that was asked for directly waits for it. Building Home takes the same thread as drawing and would make the movement stutter. |
| 101 | The caption stands at the foot of the opening from the start, as a picture Android shows by itself | Under the name it would come too late to be read without a longer wait. |
| 102 | Review has no capture status and no split buttons on its cards | The owner wants Review as it was: only the payments. Both are still one or two taps away. |
| 103 | Read “sent you” and “you sent” alongside the account owner's side, before single words | Wallet titles can say “paid” when someone else paid the user. Conflicting roles leave the direction open for review. |
| 104 | Recent activity keeps each row with its entry and each loaded icon with its bank. Entry ID breaks exact time ties. | A new first row can otherwise inherit the wrong icon. Identical timestamps also need a consistent order across list sizes. |
| 105 | Check for official GitHub releases when the app opens | The updater is the only network client. The ledger and bank alerts stay on the phone. |
| 106 | Only the banks chosen during initial account setup preselect their SMS senders for review. This supersedes the defaults in 76, 81 and 98. | Installed apps never grant access. The user can untick numbers before confirming. After setup each app and sender stays independent, including when accounts or installations change. |\n