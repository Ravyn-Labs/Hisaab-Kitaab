# Ready for Google Play?

Checked on 28 December 2026. **Not yet.** The app itself is close; the open points are decisions, accounts and texts that only the owner can provide. Nothing was uploaded.

## Two builds

| | Release | Debug |
|---|---|---|
| Reads notifications | No. The listener is not in the package | Yes, after the user agrees |
| Sees which apps are installed | No | Yes, launcher apps only, to offer them as sources |
| Paste, share, type in, CSV and PDF import | Yes | Yes |
| For | Everyone | Testing only |

## Permissions in the release package

`POST_NOTIFICATIONS`, and small ones added by the reminder check and the fingerprint lock: `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `USE_BIOMETRIC`, `USE_FINGERPRINT`. The GitHub build also uses INTERNET and REQUEST_INSTALL_PACKAGES for its update flow. A future store build can use that store’s update mechanism.

## Checklist

| Point | State |
|---|---|
| Target API | 36. [Required](https://support.google.com/googleplay/android-developer/answer/11926878) for new apps since 31 August 2026 |
| Application ID | **Open.** `com.example.hisaabkitaab` is provisional and Play refuses `com.example`. It cannot change after the first upload, and changing it makes a new app: people move their records with an encrypted backup |
| Who owns the listing | **Open.** The company or a person, with a verified developer account |
| Signing | **Open.** Use Play App Signing with a new upload key kept off GitHub. The AAB built here is unsigned |
| Version | `versionCode` 5, `versionName` 0.3.0. Raise both before an upload |
| Privacy policy | The text is in `PRIVACY.md`. **Open:** a public address for it, contact details, and a link inside the app |
| Data safety form | No data collected or shared by the release build. Answer it again if capture is ever included |
| [Financial features declaration](https://support.google.com/googleplay/android-developer/answer/13849271) | **Open.** Needed from every developer, also for testing tracks. This is a personal record; it moves no money and gives no loans |
| Content rating, target audience | **Open.** Forms in Play Console |
| Store icon | A 512 by 512 picture was made from the mark. No trademark search has been done |
| Screenshots | Made with invented data |
| Tester access | No sign-in is needed |
| Bank names | Shown as text and initials. No logos are bundled and no partnership is claimed |

## If capture should go into a Play build

It is a separate decision, not a switch to turn on quietly.

1. Notification access is sensitive. The app already explains it [before asking](https://support.google.com/googleplay/android-developer/answer/11150561), shows exactly what is read and works without it.
2. The privacy policy, the Data safety answers and the store description have to say that alerts are read on the phone and discarded.
3. The launcher query should shrink to the four listed bank apps, so the app no longer sees the others.
4. Test on real Xiaomi, Samsung and Pixel phones first.
5. Expect a review by Google. Approval cannot be promised.

## Play Protect

The report was that a friend saw something about Play Protect. The exact words, the phone and the installed file are not known, so **the cause is unresolved**. What is known:

- Every build declares notification access since 0.7.1. Google blocks such apps when they are downloaded from a browser in some countries, and Android may keep that access locked for apps installed from a file.
- The release build names the listed bank apps under `queries`, only to show their logos. It does not ask to see all apps, so no declaration is needed for that.
- Without that access the app may still show the ordinary notice for an app from an unknown developer.
- Nothing here hides access, changes the app's identity or asks people to switch Play Protect off.

To find out: send a photo of the message with private details covered, the phone model, the Android version and which file was installed.

## Suggested internal test

Ten people for two weeks on the release build: two each with Xiaomi, Samsung and Pixel, the rest with whatever they own, one with large text and one with TalkBack. Ask them to add a week of spending, import one statement, make a backup and restore it.
