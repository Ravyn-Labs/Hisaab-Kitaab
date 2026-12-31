# Changelog

## 0.7.8

- During setup, only the banks you choose preselect SMS senders for review. You can untick individual numbers. After setup, bank apps and SMS senders stay independent.
- Improved capture of Askari Bank alerts from 8870. In Settings, select SMS · 8870 and make sure your messaging app shows SMS notifications. Detected payments appear in Review for approval.
- PDF statement imports now handle more date formats, headings split across lines, abbreviated columns and debit or credit markers. The importer stops if the column order changes in a way that could reverse payments.

## 0.7.7

- Choose I lent money or I borrowed money when adding a loan. Open the original transaction or the person’s profile to record full or partial repayments.
- See each loan’s remaining balance and repayment history. Link a matching bank alert to a new or existing repayment without counting it twice.
- Home now pairs Received with Spent. Amounts, dates and labels are more consistent across the app.
- Settings shows the installed version and last successful update check. Capture and backup status are easier to find.
- Added safeguards for unsaved edits, destructive actions and copying hidden amounts.

## 0.7.6

- A red dot on Settings reminds you when an update is available, even after you choose Later or cancel installation.
- Tap Install update at the top of Settings to resume. The reminder clears after you update.
- Use Settings → Help → Check for updates to check immediately, even during the 24-hour reminder pause.

## 0.7.5

- Amounts now show commas as you type, including opening balances, payments, budgets and bill splits. Long pasted amounts are checked without silently dropping digits.
- Turn notification capture back on from Settings after skipping setup or denying access. If Android needs permission, Hisaab Kitaab opens notification access settings.
- Review handles more incoming payments correctly and leaves incomplete or foreign balance and fee figures out of rupee amounts.
- Statement imports flag unreadable balances and dates. Changing the column mapping clears earlier balance adjustments.
- Fixed monthly bill suggestions after short months, long-running weekly bills, savings percentages and spending forecasts after refunds.
- App lock hides widget balances. Backup verification checks the entire saved file, and cancelling the file picker clears the pending passphrase.

## 0.7.4

- Review now recognizes incoming wallet payments such as NayaPay Bill Split repayments, even when the notification title says “paid”. It filters out more requests and reminders and leaves conflicting directions open for you to check.
- Recent activity keeps bank icons with the correct amounts when entries move. Entries with identical timestamps keep a consistent order.
- Check for updates from Ravyn Labs when the app opens. Optional updates can wait, and required updates use Android’s installer after the APK is verified. Install this release manually once to get the updater.

## 0.7.3

- A new opening in place of the still screen: a line runs along the mark while the app starts, closes and fills into the H, and the front goes up like a shop shutter until only the awning of Home is left. "Offline and encrypted" is written below. A tap skips it. It plays when the app is started by its icon, not on coming back to it or from a reminder, widget or shortcut, and not when animations are turned off on the phone. It makes no sound.
- Review shows only what waits for you again, without the capture status on top and the split buttons on every card. A payment is split under "Not a normal payment?" or from its own page after it is saved. Capture status stays in Settings.
- The questions about reminders and bank alerts wait until the opening is over.
- If Android blocks bank alert access for an APK install, setup explains where to find Allow restricted settings and opens Hisaab Kitaab’s App info. The notification access button opens the app’s listener page where supported.
- Setup offers Hisaab Kitaab’s own reminder notifications separately after bank alert access is granted. On Xiaomi, Redmi and POCO, the background autostart and battery guide follows the reminder choice.

## 0.7.2

- Split expenses from Review, a recorded transaction, or a recurring bill. Add people now or later, adjust their shares, and save a Hisaab Kitaab split image to share.
- Remember people and their share amounts for recurring bills. Mark a share paid in full or in part, or link an incoming bank alert to it.
- Save or share a short PDF report for the month selected in Insights, with spending and income charts and a summary of bills and regular payments.
- Review shows notification capture status and the time of the last bank alert. If you skip app notifications or bank alert access, you can choose when to be reminded.
- Refreshed the home-screen widgets, added a setup prompt for the balance widget, and adjusted the date spacing in Home’s Recent activity.

## 0.7.1

- The signed Android download now supports automatic bank alerts. Turn on Notification capture in Settings and grant Android notification access for alerts from your chosen bank apps and SMS senders.
- Detected payments wait in Review for your approval. SMS alerts are read from your messaging app's notifications, with no direct SMS permission.

## 0.7.0

