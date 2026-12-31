import Foundation

func reject(_ action: () throws -> Void) {
  do {
    try action()
    fatalError("Expected validation failure")
  } catch {}
}
precondition(parse("1,234.56") == 123456 && parse("0.001") == nil && parse("-1") == nil)
precondition(AlertItem("OTP 6545 debited Rs 100") == nil)
let w = Wallet(name: "Cash", kind: "Cash", opening: 1_000_000)
let bank = Wallet(name: "Bank", kind: "Bank", opening: 250000)
var b = Book(wallets: [w, bank])
let t = Entry(kind: .transfer, wallet: w.id, value: 2500, title: "Top-up", fee: 100, to: bank.id)
try b.post(t)
precondition(b.balance(w) == 997400 && b.balance(bank) == 252500 && b.combined == 1_249_900)
for out in [false, true] {
  let start = b.combined
  let loan = Entry(
    kind: out ? .borrow : .lend, wallet: bank.id, value: 10000, title: "Loan", person: "Sara")
  try b.post(loan)
  let partial = Entry(
    kind: .repay, wallet: bank.id, value: 4000, title: "Partial", parent: loan.id, person: "Sara",
    out: out)
  try b.post(partial)
  let a = AlertItem("PKR 40 " + (out ? "debited" : "credited"))!
  b.alerts.append(a)
  try b.link(a, to: partial)
  reject { try b.link(a, to: partial) }
  precondition(b.left(loan, "Sara") == 6000)
  let final = AlertItem("PKR 60 " + (out ? "debited" : "credited"))!
  b.alerts.append(final)
  var payment = Entry(
    kind: .repay, wallet: bank.id, value: 6001, title: "Final", parent: loan.id, person: "Sara",
    out: out)
  reject { try b.post(payment) }
  payment.value = 6000
  payment.alert = final.id
  try b.post(payment)
  precondition(b.left(loan, "Sara") == 0 && b.combined == start)
  reject { try b.reverse(loan) }
  try b.reverse(payment)
  precondition(b.left(loan, "Sara") == 6000 && b.alerts.contains { $0.id == final.id })
}
let expense = Entry(
  kind: .expense, wallet: w.id, value: 30000, title: "Lunch", category: "Restaurant")
try b.post(expense)
let before = b.combined
var split = expense
split.kind = .split
split.shares = ["Sara": 10000, "Ali": 10000]
try b.replace(split)
precondition(b.combined == before && split.spent == 10000)
let repayment = Entry(
  kind: .repay, wallet: w.id, value: 3000, title: "Share", parent: split.id, person: "Sara")
try b.post(repayment)
precondition(b.left(split, "Sara") == 7000 && b.left(split, "Ali") == 10000)
let restored = try JSONDecoder().decode(Book.self, from: JSONEncoder().encode(b))
precondition(restored.combined == b.combined && restored.active.count == b.active.count)
if let path = CommandLine.arguments.dropFirst().first {
  try JSONEncoder().encode(b).write(to: URL(fileURLWithPath: path))
}
print("Ledger checks passed")
let (encrypted, key) = try Archive.backup(b)
let copy = try Archive.open(encrypted, code: key)
precondition(copy.combined == b.combined)
reject { _ = try Archive.open(encrypted, code: "wrong") }
reject { _ = try Archive.open(encrypted.dropLast(), code: key) }
let csv = "Date,Name,Amount\r\n2026-12-30,\"One, two\",-200\r\n2026-12-30,\"One, two\",-200"
let batch = try ImportBatch(Data(csv.utf8), book: b, wallet: w.id)
precondition(
  batch.skipped == 1 && batch.rows.first?.value == 20000 && batch.rows.first?.kind == .expense)
