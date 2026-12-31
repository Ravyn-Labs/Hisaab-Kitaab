import Foundation

enum Cadence: String, Codable, CaseIterable {
  case weekly = "Weekly"
  case monthly = "Monthly"
  case yearly = "Yearly"
  var unit: Calendar.Component {
    switch self {
    case .weekly: return .weekOfYear
    case .monthly: return .month
    case .yearly: return .year
    }
  }
}
extension Plan {
  func occurrence(_ offset: Int, calendar: Calendar = .current) -> Date {
    let count = max(1, min(99, every ?? 1))
    return calendar.date(
      byAdding: (cadence ?? .monthly).unit,
      value: (max(0, min(100000, index ?? 0)) + offset) * count, to: anchor ?? date) ?? date
  }
  mutating func advance() {
    if anchor == nil { anchor = date }
    date = occurrence(1)
    index = (index ?? 0) + 1
  }
}
struct Movement: Codable, Identifiable {
  var id = UUID()
  var date = Date()
  let subject: UUID
  let amount: Money
}
struct Forecast {
  let cash: Money
  let reserved: Money
  let cards: Money
  let people: Money
  let bills: Money
  let days: Money
  let remaining: Money?
  let extra: Money
  var available: Money { cash - reserved - cards - people - bills - extra }
  var daily: Money { max(0, min(available, remaining ?? .max)) / max(1, days) }
  var invest: Money { max(0, available - max(0, (remaining ?? 0) - bills)) }
}
extension Book {
  var availableAccounts: [Wallet] { wallets.filter { $0.archived != true } }
  func outstanding(mine: Bool) -> Money {
    let payments = Dictionary(grouping: active.filter { $0.parent != nil }, by: { $0.parent! })
    return active.filter { !$0.debts.isEmpty && [.borrow, .otherPaid].contains($0.kind) != mine }
      .reduce(0) { total, e in
        total + e.debts.values.reduce(0, +) - (payments[e.id] ?? []).map(\.value).reduce(0, +)
      }
  }
  func forecast(at now: Date = Date(), start: Int, extra: Money = 0) -> Forecast {
    let cal = Calendar.current
    let today = cal.startOfDay(for: now)
    let month = cal.dateInterval(of: .month, for: today)!.start
    var from = cal.date(byAdding: .day, value: start - 1, to: month)!
    if today < from { from = cal.date(byAdding: .month, value: -1, to: from)! }
    let end = cal.date(byAdding: .month, value: 1, to: from)!
    var bills: Money = 0
    for plan in plans where plan.type == "Bill" && plan.paused != true {
      var d = plan.date
      for n in 1...120 {
        if d >= end { break }
        bills += plan.amount
        let next = plan.occurrence(n)
        if next <= d { break }
        d = next
      }
    }
    let budget = plans.first { $0.type == "Budget" && $0.category == "All categories" }
    let spent = active.filter { $0.date >= from && $0.date < end }.map(\.spent).reduce(0, +)
    return Forecast(
      cash: combined, reserved: reserved,
      cards: wallets.filter { $0.kind == "Credit card" }.map { max(0, -balance($0)) }.reduce(0, +),
      people: outstanding(mine: false), bills: bills,
      days: Money(cal.dateComponents([.day], from: today, to: end).day ?? 1),
      remaining: budget.map { $0.amount - spent }, extra: extra)
  }
  mutating func advanceBill(_ plan: Plan) throws {
    guard
      let i = plans.firstIndex(where: {
        $0.id == plan.id && $0.date == plan.date && $0.paused != true
      })
    else { throw Problem.duplicate }
    plans[i].advance()
  }
  mutating func restore(_ e: Entry) throws {
    guard let i = rows.firstIndex(where: { $0.id == e.id && $0.void }) else {
      throw Problem.invalid
    }
    var draft = self
    let original = draft.rows.remove(at: i)
    var restored = original
    restored.void = false
    if let bill = restored.bill, let due = restored.occurrence,
      let p = draft.plans.first(where: { $0.id == bill })
    {
      guard p.date == due else { throw Problem.dependent }
      try draft.advanceBill(p)
    }
    try draft.post(restored)
    self = draft
  }
  mutating func rename(_ person: String, to proposed: String) throws {
    let new = proposed.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !new.isEmpty, !new.contains(","),
      !active.contains(where: {
        $0.debts.keys.contains(where: { $0 != person && $0.lowercased() == new.lowercased() })
      })
    else { throw Problem.invalid }
    for i in rows.indices {
      if rows[i].person == person { rows[i].person = new }
      if let value = rows[i].shares.removeValue(forKey: person) { rows[i].shares[new] = value }
    }
  }
}