- A payment opens on a page of its own: who, how much and when, with Edit, Receipt and Reverse as buttons and everything else in one list. The category, event and note can be changed there. It replaces the row of small buttons and the old dialog.
- Lists show the logo of the bank a payment went through, from its app on the phone, or its initials, and the time under the name. A payment from a file or typed in for an earlier day has no time.
- Recent activity comes before Coming up on Home.
- The number pad is a light card with larger figures and icons on the categories. Calculator, note and date are on the card; More has the full form, adding another, and Clear.
- Both pans of the scale stay in sight while an amount is typed. The card is lower, the line under the amount takes room only when it says something, and on a shorter screen the scale draws itself a little smaller.
- Home no longer leaves an empty space above Recent activity when nothing is waiting.
- Large buttons give a little when pressed, a missing amount or account shakes once, and the pages of first launch slide in from the side they lie on. Nothing moves when animations are turned off on the phone.
- The number pad has three keys in every row, with 0 in the middle. Making a new category comes after the existing ones.
- Fixed: on a narrow screen, or with a large display size, the names of accounts in first launch were squeezed into one letter a line. The number pad is lower there and no longer covers the balance.
- Bank, microfinance bank and wallet apps on the phone are found and ticked by themselves when capture is set up, also without an account for them. Only such apps can be chosen, and ticking one ticks the bank's SMS senders too.
- Setting up always ends on Home, also when a reminder was tapped before it was finished.
- "Other" is chosen from the start, on the number pad and in Review, so nothing has to be picked before saving. A rule, or what you chose for the same name before, still comes first.
- Reviewing an alert is a short page with the account and category filled in. Refunds, money paid back, borrowed money and transfers are behind "Not a normal payment?".
- Setting up automatic capture is three short pages: what it does, which banks, and the switch in Android.
- The app looks whether the apps of the listed banks are on the phone, only to show their logos. It sees no other apps.
- Xiaomi, Redmi and POCO phones stop apps in the background. On those, right after capture is switched on, the app says which settings to change and opens their page, and Home keeps a short reminder until they are on. The app checks this by itself, so there is nothing to confirm. Other phones are not asked for anything.
- A review reminder shows the logo of the bank it is about, taken from the bank's app on the phone, or its initials. A locked screen does not show it.
- The apps of 36 banks, microfinance banks and wallets are known, so they are offered in advance and their logos show in Review.
- Two payments of the same amount from the same person into two different banks stay two. The bank an alert came from, the account it is about and its reference are compared before anything is called a repeat, joined or matched with an entry. A bank's app and its SMS about one payment still become one.
- The account ending of the person who paid you is no longer taken for your own.
- Each alert suggests the account at its own bank, on the card and in the form. When that is not certain you are asked. It never falls back to cash or to another bank, and what you pick stays.
- Review shows the bank, how it was told, the time, the amount and the person. An ignored alert can be brought back with Undo.
- First launch and Settings show the apps and SMS numbers of your own banks, ticked and ready to change, before you agree to anything. After that nothing is added for you.
- Capture is either On or Off. Connecting, and connecting again after a drop, happen by themselves. Only when Android passes nothing on for about a minute does it say to restart the phone. Turning it back on takes one tap.
- Fixed: capture stayed on "Connecting" after it was switched off and on.
- A bank ticked in Settings is read at once, including an alert of it that is still showing.
- A sender shown with a count, such as 8079 (2), is recognised.
- Bank statements can be imported from PDF, read on the phone in a separate process. Needs Android 15, or an older one with current system modules. Locked files ask for their password. Rows that do not add up are named with their page and row.
- An imported statement marks an account as checked only when every row was read and every balance follows. Nothing is adjusted unless you tick it.
- New mark: a book that makes an H. The icon, notifications, launch screen, widgets and themed icon use it.
- A new install starts in the light theme. Dark and Follow system are in Settings, and existing choices stay.
- The + opens a sheet with Expense and Receive on top and Transfer, Split bill, Lend or borrow and Refund below.
- "Received" for money that came in, "Receive" where you choose it. An entry without a name or a telling category is called "Money received" or by its kind, not "Other".
- Fixed: a form that reached its end jumped up and sprang back.
- Settings are grouped, with About at the end and deleting everything set apart.

## 0.6.0

- Rose is now the default design, with the shopfront Home and the scale for monthly income and spending.
- Existing Island installations can upgrade in place and retain their records.
- The downloadable build supports pasted and shared bank alerts. Automatic notification capture remains available in source builds.