print("Backup and CSV checks passed")
let valid = try Statement.csv("01/03/2026 Salary 1,000 CR 1,000\n02/03/2026 Lunch 200 DR 800")
let plan = try ImportBatch(valid, book: b, wallet: w.id)
precondition(plan.reconciled && plan.rows.count == 2)
reject {
  _ = try ImportBatch(
    Data(
      "Date,Title,Debit,Credit,Balance\n2026-03-01,Salary,,1000,1000\n2026-03-02,Lunch,200,,900"
        .utf8), book: b, wallet: w.id)
}
print("Statement checks passed")
let baseline = b.combined
b.wallets.append(Wallet(name: "Card", kind: "Credit card", opening: -5000))
b.wallets.append(Wallet(name: "Broker", kind: "Broker", opening: 500000))
try b.post(
  Entry(
    date: Date().addingTimeInterval(172800), kind: .income, wallet: w.id, value: 200000,
    title: "Future"))
precondition(b.combined == baseline)
let fund = Plan(type: "Fund", name: "Trip", amount: 90000, date: Date(), category: "Travel")
b.plans.append(fund)
try b.reserve(fund.id, 10000)
reject { try b.reserve(fund.id, -10001) }
precondition(b.combined == baseline && b.reserved == 10000)
print("Combined and reserved balance checks passed")
var changed = split
changed.shares = ["Ali": 8000, "Sara": 9000, "Bilal": 3000]
try b.replace(changed)
precondition(b.left(changed, "Sara") == 6000)
changed.shares["Sara"] = 2999
reject { try b.replace(changed) }
precondition(b.left(b.active.first { $0.id == changed.id }!, "Sara") == 6000)
print("Split edit checks passed")
let incoming = [
  "Look who paid up 🤷. Mina Example sent you their Bill Split share of Rs. 425 for Lunch.",
  "Mina just sent you Rs 425", "YOU GOT PAID! 🎉 Someone has paid you PKR 425",
  "You got paid 🎉. Mina settled their share of Rs 425", "You were paid! Rs 425 from Mina",
  "Mina paid you back ₨ 425", "Mina transferred 425 PKR to you",
  "Payment of Rs. 425 was sent to your wallet",
  "Mina sent Rs. 425.00 to your NayaPay account", "Mina paid their share of PKR 425 to you",
  "You’ve received a payment of Rs 425 from Mina", "You got Rs 425 from Mina",
  "Mina sent\nyou Rs 425. Available balance Rs 950",
]
for message in incoming {
  let a = AlertItem(message)
  precondition(a?.amount == 42500 && a?.out == false, message)
}
for message in [
  "You sent Mina your Bill Split share of Rs. 425 for Lunch", "You paid your share of Rs 425",
  "You sent Rs 425 to Mina", "Rs 425 transferred from your wallet to Mina",
  "You paid Rs 425 to your credit card",
] { precondition(AlertItem(message)?.out == true, message) }
for message in [
  "Mina sent you a payment request for Rs 425", "Your OTP is 55323 for Rs 425 paid",
  "You got Rs 425 off your next order", "Mina sent you Rs 425. Payment failed",
  "You sent Rs 425. Mina sent you Rs 425",
] { precondition(AlertItem(message) == nil) }
let withFee = AlertItem("Paid Rs. 850; fee Rs. 10; balance Rs. 2,100.")!
precondition(withFee.amount == 85000 && withFee.fee == 1000 && withFee.balance == 210000)
try b.receive(withFee)
reject { try b.receive(withFee) }
print("Alert checks passed")
var pad = PadMath()
for key in "1200+50×2" { pad.press(String(key)) }
precondition(pad.value == 130000)
var scales = Tarazu()
var scene = ScaleInput(
  month: Date(), weights: [.init(id: "deposit", received: 5_000_000, spent: 0)], hidden: false)
scales.load(scene)
for _ in 0..<300 { _ = scales.step(1.0 / 60) }
precondition(
  abs(scales.angle - scales.goal) < 0.01 && scales.angle < 0
    && abs(scales.piles[0][0].height - 66) < 0.01)
