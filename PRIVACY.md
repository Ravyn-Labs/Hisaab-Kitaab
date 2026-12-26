# Privacy (draft, describes version 0.1.0; needs owner contact details and review before release)

- Records stay on the device in an encrypted database. There is no account, server, analytics or advertising, and the app has no internet permission.
- The downloadable app cannot read notifications. In builds made from source, notification capture is off by default. When on, it reads notifications only from apps you choose. For your SMS app, it reads only messages from known Pakistani banks and wallets, which you can turn off, and from senders you add. The sender is checked first, so the text of any other message is never read. If another short code writes, only its number is noted, so you can choose to trust it. The text is processed in memory and discarded. The app keeps the amount, direction, last account digits, who was paid or who paid and their bank, how the money moved, the fee, your balance after, time, source app, the SMS senders you add and one-way hashes used to spot duplicates.
- Turning capture off stops reading immediately. Android's own access setting can be revoked separately.
- CSV exports are not encrypted. Backups are encrypted with your passphrase, which is not stored and cannot be recovered.
- "Delete all data" removes the database, its key and settings. It cannot remove files you exported.
- Android cloud backup and device transfer are disabled for this app.
- Optional bill reminders are checked once a day on the device. They never show names or amounts.
- Rules you create store shop names and the last digits of accounts on the device, and are included in encrypted backups.
- Widgets show amounts only if you turn that on. Anyone who can see your home screen can then read them, even with app lock on.
