# Alert formats

The app reads bank and wallet messages with rules that live in the code. Nothing is learned from anyone's messages, and no message is stored. Every result waits in the review inbox.

## Register

Evidence is one of: **observed** (seen on a phone, sanitised), **redacted sample** (given by a user with details removed), **synthetic** (invented), **unsupported**. Meezan Bank SMS has been observed; see [capture-report.md](capture-report.md) for what was measured. Nothing else here is a claim about any provider.

| Template | Channels | Fields it reads | Direction from | Balance | Needs | Evidence |
|---|---|---|---|---|---|---|
| `generic` | Notification, SMS, shared text | Amount, fee and tax, account ending, reference (kept as a hash), merchant or person, date, time | Account ownership and who sent or received the money, then a single debit or credit word | Ledger, current, available, card debt, available credit, or not stated | One clear amount. Anything unsure is left blank with a reason | Synthetic, 60+ examples in `AlertParserTest` |
| `labelled.table` | Shared email or statement text | The same, from `Label: value` lines in any order | A type line such as Debit or Cr | Ledger or closing, then current, then available | At least three labelled lines, an amount and a type. A status line must say it completed | Synthetic, 3 examples |
| Scanned pictures and photos | None | | | | | Unsupported |

The generic rules also cover a NayaPay Bill Split notification seen on a phone. For example, “Look who paid up. Mina Example sent you their Bill Split share of Rs. 425 for Lunch” means money came in. “You sent Mina your share” means it went out. Conflicting directions leave the choice open in Review. The examples use invented details. Other wallet variants in the tests are synthetic.

Not transactions, and never turned into one: sign-in and payment codes, payment requests and bills due, declined or failed payments, payments that have not finished, offers, and messages that only give a balance. A balance on its own can only suggest a balance check.

## What reaches the app

| Source | Needs | In the download |
|---|---|---|
| Share or paste | Nothing | Yes |
| Notifications from apps you choose | Notification access | Yes, after opting in |
| SMS from senders you add | Notification access | Yes, after opting in |

A notification usually shows only the first part of an email, so emails are read when you share them. The app never asks to read SMS or a mailbox.

## When Android blocks notification access

Some phones restrict notification access for apps installed from an APK. If Android says the setting is restricted, open Hisaab Kitaab’s **App info**, use the three-dot menu to select **Allow restricted settings** if it appears, and return to **Notification access** to turn it on. Only do this for an app you trust. The menu can vary by phone. [Android Help](https://support.google.com/android/answer/12623953)

Hisaab Kitaab’s own reminder notifications use a separate permission. After enabling bank alert access, you can allow reminders for items in Review and upcoming bills or choose to be reminded later. On Xiaomi, Redmi and POCO, setup also offers the existing background autostart and battery settings.

## Adding a format

1. Invent an example with the same punctuation, order and line breaks. Use made-up names, numbers and shops. Never paste a real message into the project.
2. Try it: `AlertParser.parse(text)`. The general rules may already read it.
3. If not, add a `Template` to `AlertTemplates.all` with a new id. It only points at the parts of the text; `AlertParser` checks every figure and rejects codes, requests and failures before any template runs.
4. Add tests to `AlertParserTest`: the example with everything it must read, and one near miss that it must not.
5. Add a row to the register with the evidence you really have.

An invented example:

```
Example Bank: Rs 1,250.00 spent on card **4321 at EXAMPLE STORE on 05-Mar-26 14:20. Avl limit Rs 98,750.00
```

must give a debit of Rs 1,250, account ending 4321, 5 March 2026 at 14:20, and Rs 98,750 of available credit, which is never treated as money. The near miss

```
Example Bank: use code 482913 to approve Rs 1,250.00 at EXAMPLE STORE
```

must be thrown away.

Formats change without notice. One that no longer fits is left out or arrives with blanks, and the message can always be shared by hand.