scene.weights.append(.init(id: "bill", received: 0, spent: 6_000_000))
scales.load(scene)
precondition(scales.piles[1].first?.lift == 74)
scene.hidden = true
scales.load(scene)
precondition(scales.angle == 0 && scales.piles.allSatisfy { $0.isEmpty })
print("Keypad and scale checks passed")
if CommandLine.arguments.count > 2 {
  let encrypted = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[2]))
  reject { _ = try AndroidBackup.open(encrypted, passphrase: "incorrect") }
  let migrated = try AndroidBackup.open(encrypted, passphrase: "synthetic-demo-only")
  precondition(migrated.combined == 4_800_000 && migrated.outstanding(mine: true) == 200000)
  precondition(migrated.wallets.first { $0.kind == "Broker" }?.market == 100000)
  precondition(migrated.wallets.first { $0.kind == "Broker" }?.investmentTarget == 40000)
  precondition(migrated.plans.first { $0.type == "Bill" }?.template?["Sam"] == 30000)
  precondition(migrated.plans.contains { $0.type == "Regular income" })
  precondition(migrated.monthReviews?.first?.balance == 4_800_000)
  precondition(migrated.wallets.first { $0.kind == "Bank" }?.checked != nil)
  precondition(
    migrated.suggestion(AlertItem(amount: 100, out: false, party: "Work")).category == "Salary")
  print(
    "Android encrypted migration, partial repayment, broker, schedule, snapshot and rule checks passed"
  )
}
let calendar = Calendar.current
let anchor = calendar.date(from: DateComponents(year: 2026, month: 1, day: 31))!
var bill = Plan(
  type: "Bill", name: "Subscription", amount: 10000, date: anchor, category: "Subscriptions",
  cadence: .monthly)
bill.advance()
precondition(calendar.component(.day, from: bill.date) == 28)
bill.advance()
precondition(calendar.component(.day, from: bill.date) == 31)
var example = Book(wallets: [w], plans: [bill])
let payment = Entry(
  date: bill.date, kind: .expense, wallet: w.id, value: bill.amount, title: bill.name,
  occurrence: bill.date, bill: bill.id)
try example.post(payment)
try example.advanceBill(bill)
reject { try example.advanceBill(bill) }
try example.reverse(payment)
precondition(example.plans.first?.date == bill.date)
try example.restore(payment)
precondition(example.plans.first?.date == bill.occurrence(1))
let planResult = example.forecast(at: anchor, start: 1)
precondition(planResult.days == 1)
print("Bill recurrence, reversal and restore passed")
let friends = [Member(name: "Ali", value: "33.33"), Member(name: "Mina", value: "33.33")]
let pct = try Member.shares(10001, people: friends, mode: 2, includeMe: true)
precondition(pct.values.reduce(0, +) == 6666)
let pair = try Member.shares(9999, people: friends, mode: 0, includeMe: false)
precondition(pair["Ali"] == 5000 && pair["Mina"] == 4999)
reject { _ = try Member.shares(500, people: friends, mode: 1, includeMe: true) }
reject {
  _ = try Member.shares(500, people: friends + [Member(name: "ali")], mode: 0, includeMe: true)
}
print("Split amounts, cent rounding and duplicate names passed")

let notion = Data("Item,When,Cost,Tags\nCoffee,\"December 30, 2026\",\"Rs. 1,234.50\",Food".utf8)
var map = try ImportBatch.Columns(notion)
map.indices[0] = 1
map.flow = .expense
let sample = try ImportBatch(notion, book: b, wallet: w.id, columns: map)
precondition(sample.rows.first?.spent == 123450 && sample.rows.first?.category == "Food")
map.indices[1] = 1
reject { _ = try ImportBatch(notion, book: b, wallet: w.id, columns: map) }
print("Mapped Notion expense and invalid column checks passed")

var matcher = Book(wallets: [w, bank])
let probe = AlertItem(amount: 10000, out: true, party: "Cafe-XYZ #128")
let general = PaymentRule(
  merchant: "Cafe", prefix: true, income: false, category: "Food", account: bank.id)
let special = PaymentRule(
  merchant: "cafe xyz", income: false, minimum: 9900, maximum: 10100, category: "Coffee",
  title: "Breakfast")
matcher.setRule(general)
matcher.setRule(special)
let choice = matcher.suggestion(probe)
precondition(
  choice.account == bank.id && choice.category == "Coffee" && choice.title == "Breakfast"
    && !choice.conflict)