struct Member: Identifiable {
  let id = UUID()
  let name: String
  var value = ""
  static func shares(_ total: Money, people: [Member], mode: Int, includeMe: Bool) throws
    -> [String: Money]
  {
    guard total > 0, total <= 100_000_000_000_099,
      Set(people.map { $0.name.lowercased() }).count == people.count
    else { throw Problem.invalid }
    if people.isEmpty { return [:] }
    let parts = Money(people.count + (includeMe ? 1 : 0))
    var amounts = [Money]()
    if mode == 0 {
      amounts = people.indices.map {
        total / parts + (Money($0 + (includeMe ? 1 : 0)) < total % parts ? 1 : 0)
      }
    } else {
      var left = mode == 1 ? total : 10000
      for p in people {
        guard let n = parse(p.value), n > 0, n <= left else { throw Problem.invalid }
        amounts.append(n)
        left -= n
      }
      if mode == 2 {
        let products = ([left] + amounts).map { $0 * total }
        var results = products.map { $0 / 10000 }
        let order = products.indices.sorted { products[$0] % 10000 > products[$1] % 10000 }
        for i in order.prefix(Int(total - results.reduce(0, +))) { results[i] += 1 }
        amounts = Array(results.dropFirst())
      }
    }
    guard amounts.allSatisfy({ $0 > 0 }) else { throw Problem.invalid }
    return Dictionary(uniqueKeysWithValues: zip(people.map(\.name), amounts))
  }
}

struct DueReminder: Equatable {
  let date: Date
  let bill: Bool
}
extension Book {
  func reminders(after now: Date, loans: Bool, calendar: Calendar = .current) -> [String:
    DueReminder]
  {
    var entries = [(String, DueReminder)]()
    for p in plans where p.repeating && p.paused != true && p.reminder == true && p.date > now {
      entries.append((p.id.uuidString, DueReminder(date: p.date, bill: true)))
    }
    if loans {
      let rows = active
      var paid = [UUID: Money]()
      for row in rows where row.kind == .repay || row.kind == .waive {
        if let parent = row.parent { paid[parent, default: 0] += row.value }
      }
      for e in rows where e.due != nil && !e.debts.isEmpty {
        guard var date = e.due else { continue }
        let received = paid[e.id] ?? 0
        guard received < e.debts.values.reduce(0, +) else { continue }
        if let part = e.installment, part > 0 {
          let n = Int(received / part) * max(1, min(120, e.interval ?? 1))
          guard n <= 12000, let next = calendar.date(byAdding: .month, value: n, to: date) else {
            continue
          }
          date = next
        }
        if let day = calendar.date(bySettingHour: 9, minute: 0, second: 0, of: date), day > now {
          entries.append(("debt-" + e.id.uuidString, DueReminder(date: day, bill: false)))
        }
      }
    }
    return Dictionary(
      entries.sorted { $0.1.date < $1.1.date }.prefix(60), uniquingKeysWith: { a, _ in a })
  }
}

/// Android and iPhone build numbers use different release tracks.
/// Never offer an Android-only release to an iPhone.
struct PhoneRelease: Codable, Equatable {
  let version: String
  let versionCode: Int
  let minimumSupportedVersionCode: Int
  let appStoreID: String
  let minimumIOSMajor: Int
  struct Manifest: Decodable { let ios: PhoneRelease? }
  static func components(_ text: String) -> [Int]? {
    guard
      text.range(
        of: #"^(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})$"#,
        options: .regularExpression) != nil
    else { return nil }
    let n = text.split(separator: ".").compactMap { Int($0) }
    return n.count == 3 ? n : nil
  }
  static func offer(_ data: Data, storeID: String, installed: Int, system: Int) throws
    -> PhoneRelease?
  {
    guard data.count <= 65536,
      storeID.range(of: #"^[1-9][0-9]{4,18}$"#, options: .regularExpression) != nil
    else { throw Problem.invalid }
    guard let info = try JSONDecoder().decode(Manifest.self, from: data).ios else { return nil }
    guard info.appStoreID == storeID, components(info.version) != nil,
      (1...2_100_000_000).contains(info.versionCode),
      (0...info.versionCode).contains(info.minimumSupportedVersionCode), info.minimumIOSMajor > 0
    else { throw Problem.invalid }
    return info.minimumIOSMajor <= system && info.versionCode > installed ? info : nil
  }
  func required(installed: Int, version text: String) -> Bool {
    installed < minimumSupportedVersionCode
      || (Self.components(version)?.first ?? 0) > (Self.components(text)?.first ?? .max)
  }
}
