import Foundation

typealias Money = Int64
func parse(_ input: String) -> Money? {
  let s = input.trimmingCharacters(in: .whitespacesAndNewlines)
  guard
    s.range(
      of: #"^(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\.[0-9]{0,2})?$"#, options: .regularExpression)
      != nil
  else { return nil }
  let a = s.replacingOccurrences(of: ",", with: "").components(separatedBy: ".")
  guard let n = Money(a[0]), n <= 1_000_000_000_000 else { return nil }
  return n * 100 + (a.count == 2 ? Money((a[1] + "00").prefix(2))! : 0)
}
func digits(_ n: Money) -> String {
  let a = n.magnitude
  return (n < 0 ? "−" : "") + (a / 100).formatted(.number.locale(Locale(identifier: "en_US")))
    + (a % 100 == 0 ? "" : String(format: ".%02d", Int(a % 100)))
}
enum Kind: String, Codable, CaseIterable, Identifiable, Hashable {
  case expense = "Expense"
  case income = "Receive"
  case transfer = "Transfer"
  case lend = "I lent money"
  case borrow = "I borrowed money"
  case split = "Split bill"
  case repay = "Repayment"
  case refund = "Refund"
  case otherPaid = "Someone paid for me"
  case adjustment = "Balance adjustment"
  case waive = "Write off"
  var id: String { rawValue }
  var incoming: Bool { [.income, .borrow, .refund].contains(self) }
  var symbol: String {
    switch self {
    case .expense: return "arrow.up.right"
    case .income: return "arrow.down.left"
    case .transfer: return "arrow.left.arrow.right"
    case .split: return "person.2"
    case .refund: return "arrow.uturn.left"
    default: return "person.crop.circle"
    }
  }
}
struct Wallet: Codable, Identifiable {
  var id = UUID()
  var name: String
  var kind: String
  var opening: Money
  var market: Money?
  var suffix: String?
  var checked: Date?
  var archived: Bool?
  var investmentTarget: Money?
  var opened: Date?
}
struct Entry: Codable, Identifiable {
  var id = UUID()
  var date = Date()
  var kind: Kind
  var wallet: UUID
  var value: Money
  var title: String
  var category = "Other"
  var notes = ""
  var fee: Money = 0
  var to: UUID?
  var parent: UUID?
  var person = ""
  var shares: [String: Money] = [:]
  var due: Date?
  var alert: UUID?
  var source: AlertItem?
  var out = false
  var void = false
  var receipt: Data?
  var event = ""
  var inTransit: Bool?
  var occurrence: Date?
  var importID: UUID?
  var bill: UUID?
  var interval: Int?
  var installment: Money?
  var remember: Bool?
  var outgoing: Bool { kind == .repay || kind == .adjustment ? out : !kind.incoming }
  var spent: Money {
    switch kind {
    case .expense, .otherPaid: return value + fee
    case .split: return value - shares.values.reduce(0, +) + fee
    case .refund: return -value
    default: return fee
    }
  }
  var received: Money { kind == .income ? value : 0 }
  var debts: [String: Money] {
    switch kind {
    case .lend, .borrow, .otherPaid: return [person: value]
    case .split: return shares
    default: return [:]
    }
  }
  func delta(_ id: UUID) -> Money {
    if kind == .otherPaid || kind == .waive { return 0 }
    if wallet == id { return (outgoing ? -value : value) - fee }
    return to == id && kind == .transfer && inTransit != true ? value : 0
  }
}
struct AlertItem: Codable, Identifiable {
  var id = UUID()
  var date = Date()
  var amount: Money
  var out: Bool
  var party: String
  var hint: String?
  var balance: Money?
  var fee: Money?
  var fingerprint: String?
  var referenced: Bool?

}
struct Plan: Codable, Identifiable {
  var id = UUID()
  var type: String
  var name: String
  var amount: Money
  var date: Date
  var category: String
  var saved: Money?
  var cadence: Cadence?
  var every: Int?
  var anchor: Date?
  var index: Int?
  var paused: Bool?
  var reminder: Bool?
  var template: [String: Money]?
  var repeating: Bool { type == "Bill" || type == "Regular income" }
}
enum Problem: String, Error, LocalizedError {
  case invalid = "Check the amount, account and names."
  case excess = "This exceeds the outstanding balance or belongs to another transaction."
  case duplicate = "This alert has already been used."
  case duplicateName = "This name is already in use."
  case dependent = "Reverse linked transactions first."
  var errorDescription: String? { rawValue }
}
struct Book: Codable {
  var hiddenExpenses: [String]?
  var hiddenIncome: [String]?
  var monthReviews: [MonthReview]?
  var customExpenses: [String]?
  var movements: [Movement]?
  var valuations: [Movement]?
  var rules: [PaymentRule]?
  var categoryUndo: [CategoryChange]?
  var lastImport: UUID?
  var customIncome: [String]?
  var expenseNames: [String] { customExpenses ?? [] }
  var incomeNames: [String] { customIncome ?? [] }
  mutating func addCategory(_ name: String, income: Bool) {
    if income {
      customIncome = incomeNames + [name]
    } else {
      customExpenses = expenseNames + [name]
    }
  }
  var wallets = [Wallet]()
  var rows = [Entry]()
  var alerts = [AlertItem]()
  var plans = [Plan]()
  var history = [Entry]()
  var active: [Entry] { rows.reversed().filter { !$0.void }.sorted { $0.date > $1.date } }
  func balance(_ w: Wallet) -> Money {
    active.filter { Calendar.current.startOfDay(for: $0.date) <= Date() }.reduce(w.opening) {
      $0 + $1.delta(w.id)
    }
  }
  var combined: Money {
    wallets.filter { ["Cash", "Bank", "Digital wallet"].contains($0.kind) }.map(balance).reduce(
      0, +)
  }
  var reserved: Money { plans.compactMap { $0.saved }.reduce(0, +) }
  mutating func reserve(_ id: UUID, _ n: Money) throws {
    guard
      let i = plans.firstIndex(where: {
        $0.id == id && ["Fund", "Held for someone"].contains($0.type)
      }), n != 0
    else { throw Problem.invalid }
    let saved = plans[i].saved ?? 0
    guard n >= -saved, n < 0 || n <= combined - reserved, saved + n <= 100_000_000_000_099 else {
      throw Problem.excess
    }
    plans[i].saved = saved + n
    if movements == nil { movements = [] }
    movements?.append(Movement(subject: id, amount: n))
  }
  func left(_ e: Entry, _ name: String) -> Money {
    (e.debts[name] ?? 0)
      - active.filter { $0.parent == e.id && $0.person == name }.map(\.value).reduce(0, +)
  }
  func refundable(_ e: Entry) -> Money {
    e.value - active.filter { $0.parent == e.id && $0.kind == .refund }.map(\.value).reduce(0, +)
  }
  mutating func post(_ original: Entry) throws {
    var e = original
    guard e.value > 0, e.value <= 100_000_000_000_099, e.fee >= 0, e.fee <= 100_000_000_000_099,
      wallets.contains(where: { $0.id == e.wallet }), !rows.contains(where: { $0.id == e.id }),
      !e.void
    else { throw Problem.invalid }
    if let installment = e.installment, installment <= 0 || installment > e.value {
      throw Problem.invalid
    }
    if e.kind == .transfer {
      guard e.wallet != e.to, wallets.contains(where: { $0.id == e.to }) else {
        throw Problem.invalid
      }
    }
    if [.lend, .borrow, .otherPaid].contains(e.kind) && e.person.isEmpty { throw Problem.invalid }
    if e.kind == .split {
      var available = e.value
      for (k, v) in e.shares {
        guard !k.isEmpty, v > 0, v <= available else { throw Problem.invalid }
        available -= v
      }
    }
    if [.repay, .refund, .waive].contains(e.kind) && !(e.kind == .refund && e.parent == nil) {
      guard let origin = active.first(where: { $0.id == e.parent }),
        Calendar.current.startOfDay(for: origin.date) <= e.date
      else { throw Problem.excess }
      if e.kind == .refund {
        guard origin.kind == .expense, e.value <= refundable(origin) else { throw Problem.excess }
      } else {
        guard e.value <= left(origin, e.person),
          e.out == [.borrow, .otherPaid].contains(origin.kind)
        else { throw Problem.excess }
      }
    } else if e.parent != nil {
      throw Problem.invalid
    }
    if let id = e.alert {
      guard let a = alerts.first(where: { $0.id == id }), a.amount == e.value, a.out == e.outgoing,
        e.kind != .waive, e.kind != .otherPaid
      else { throw Problem.duplicate }
      e.source = a
      alerts.removeAll { $0.id == id }
    }
    rows.append(e)
  }
  mutating func link(_ alert: AlertItem, to entry: Entry) throws {
    guard
      let i = rows.firstIndex(where: {
        $0.id == entry.id && !$0.void && $0.alert == nil && $0.kind != .waive
          && $0.kind != .otherPaid
          && $0.value == alert.amount && $0.outgoing == alert.out && ($0.fee == (alert.fee ?? 0))
      }),
      alerts.contains(where: {
        $0.id == alert.id && $0.amount == alert.amount && $0.out == alert.out
      })
    else { throw Problem.duplicate }
    rows[i].alert = alert.id
    rows[i].source = alert
    alerts.removeAll { $0.id == alert.id }
  }
  mutating func reverse(_ e: Entry) throws {
    guard !active.contains(where: { $0.parent == e.id }),
      let i = rows.firstIndex(where: { $0.id == e.id && !$0.void })
    else { throw Problem.dependent }
    if let bill = rows[i].bill, let due = rows[i].occurrence,
      let j = plans.firstIndex(where: { $0.id == bill })
    {
      var plan = plans[j]
      let prior = plan.occurrence(-1)
      guard prior == due else { throw Problem.dependent }
      plan.index = max(0, (plan.index ?? 1) - 1)
      plan.date = due
      plans[j] = plan
    }
    rows[i].void = true
    if let original = rows[i].source {
      alerts.append(original)
    } else if let id = e.alert,
      var a = AlertItem("PKR " + digits(e.value) + (e.outgoing ? " debited" : " credited"))
    {
      a.id = id
      a.date = e.date
      a.party = e.title
      alerts.append(a)
    }
  }
  mutating func replace(_ e: Entry) throws {
    guard let i = rows.firstIndex(where: { $0.id == e.id && !$0.void }) else {
      throw Problem.invalid
    }
    var copy = self
    let old = copy.rows[i]
    let payments = active.filter { $0.parent == old.id }
    if old.kind == .split && e.kind == .split && !payments.isEmpty {
      guard old.value == e.value, old.wallet == e.wallet, old.fee == e.fee, old.alert == e.alert
      else { throw Problem.dependent }
      var validator = Book(wallets: wallets)
      var clean = e
      clean.alert = nil
      try validator.post(clean)
      for var payment in payments {
        payment.alert = nil
        try validator.post(payment)
      }
      history.append(old)
      rows[i] = e
      rows[i].source = old.source
      return
    }
    copy.rows[i].occurrence = nil
    try copy.reverse(old)
    copy.rows.remove(at: i)
    try copy.post(e)
    copy.history.append(old)
    self = copy
  }
}

let expenseCategories = [
  "Other", "Food & Dining", "Groceries", "Restaurant", "Coffee & Snacks", "Transportation", "Fuel",
  "Ride", "Parking & Toll", "Maintenance", "Bills & Utilities", "Phone & Internet", "Subscriptions",
  "Shopping", "Healthcare", "Education", "Entertainment", "Housing", "Travel", "Gifts", "Fees",
]
let incomeCategories = ["Other", "Pocket money", "Family gift", "Salary", "Freelance", "Dividends"]
let categories = expenseCategories + incomeCategories.dropFirst()

struct MonthReview: Codable, Identifiable {
  var id = UUID()
  var start: Date
  var end: Date
  var date: Date
  var received: Money
  var spent: Money
  var count: Int
  var balance: Money
}
extension Book {
  func categoryList(income: Bool, archived: Bool = false) -> [String] {
    let hidden = income ? (hiddenIncome ?? []) : (hiddenExpenses ?? [])
    let all = income ? incomeCategories + incomeNames : expenseCategories + expenseNames
    var seen = Set<String>()
    return all.filter {
      !$0.isEmpty && seen.insert($0.lowercased()).inserted && hidden.contains($0) == archived
    }
  }
  mutating func archiveCategory(_ name: String, income: Bool, hidden: Bool) {
    guard name != "Other" else { return }
    var set = Set(income ? (hiddenIncome ?? []) : (hiddenExpenses ?? []))
    if hidden { set.insert(name) } else { set.remove(name) }
    if income { hiddenIncome = Array(set) } else { hiddenExpenses = Array(set) }
  }
  mutating func saveCategory(_ name: String, old: String?, income: Bool) throws {
    let proposed = name.trimmingCharacters(in: .whitespacesAndNewlines)
    let all = categoryList(income: income) + categoryList(income: income, archived: true)
    guard !proposed.isEmpty, proposed.count <= 60, proposed != "All categories",
      !proposed.contains("|"), old != "Other"
    else { throw Problem.invalid }
    guard !all.contains(where: { $0 != old && $0.lowercased() == proposed.lowercased() }) else {
      throw Problem.duplicateName
    }
    if let old {
      if old == proposed { return }
      if income {
        customIncome = incomeNames.filter { $0 != old }
      } else {
        customExpenses = expenseNames.filter { $0 != old }
      }
      archiveCategory(old, income: income, hidden: true)
      for i in rows.indices where rows[i].category == old && (rows[i].kind == .income) == income {
        rows[i].category = proposed
      }
      for i in plans.indices
      where plans[i].category == old && (plans[i].type == "Regular income") == income {
        plans[i].category = proposed
        if plans[i].type == "Budget" && plans[i].name == old { plans[i].name = proposed }
      }
      var updated = rules ?? []
      for i in updated.indices where updated[i].income == income && updated[i].category == old {
        updated[i].category = proposed
      }
      rules = updated
      categoryUndo = nil
    }
    addCategory(proposed, income: income)
    archiveCategory(proposed, income: income, hidden: false)
  }
}

extension Book {
  func review(start: Date, end: Date, recorded: Date = Date()) -> MonthReview {
    let current = active.filter { $0.date >= start && $0.date < end }
    let liquid = wallets.filter { ["Bank", "Cash", "Digital wallet"].contains($0.kind) }
    let available = Set(liquid.map(\.id))
    var balance = liquid.filter { ($0.opened ?? .distantPast) < end }.map(\.opening).reduce(0, +)
    for row in rows where !row.void && row.date < end {
      if available.contains(row.wallet) { balance += row.delta(row.wallet) }
      if let to = row.to, available.contains(to) { balance += row.delta(to) }
    }
    return MonthReview(
      start: start, end: end, date: recorded, received: current.map(\.received).reduce(0, +),
      spent: current.map(\.spent).reduce(0, +), count: current.count, balance: balance)
  }
}
