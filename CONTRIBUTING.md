# Contributing

Thank you for helping. Bug reports, bank alert formats and small fixes are all welcome.

## Before you start

- For anything larger than a fix, open an issue first, so the idea can be agreed on before you spend time on it.
- Read [the promises the app makes](docs/handoff.md#promises-the-app-makes). A change that breaks one of them is not accepted, however useful it is.

## Never share real financial data

Use invented names, amounts and account numbers in issues, tests and pictures. To report an alert that is read wrongly, replace every name, number and reference, and keep the wording and punctuation as they are.

## Working on the code

1. Set up the project as described in [Build from source](README.md#build-from-source).
2. Make a branch for your change.
3. Add or change a test with it. Money rules live in `domain/` and are tested without Android.
4. Run the checks:

   ```bash
   ./gradlew testDebugUnitTest lintDebug
   ./gradlew connectedDebugAndroidTest   # on an emulator or a spare phone only: it deletes the app's records
   ```

5. Open a pull request that says what changed and how you checked it. Screens need a picture before and after.

## Style

- Plain, short words in the app. No jargon, no blame.
- Amounts are whole paisa in a `Long`, never a decimal type.
- A new table or column needs a new database version and a migration test.
- A choice that is not obvious gets a line in [docs/decisions.md](docs/decisions.md).

## Licence of your work

The code is under the [GNU GPL, version 3](LICENSE). By opening a pull request you agree that your part is shared under the same licence. Add only libraries, fonts and pictures whose licence allows this, and list them in [licenses](docs/third-party.md).