- SMS is the main source for automatic capture, and a bank's app fills in what never comes by SMS. The numbers of 23 banks and wallets are built in. Those of your own banks are shown and added when you switch capture on.
- The scale weighs every transaction by itself again, as it first did. New ones stay on top of the pile.
- Home has Coming up, where subscriptions and bills are set up, and what people owe you and you owe them.
- The + opens the menu again. The number pad has no switch on top, closes when you tap outside it, and starts its categories with Custom, which makes a new one.
- First-time accounts: tap every place you keep money, then type the balances straight down the list. Going back lets you change what was saved.
- Insights shows every report on the page again.
- Home is a shopfront: a striped awning, the scale on its counter, and a tag hanging from each pan with its total. The month title is gone, so the balance sits higher; earlier months are beside Recent activity. The weights work as before.
- The + is a white circle in the middle of the bottom bar. Every screen has the same shop sign on top.
- Home leads with one combined balance: recorded money today in cash, bank and wallets. Tap it for the accounts that add up to it and for what is left out. Available to spend, Per day, days left and the "ahead" or "overspent" lines are gone from Home. The plan is in Insights, Reports.
- Entries dated after today no longer change today's balance, or this month's income and spending, before their day.
- New first launch in three steps that can be left and resumed: start or restore, accounts, automatic capture with a demo. Several accounts can be added at once, and a balance can be left unknown.
- The + opens the number pad directly, with Expense, Income and Transfer on top and an optional description. Categories can be searched, created, renamed and archived without leaving an entry. The account used last is remembered across months.
- Alerts: a second source for a payment you already recorded is offered that entry. A cut-off alert is completed by the full one with the same reference. Sources that disagree, and payments you ignored before, are marked. Clear alerts can be recorded in one tap. A card bill is offered as a payment of the card, not as spending.
- Alerts were measured on real Meezan messages. The account ending, reversals, cash deposits, shop names and charges are now read, and adverts from wallets and telecoms are thrown away. A bank's app and its SMS about one payment become one draft. A payment and its reversal can be cleared together.
- From Android 15 the phone hides a bank's SMS while a sign-in code is unread. The app now says when that happens.
- Insights answers three questions first: what came in and went out compared with the same days of the month before, where it went, and what changed. It can be narrowed to an account or dates. Everything else is under Reports.
- The bottom bar shows where you are with a weight that slides between the four places.
- Icons for categories, entries, alerts, reports and settings. Empty screens show the scale.
- Shorter wording in the whole app. Longer explanations are behind an information icon.

- Home: a shop scale weighs this month's income against your spending. It moves when you add, change or reverse something, and a sentence under the balance says how far ahead or overspent you are. Hidden amounts leave it level and empty.
- Each pan holds one weight per category, account or shop, whichever you choose, with the heaviest at the bottom. A new entry lands on top, then joins its group.
- Tap Income or Personal spending, or a pan, to see what is on it, heaviest first, with each group's share. A shared bill counts only your share. Tap an entry to change its amount, reverse it or see its details.
- Both sides show the difference from the month before, and recent activity is grouped by day.
- The + in the navigation bar opens into a menu. Expense and Income turn it into a number pad, and the scale shows the result while you type. Nothing is recorded until you tap Add, and Undo takes it back. "More details" opens the full form.
- New rose colours in the whole app, with one colour for income and one for spending, and the Anek Latin typeface, which is bundled so the app still needs no internet.
- Alerts: a payment is no longer missed because the message ends with "never share your OTP" or "your complaint will be reviewed". Real codes, payment requests, failed and unfinished payments are still thrown away.
- Alerts now also give the fee, the date and time, what kind of payment it was and the balance your bank reported. Bank emails can be shared to the app; they are read on the phone and not kept.
- The review inbox offers likely matches: the same payment from another channel, something you already typed in, the other half of a transfer between your own accounts, cash from an ATM, or the purchase a refund belongs to. Nothing is joined or recorded until you say so, and links can be undone.
- Balances: start an account from a balance your bank reported, or compare one with your records at that moment. A difference shows what could explain it before offering an adjustment, which never counts as income or spending.
- Bank statements saved as CSV can be imported whole, money in and money out together. The app finds the table, checks that every balance follows from the one before, skips what you already have, and can make the closing balance match without touching income or spending. Importing the same file twice adds nothing, and an import can be undone. PDF statements are not supported.
- Number pad: see what an amount does to your budget and daily figure before you record it. There is a calculator, a quick date, clear, add another, and favourites (hold a category).
- Buttons and keys answer with a light touch, if touch vibration is on in your phone's settings.
- Brokers: send money, confirm that it arrived, record dividends, charges and dated values, and set a monthly target. Money there is kept out of what you can spend. "Free to invest" shows how it is worked out.
- Loans: each one shows what is left, with a due date or installments, and can be repaid, written off or reminded about by itself. A person's whole statement can be shared.
- Insights: savings rate, an estimate for the month, unusual amounts, the yearly cost of regular bills with price changes, and the month played back on the scale.
- Receipt photos on transactions. Backups are checked after saving, and the app reminds you when one is due.
- Recent transactions say "Today" and "Yesterday".
- New, in builds made from source only: notification capture can read bank SMS from senders you add. Other messages are ignored.
- SMS apps that list several unread messages together are read one message at a time, and a message shown again is not added twice.

