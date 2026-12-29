# Security

## Reporting a problem

Please do not describe a security problem in a public issue. Open an [issue](https://github.com/Ravyn-Labs/Hisaab-Kitaab/issues/new/choose) that only says you found one, without details, and we will agree on a private way to talk. Never include real bank messages or records. Only the latest version gets fixes.

## How the app protects records

- SQLCipher database; random 256-bit key wrapped by a non-exportable Android Keystore key.
- Backups: AES-256-GCM, PBKDF2-HMAC-SHA256 with 600,000 iterations, authenticated header. Restore validates everything before replacing data in one transaction.
- App lock uses the device's biometrics or screen lock and hides the app from screenshots. It protects the screen, not the key.
- Exported components: the main activity (launcher, plain-text share) the notification listener, which only the system can bind, and the page that sets up a widget.
- PDF statements are untrusted input. An isolated process with no permissions reads them, with limits on size (20 MB), pages (120), words and time (60 seconds). It ends with the job.
- App updates come from the official GitHub release over HTTPS. The app verifies the APK checksum, package and version, and matches its signing certificate to the installed app before handing it to Android.
- Capture prompts never contain amounts, merchants or accounts. They show the logo of the bank, except on a locked screen.

Limits: no protection on a rooted or compromised device; no independent security review has been done; reference
hashes are unkeyed and rely on the database encryption.

## Attack testing (emulator, Android 8.0 and 16)

Checked with a hostile companion app and fault injection; findings fixed and covered by `AttackTest`:
- A malicious app cannot read the database, key, or preferences, bind the notification listener, query providers, or reach non-exported components.
- Malformed launch intents (unknown Parcelable/Serializable extras, oversized text) no longer crash the app.
- Task-affinity hijack (StrandHogg-style phishing) is blocked.
- Corrupting the database header, pages, or WAL does not delete records or crash; the app reports it cannot open and keeps the file.
- Tampered backups (impossible dates, megabyte text, bad currency, duplicate keys/positions) are refused.
- 3,600 random UI events (monkey) and field fuzzing produced no crashes.

Limits unchanged: no protection on a rooted or compromised device; no independent professional audit.
