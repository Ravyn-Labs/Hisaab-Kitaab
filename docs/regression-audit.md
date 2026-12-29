# Rose 0.7.4 regression audit

Started from `031dca0`. Inputs are synthetic. The first run of `BoundaryStressTest` reproduced 11 failures in 12 tests. The 10,000 seeded split and money round trips passed. IDs below identify the original defects.

| ID | Reproduction | Observed before correction |
| --- | --- | --- |
| 01 | Paste 1 followed by 20,000 groups of ,000 into the money parser | JVM stack overflow instead of a rejected amount |
| 02 | Enter 123,45,678 or mix two- and three-digit middle groups | Invalid grouping silently accepted as money |
| 03 | Resolve 500 weekly bills and reach week 501 | Current bill disappears from outstanding bills and reminders |
| 04 | Record matching payments on Dec 31, Jan 31 and Feb 28 | Next suggestion drifts to Mar 28 |
| 05 | Read a labelled Payment Received alert | Review suggests a debit |
| 06 | Attach USD balance and fee to a PKR payment | Foreign figures treated as rupees |
| 07 | Read a balance ending in 250… | Truncated balance offered as 250 |
| 08 | Replace the middle balance in an otherwise valid statement with text | Statement still verifies |
| 09 | Insert a row with no date and amount 10O between valid rows | Row silently disappears and statement verifies |
| 10 | Two consecutive dates with credits 10 and 20 and balances 110 and 100 | Reversing chronological order hides the error |
| 11 | Opening 100, payment +10, closing 120 without running balances | Check reports no balance instead of mismatch |
| 12 | Select balance-only, then change statement mapping to one with errors | Code inspection found hidden selection could still authorize an adjustment |
| 13 | Income of one paisa and spending of Rs 300,000 | Insights shows +100% savings after an integer conversion overflows |
| 14 | Spend Rs 100 then receive a Rs 90 refund | Forecast shows negative daily spending and can project a negative month |
| 15 | Type 10000000000 on the Home pad | Final zero silently dropped, leaving a tenth of the intended amount |
| 16 | Run MonthlyReportTest before PdfImportTest | Two generated report files trigger a false cache-leak failure in P05 |
| 17 | Tap Notification capture after skipping setup | The switch stays Off while the confirmation appears below a long source list. With Android access revoked, tapping the switch can disable capture instead of opening access settings |
| 18 | Cancel the backup file picker after entering a password | Pending password array remains in the view model |
| 19 | Verify a saved backup returned by a document provider | Unbounded read and comparison by entry count alone can accept a different valid backup with the same count |
| 20 | Enable App lock after enabling amounts on widgets | Home screen can still expose balances despite the lock |
| 21 | Paste a very long amount with leading zeros | Some forms silently take the first 16–24 characters and could store a different amount |
| 22 | Switch off capture or change the default messaging app while a queued SMS waits for the database | Code inspection found the source was not checked again after the database opened |
| 23 | Full lint after the changes | Lint flagged a compressed local function in PeopleUi as suspicious indentation |

## Changes and coverage

- Money and dates (01–04, 13–15, 21). Bound work before parsing grouped amounts, check grouping consistently and preserve the last digit on the Home pad. Avoid overflow in savings rates and negative daily projections after refunds. Include dues after the first 500 occurrences and retain a consistent monthly anchor. BoundaryStressTest covers 10,000 seeded monetary round trips and 4,001 monthly date windows.
- Alerts and consent (05–07, 17, 22). Separate labelled incoming payments from outgoing ones. Exclude foreign and incomplete balance or fee figures. Settings keeps the confirmation visible above the keyboard and opens the listener settings when consent already exists. Recheck the source after opening the database and skip malformed notifications without logging the content.
- Statements (08–12). Preserve date order, flag unreadable balances and incomplete rows, and compare printed opening and closing balances. Reset the balance-only choice when the mapping changes and reject an unsafe adjustment at import time.
- Private data (18–20). Clear pending password arrays on cancellation and replacement. Protect password dialogs from screenshots, clear temporary key and backup buffers, and verify saved backups byte for byte with bounded reads. App lock hides amounts in the widget. An export or image the user deliberately shares remains accessible to its recipient.
- Test isolation and lint (16, 23). Clean up generated report fixtures, check for newly leaked PDF files and expand the split name handler for lint.
- Live amount formatting uses display separators only. AmountGroupingTest checks 720 signed and fractional editing combinations, including every cursor position. Percentages are excluded.

## Scope

Use a disposable emulator only. Screen tests erase the test installation’s app data. The baseline Android 16 run had 218 passes, one PDF fixture failure and two skipped cases (optional demo seeding and external PDF fixtures). The baseline excludes subsequent fixes. No signing key or real bank records were used. This is a functional and defensive review, not an independent security certification.

## Post-fix verification

- 185 JVM tests passed with no skips. The optimized unsigned release and debug builds passed. Debug lint reported zero errors and 66 warnings.
- 102 distinct Android 16 device tests passed across two targeted runs. Of the first 86, 84 passed and two skipped. A further 18 passed including the skipped onboarding permission test after reproducing its permission precondition. The optional external statement fixture test was unavailable. Synthetic PDF parsing, corrupted input, cancellation, report rendering and restoration tests passed. The complete device suite was run on the baseline only.
- Reproduced the notification recovery scenario on an emulator. Verified cancellation, retry after denial, permission grant, revocation, re-entry to Android settings and app-level disable. Manufacturer-specific restrictions still need a physical phone check.
- Checked the merged release manifest for disabled cleartext and platform backup, isolated PDF service, non-exported providers and expected component permissions. Checked APK filenames for accidental ledger, backup and signing files. No live user data, external penetration testing or production publication.
