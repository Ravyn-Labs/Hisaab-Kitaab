# Privacy (draft, describes version 0.1.0; needs owner contact details and review before release)

- Records stay on the device in an encrypted database. There is no account, server, analytics or advertising, and the app has no internet permission.
- The downloadable app cannot read notifications. In builds made from source, notification capture is off by default. When on, it reads notifications only from the bank and wallet apps you choose. For your SMS app, it reads only messages from the senders you add, such as your bank. Before you agree, the known apps and numbers of banks you have accounts at, or whose app is on this phone, are listed and ticked, and you can untick any of them. After that nothing is added for you. Other messages are discarded without being processed. The text is processed in memory and discarded. The app keeps the amount, direction, last account digits, merchant, time, source app, the SMS senders you add and one-way hashes used to spot duplicates.
- A PDF statement is read on the device, in a separate process without permissions or files. It is held in memory only; the document, its text and its password are not kept. Only the rows you import are saved.
- An email or message you share to the app is read on the device and discarded in the same way. Links, pictures and attachments in it are never opened. The app has no access to your mailbox.
- From an alert the app may also keep the balance your bank reported, the fee and the kind of payment. These wait in the review inbox and are not part of backups.
- Receipt photos are chosen with the phone's own picker, so the app never sees the rest of your gallery. A smaller copy without location details is kept in the encrypted database and is not part of backups.
- Reminders and statements about loans are sent only by you, through the app you choose.
- The app can tell whether the apps of the banks it lists are on the phone, and uses this only to show their logos. This is not stored or sent. Other apps are not visible to the downloadable app.
- A reminder to review an alert shows the logo of the bank it came from, but no amount or name. On a locked screen the logo is left out.
- Turning capture off stops reading immediately. Android's own access setting can be revoked separately.
- CSV exports are not encrypted. Backups are encrypted with your passphrase, which is not stored and cannot be recovered.
- "Delete all data" removes the database, its key and settings. It cannot remove files you exported.
- Android cloud backup and device transfer are disabled for this app.
- Optional bill reminders are checked once a day on the device. They never show names or amounts.
- Rules you create store shop names and the last digits of accounts on the device, and are included in encrypted backups.
- Widgets show amounts only if you turn that on. Anyone who can see your home screen can then read them, even with app lock on.