precondition(!general.matches("Cafeine", amount: 10000, incoming: false, suffix: nil))
precondition(!general.matches("Cafe", amount: 10000, incoming: true, suffix: nil))
var conflicting = special
conflicting.id = UUID()
conflicting.category = "Other"
matcher.setRule(conflicting)
precondition(matcher.suggestion(probe).conflict && matcher.suggestion(probe).category == nil)
try matcher.post(Entry(kind: .expense, wallet: w.id, value: 10000, title: probe.party))
let changes = matcher.categoryChanges(special)
try matcher.applyCategories(changes)
precondition(matcher.active.first?.category == "Coffee" && matcher.combined == 1_240_000)
try matcher.applyCategories(matcher.categoryUndo!, undo: true)
precondition(matcher.active.first?.category == "Other" && matcher.combined == 1_240_000)
print("Payment rule boundaries, conflicts, priority and undo passed")
var dues = Book(wallets: [w])
let loanDue = Entry(
  date: anchor, kind: .lend, wallet: w.id, value: 10000, title: "Due", person: "Mina",
  due: bill.date, installment: 5000)
try dues.post(loanDue)
precondition(dues.reminders(after: anchor, loans: false).isEmpty)
let firstDue = dues.reminders(after: anchor, loans: true).values.first!.date
try dues.post(
  Entry(
    date: anchor, kind: .repay, wallet: w.id, value: 5000, title: "Partial", parent: loanDue.id,
    person: "Mina"))
let secondDue = dues.reminders(after: anchor, loans: true).values.first!.date
precondition(secondDue > firstDue)
try dues.post(
  Entry(
    date: anchor, kind: .repay, wallet: w.id, value: 5000, title: "Remaining", parent: loanDue.id,
    person: "Mina"))
precondition(dues.reminders(after: anchor, loans: true).isEmpty)
print("Due reminder opt-in, partial and full repayment passed")

var archiveExample = Book(wallets: [w])
let paid = Entry(
  date: anchor, kind: .expense, wallet: w.id, value: 17500, title: "Taxi", category: "Ride")
try archiveExample.post(paid)
let until = calendar.date(byAdding: .month, value: 1, to: anchor)!
let record = archiveExample.review(start: anchor, end: until)
archiveExample.monthReviews = [record]
try archiveExample.saveCategory("Taxi", old: "Ride", income: false)
precondition(archiveExample.active.first?.category == "Taxi")
archiveExample.archiveCategory("Taxi", income: false, hidden: true)
precondition(!archiveExample.categoryList(income: false).contains("Taxi"))
try archiveExample.reverse(paid)
precondition(archiveExample.review(start: anchor, end: until).spent == 0)
precondition(archiveExample.monthReviews?.first?.spent == 17500 && record.balance == 982500)
print("Category rename, archive and monthly snapshot checks passed")

let releaseJSON = Data(
  #"{"version":"0.9.8","ios":{"version":"0.7.8","versionCode":18,"minimumSupportedVersionCode":15,"appStoreID":"12345678","minimumIOSMajor":17}}"#
    .utf8)
let update = try PhoneRelease.offer(releaseJSON, storeID: "12345678", installed: 17, system: 17)!
precondition(
  !update.required(installed: 17, version: "0.7.7")
    && update.required(installed: 14, version: "0.7.5"))
let androidOnly = try PhoneRelease.offer(
  Data(#"{"version":"1.0.0","versionCode":19}"#.utf8), storeID: "12345678", installed: 17,
  system: 17)
precondition(androidOnly == nil)
let versionOne = PhoneRelease(
  version: "1.0.0", versionCode: 19, minimumSupportedVersionCode: 1, appStoreID: "12345678",
  minimumIOSMajor: 17)
precondition(versionOne.required(installed: 17, version: "0.7.7"))
reject { _ = try PhoneRelease.offer(releaseJSON, storeID: "12345679", installed: 17, system: 17) }
print("iOS update track, minimum build, major releases and app identity passed")