## 0.4.1

- Adding an entry is quicker: amount, account, date and category sit on one panel with number keys. It suggests the account you used last and puts your most used categories first. "Details" opens the full form with everything kept.
- One colour each for money in (green) and money spent (coral), in lists, categories, budgets and charts. The chart colours are darker and easier to tell apart, also with colour blindness.

## 0.4.0

- New look for the whole app: coloured islands, stones and a new font, in light and dark. Every feature is still there, and how money is recorded and calculated has not changed.
- Home: the balance, the month and your accounts sit on one island, with shortcuts to the review inbox, monthly review, split, lend and bills below it.
- New: six dark looks to choose from in Settings.
- New app icon, widget look and chart colours.
- New, in builds made from source only: notification capture can read bank SMS from senders you add. Other messages are ignored, unread messages shown together are read one at a time, and a repeated one is not added twice.

## 0.3.0

- Months: only months with transactions can be opened, plus the current one. Next month appears only if something is planned in it, and nothing later. Home looks back one year; Insights has older records.
- Home: another month now shows that month's transactions, and cards about today are hidden there.
- Dates: transactions can be dated up to one month ahead and ten years back. Trips, bills and saving plans can be up to a year ahead. Imported rows dated further ahead are reported instead of added.
- Fixed: the keyboard covered "Extra to keep back". Every form is now tested with the keyboard open.
- Closing a form with something typed in it asks first, and so does reversing a transaction.
- Warnings, which never block saving: cash or a wallet going below zero, and a date before the account's starting balance, which could count the money twice.
- Accounts, funds and events cannot share a name, and a refund cannot be dated before the purchase.
- An app left open overnight moves to the new month by itself, and search has a clear button.

## 0.2.1

- Fixed: Google Play Protect could block the download, because the app declared that it can read notifications. The download no longer has that access or the automatic capture setting that used it. Bank messages can still be pasted into the review inbox or shared to the app.

## 0.2.0

First version published for download.

- New: a six-month income and spending chart in Insights. Tap a month to see its exact figures.
- New: spending by category shows each category's share, and its bars are drawn to that share.
- Fixed: some records the app accepted could make its own backup impossible to restore (a mistyped year in an imported file, a rule learned from a very long title, or importing and undoing one file many times).
- Fixed: one bad date no longer makes a whole CSV file fail. Good rows are imported and bad ones are listed.
- Fixed: a negative amount now gets a clear explanation instead of a general error, and very long numbers are reported as too large. ".5" and "5." are accepted.
- Fixed: hidden amounts could still be read in the refund and repayment forms.
- Fixed: messages no longer wait behind an earlier one for up to ten seconds.
- Improved: overdrawn bank accounts and cards in credit can be added with a minus sign. Filters, rules and events say why a range is not valid. A future date is pointed out.
- Improved: a stronger balance header, aligned lists and figures, readable large text, a green selected tab, and no white flash when opening in dark mode.

## 0.1.1

- Security: a malicious app can no longer crash Hisaab Kitaab with a malformed launch intent.
- Security: blocked a task-hijack ("StrandHogg") phishing overlay on Android 8 and 9 by clearing the task affinity.
- Hardened backup restore: files with out-of-range dates, oversized text, bad currencies, or duplicate keys are now refused cleanly instead of reaching the database.

## 0.1.0

First working build: ledger, budgets, import, export, backup, app lock and notification capture.

- Fixed: system navigation buttons were nearly invisible when the app used the dark theme on a phone set to light.
- Fixed: widget layouts used a theme that needs Android 10.
