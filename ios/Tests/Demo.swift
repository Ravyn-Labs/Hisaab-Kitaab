import Foundation

// For simulator previews only. Write a separate, entirely fictional ledger.
@main struct Demo {
  static func main() throws {
    let bank = Wallet(name: "Meezan Bank", kind: "Bank", opening: 18_325_000, suffix: "1234")
    let cash = Wallet(name: "Cash", kind: "Cash", opening: 2_500_000)
    let wallet = Wallet(name: "NayaPay", kind: "Digital wallet", opening: 3_000_000, suffix: "5326")
    let today = Date()
    let cal = Calendar.current
    let start = cal.dateInterval(of: .month, for: today)!.start
    func ago(_ days: Int) -> Date { max(start, cal.date(byAdding: .day, value: -days, to: today)!) }
    var b = Book(wallets: [bank, cash, wallet])
    try b.post(
      Entry(
        date: ago(24), kind: .income, wallet: bank.id, value: 9_500_000, title: "Salary",
        category: "Salary"))
    try b.post(
      Entry(
        date: ago(21), kind: .expense, wallet: bank.id, value: 4_600_000, title: "Apartment rent",
        category: "Housing"))
    try b.post(
      Entry(
        date: ago(17), kind: .expense, wallet: bank.id, value: 630000, title: "Electricity",
        category: "Bills & Utilities"))
    try b.post(
      Entry(
        date: ago(12), kind: .income, wallet: wallet.id, value: 1_800_000, title: "Design project",
        category: "Freelance"))
    try b.post(
      Entry(
        date: ago(9), kind: .expense, wallet: wallet.id, value: 29000, title: "Spotify",
        category: "Subscriptions"))
    try b.post(
      Entry(
        date: ago(6), kind: .lend, wallet: bank.id, value: 360000, title: "Concert tickets",
        person: "Hassan"))
    try b.post(
      Entry(
        date: ago(4), kind: .expense, wallet: cash.id, value: 250000, title: "Fuel",
        category: "Fuel"))
    try b.post(
      Entry(
        date: ago(2), kind: .expense, wallet: bank.id, value: 557500, title: "Groceries",
        category: "Groceries"))
    try b.post(
      Entry(
        date: ago(1), kind: .split, wallet: wallet.id, value: 420000, title: "Dinner with friends",
        category: "Restaurant", shares: ["Sara": 140000, "Ali": 140000]))
    try b.post(
      Entry(
        date: today, kind: .expense, wallet: cash.id, value: 85000, title: "Lunch",
        category: "Restaurant"))
    b.alerts = [
      AlertItem(amount: 140000, out: false, party: "Sara", hint: "5326"),
      AlertItem(amount: 245000, out: true, party: "Market", hint: "1234"),
    ]
    b.plans = [
      Plan(
        type: "Budget", name: "Groceries", amount: 3_000_000, date: today, category: "Groceries"),
      Plan(
        type: "Bill", name: "Spotify", amount: 29000,
        date: cal.date(byAdding: .day, value: 3, to: today)!, category: "Subscriptions",
        cadence: .monthly),
    ]
    try JSONEncoder().encode(b).write(to: URL(fileURLWithPath: CommandLine.arguments[1]))
  }
}
