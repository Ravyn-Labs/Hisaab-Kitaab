import CommonCrypto
import CryptoKit
import Foundation

/// Read-only migration from Rose schema 10. Never write iPhone data into an Android backup.
enum AndroidBackup {
  static func open(_ file: Data, passphrase: String) throws -> Book {
    guard file.count >= 53, file.count <= 200_000_053, file.prefix(5) == Data([72, 75, 66, 75, 1])
    else { throw Problem.invalid }
    let rounds = file[5..<9].reduce(UInt32(0)) { $0 << 8 | UInt32($1) }
    guard (100_000...5_000_000).contains(rounds) else { throw Problem.invalid }
    let salt = Array(file[9..<25])
    var key = [UInt8](repeating: 0, count: 32)
    defer { _ = key.withUnsafeMutableBytes { $0.initializeMemory(as: UInt8.self, repeating: 0) } }
    let status = passphrase.withCString { ptr in
      CCKeyDerivationPBKDF(
        CCPBKDFAlgorithm(kCCPBKDF2), ptr, passphrase.utf8.count, salt, salt.count,
        CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), rounds, &key, 32)
    }
    guard status == kCCSuccess else { throw Problem.invalid }
    let box = try AES.GCM.SealedBox(combined: Data(file.dropFirst(25)))
    let plain = try AES.GCM.open(
      box, using: SymmetricKey(data: key), authenticating: file.prefix(37))
    return try convert(JSONDecoder().decode(Backup.self, from: plain))
  }
  struct Backup: Decodable {
    struct Account: Decodable {
      let id, name, kind, currency: String
      let maskedIdentifier: String?
      let archived: Bool?
    }
    struct Category: Decodable { let id, name, direction: String }
    struct Header: Decodable {
      let id, logicalEventId, type, title, notes: String
      let epochDay, createdAt: Int
      let reversesId, refundOfEvent, fundId: String?
    }
    struct Posting: Decodable {
      let entryId, accountId: String
      let categoryId: String?
      let signedMinor: Money
      let position: Int
    }
    struct Budget: Decodable {
      let scope: String
      let limitMinor: Money
    }
    struct Tie: Decodable {
      let paymentEventId: String
      let debtEventId, splitEventId: String?
    }
    struct Terms: Decodable {
      let eventId: String
      let dueDay: Int?
      let installmentMinor: Money?
      let everyMonths: Int?
    }
    struct Group: Decodable { let id, name: String }
    struct Link: Decodable { let logicalEventId, groupId: String }
    struct Fund: Decodable {
      let id, name, kind: String
      let targetMinor: Money?
    }
    struct Allocation: Decodable {
      let fundId: String
      let amountMinor: Money
      let epochDay: Int
    }
    struct Recurring: Decodable {
      let id, title, categoryId, cadence: String
      let amountMinor: Money
      let income: Bool
      let anchorDay, activeFrom: Int
      let every: Int?
      let status: String?
    }
    struct Occurrence: Decodable {
      let recurringId: String
      let dueDay: Int
      let eventId: String?
      let skipped: Bool
    }
    struct Rule: Decodable {
      let merchant, accountHint, source, accountId, categoryId, title, fundId: String?
      let minMinor, maxMinor: Money?
      let prefix, income, enabled: Bool?
    }
    struct Reconciliation: Decodable {
      let accountId: String
      let epochDay: Int
    }
    struct BrokerPlan: Decodable {
      let accountId: String
      let monthlyTargetMinor: Money
    }
    struct BrokerValue: Decodable {
      let accountId: String
      let epochDay, createdAt: Int
      let valueMinor: Money
      let cashMinor: Money?
      let includesCash: Bool
    }
    struct Template: Decodable {
      let recurringId, receivableId: String
      let minor: Money
    }
    let recurringSplitShares: [Template]?
    let rules: [Rule]?
    let brokerPlans: [BrokerPlan]?
    let brokerValues: [BrokerValue]?
    let reconciliations: [Reconciliation]?
    struct Close: Decodable {
      let startDay, endDay, closedAt, entryCount: Int
      let income, spending, liquidAtEnd: Money
    }
    let closes: [Close]?
    let schema: Int
    let accounts: [Account]
    let categories: [Category]
    let entries: [Header]
    let postings: [Posting]
    let budgets: [Budget]
    let debtPayments, splitRepayments: [Tie]?
    let debtTerms: [Terms]?
    let groups: [Group]?
    let links: [Link]?
    let funds: [Fund]?
    let allocations: [Allocation]?
    let recurring: [Recurring]?
    let occurrences: [Occurrence]?
  }
  static func convert(_ data: Backup) throws -> Book {
    guard data.schema == 10, data.entries.count < 40000, data.postings.count < 80000,
      data.accounts.count < 10000,
      Set(data.accounts.map(\.id)).count == data.accounts.count,
      Set(data.entries.map(\.id)).count == data.entries.count,
      data.postings.allSatisfy({ $0.signedMinor.magnitude <= 100_000_000_000_099 })
    else { throw Problem.invalid }
    let accounts = Dictionary(uniqueKeysWithValues: data.accounts.map { ($0.id, $0) })
    let categories = Dictionary(
      data.categories.map { ($0.id, $0.name) }, uniquingKeysWith: { a, _ in a })
    let posts = Dictionary(grouping: data.postings, by: \.entryId)
    let reversed = Set(data.entries.compactMap(\.reversesId))
    let active = data.entries.filter { $0.reversesId == nil && !reversed.contains($0.id) }.sorted {
      ($0.epochDay, $0.createdAt) < ($1.epochDay, $1.createdAt)
    }
    guard Set(active.map(\.logicalEventId)).count == active.count else { throw Problem.invalid }
    let ids = Dictionary(uniqueKeysWithValues: active.map { ($0.logicalEventId, UUID()) })
    let cal = Calendar.current
    let epoch = cal.date(from: DateComponents(year: 1970, month: 1, day: 1, hour: 12))!
    func day(_ n: Int) throws -> Date {
      guard (-100000...100000).contains(n), let date = cal.date(byAdding: .day, value: n, to: epoch)
      else { throw Problem.invalid }
      return date
    }
    var book = Book()
    for item in data.categories {
      let income = item.direction == "INCOME"
      if !book.categoryList(income: income).contains(where: {
        $0.lowercased() == item.name.lowercased()
      }) && !item.name.isEmpty {
        book.addCategory(item.name, income: income)
      }
    }
    var walletIDs = [String: UUID]()
    var expected = [UUID: Money]()
    let types = [
      "CASH": "Cash", "BANK": "Bank", "DIGITAL_WALLET": "Digital wallet",
      "CREDIT_CARD": "Credit card", "BROKER": "Broker", "TRANSIT": "In transit",
    ]
    for a in data.accounts {
      guard a.currency == "PKR" else { throw Problem.invalid }
      if let kind = types[a.kind] {
        let w = Wallet(
          name: a.name, kind: kind, opening: 0,
          suffix: a.maskedIdentifier.map { String($0.suffix(4)) }, archived: a.archived)
        walletIDs[a.id] = w.id
        book.wallets.append(w)
      }
    }
    guard let first = book.wallets.first else { throw Problem.invalid }
    let terms = Dictionary(
      (data.debtTerms ?? []).map { ($0.eventId, $0) }, uniquingKeysWith: { a, _ in a })
    let ties = Dictionary(
      ((data.debtPayments ?? []) + (data.splitRepayments ?? [])).compactMap { t in
        (t.debtEventId ?? t.splitEventId).map { (t.paymentEventId, $0) }
      }, uniquingKeysWith: { a, _ in a })
    let names = Dictionary(
      (data.groups ?? []).map { ($0.id, $0.name) }, uniquingKeysWith: { a, _ in a })
    let groups = Dictionary(
      (data.links ?? []).map { ($0.logicalEventId, names[$0.groupId] ?? "") },
      uniquingKeysWith: { a, _ in a })
    var assigned = [UUID: [String: Money]]()
    var outstanding = [String: [UUID]]()
    var mapped = [Entry]()
    let repayments = ["LOAN_REPAID_TO_USER", "REPAY_BORROWED", "WRITE_OFF"]
    // Reserve explicitly attributed repayments first. Earlier unassigned payments then use FIFO.
    func priority(_ h: Backup.Header) -> Int {
      if h.type == "REFUND" { return 1 }
      if !repayments.contains(h.type) { return 0 }
      return ties[h.logicalEventId] == nil ? 3 : 2
    }
    for h in active.sorted(by: { priority($0) < priority($1) }) {
      guard let ps = posts[h.id]?.sorted(by: { $0.position < $1.position }), ps.count >= 2,
        ps.allSatisfy({ accounts[$0.accountId] != nil }), ps.map(\.signedMinor).reduce(0, +) == 0
      else { throw Problem.invalid }
      let date = try day(h.epochDay)
      let own = ps.filter { walletIDs[$0.accountId] != nil }
      for p in own where cal.startOfDay(for: date) <= Date() {
        expected[walletIDs[p.accountId]!, default: 0] += p.signedMinor
      }
      let debt = ps.filter { ["RECEIVABLE", "PAYABLE"].contains(accounts[$0.accountId]!.kind) }
      let category = ps.compactMap { $0.categoryId.flatMap { categories[$0] } }.first ?? "Other"
      let wallet = own.first.flatMap { walletIDs[$0.accountId] } ?? first.id
      if h.type == "OPENING" {
        guard cal.startOfDay(for: date) <= Date(),
          let i = book.wallets.firstIndex(where: { $0.id == wallet }), let p = own.first
        else { throw Problem.invalid }
        book.wallets[i].opening += p.signedMinor
        book.wallets[i].opened = date
        continue
      }
      var e = Entry(
        id: ids[h.logicalEventId]!, date: date, kind: .expense, wallet: wallet,
        value: abs(own.first?.signedMinor ?? ps[0].signedMinor),
        title: h.title.isEmpty ? category : h.title, category: category, notes: h.notes,
        event: groups[h.logicalEventId] ?? "")
      switch h.type {
      case "INCOME": e.kind = .income
      case "EXPENSE": break
      case "REFUND":
        e.kind = .refund
        e.parent = h.refundOfEvent.flatMap { ids[$0] }
      case "TRANSFER", "CARD_PAYMENT":
        guard let from = own.first(where: { $0.signedMinor < 0 }),
          let to = own.first(where: { $0.signedMinor > 0 }), let id = walletIDs[from.accountId]
        else { throw Problem.invalid }
        e.kind = .transfer
        e.wallet = id
        e.to = walletIDs[to.accountId]
        e.value = to.signedMinor
        e.fee = ps.filter { accounts[$0.accountId]?.kind == "EXPENSE" }.map(\.signedMinor).reduce(
          0, +)
      case "BORROW", "LEND", "PAID_FOR_USER", "SHARED_EXPENSE":
        e.kind =
          h.type == "BORROW"
          ? .borrow : h.type == "LEND" ? .lend : h.type == "PAID_FOR_USER" ? .otherPaid : .split
        if let t = terms[h.logicalEventId] {
          e.due = try t.dueDay.map(day)
          e.installment = t.installmentMinor
          e.interval = t.everyMonths
        }
        for p in debt {
          let name = accounts[p.accountId]!.name
          if e.kind == .split {
            guard e.shares[name] == nil else { throw Problem.invalid }
            e.shares[name] = abs(p.signedMinor)
          } else {
            e.person = name
          }
          outstanding[p.accountId, default: []].append(e.id)
        }
        assigned[e.id] = e.debts
      case "LOAN_REPAID_TO_USER", "REPAY_BORROWED", "WRITE_OFF":
        guard let p = debt.first, let a = accounts[p.accountId] else { throw Problem.invalid }
        e.kind = h.type == "WRITE_OFF" ? .waive : .repay
        e.person = a.name
        e.out = a.kind == "PAYABLE"
        e.value = abs(p.signedMinor)
        let target = ties[h.logicalEventId].flatMap { ids[$0] }
        let order = target.map { [$0] } ?? outstanding[p.accountId] ?? []
        var remainder = e.value
        for id in order {
          let part = min(remainder, assigned[id]?[a.name] ?? 0)
          if part == 0 { continue }
          var payment = e
          payment.id = UUID()
          payment.parent = id
          payment.value = part
          mapped.append(payment)
          let newBalance = (assigned[id]?[a.name] ?? 0) - part
          assigned[id]?[a.name] = newBalance
          remainder -= part
        }
        guard remainder == 0 else { throw Problem.invalid }
        continue
      case "ADJUSTMENT", "CUSTODIAL_RECEIPT", "CUSTODIAL_SPEND":
        guard let p = own.first else { throw Problem.invalid }
        e.kind = .adjustment
        e.out = p.signedMinor < 0
      default: throw Problem.invalid
      }
      mapped.append(e)
    }
    for entry in mapped { try book.post(entry) }
    for w in book.wallets {
      guard book.balance(w) == expected[w.id, default: 0],
        w.opening.magnitude <= 100_000_000_000_099
      else { throw Problem.invalid }
    }
    for b in data.budgets {
      guard b.limitMinor > 0 && b.limitMinor <= 100_000_000_000_099 else { throw Problem.invalid }
      let name = b.scope == "overall" ? "All categories" : categories[b.scope] ?? "Other"
      book.plans.append(
        Plan(type: "Budget", name: name, amount: b.limitMinor, date: Date(), category: name))
    }
    for f in data.funds ?? [] {
      let transactions = (data.allocations ?? []).filter { $0.fundId == f.id }
      guard transactions.count < 40000,
        transactions.allSatisfy({ $0.amountMinor.magnitude <= 100_000_000_000_099 })
      else { throw Problem.invalid }
      let saved = transactions.map(\.amountMinor).reduce(0, +)
      guard saved >= 0, saved <= 100_000_000_000_099 else { throw Problem.invalid }
      let plan = Plan(
        type: f.kind == "HELD" ? "Held for someone" : "Fund", name: f.name,
        amount: max(1, f.targetMinor ?? saved), date: Date(), category: "Other", saved: saved)
      book.plans.append(plan)
      book.movements =
        (book.movements ?? [])
        + (try transactions.map {
          Movement(date: try day($0.epochDay), subject: plan.id, amount: $0.amountMinor)
        })
    }
    for r in data.recurring ?? [] where r.status != "IGNORED" {
      let anchor = try day(r.anchorDay)
      guard r.amountMinor > 0, r.amountMinor <= 100_000_000_000_099,
        let cadence = Cadence(rawValue: r.cadence.capitalized)
      else { throw Problem.invalid }
      var plan = Plan(
        type: r.income ? "Regular income" : "Bill", name: r.title, amount: r.amountMinor,
        date: anchor,
        category: categories[r.categoryId] ?? "Other", cadence: cadence, every: r.every,
        anchor: anchor, index: 0, paused: r.status == "PAUSED")
      let template = (data.recurringSplitShares ?? []).filter { $0.recurringId == r.id }
      if !template.isEmpty {
        var values = [String: Money]()
        var left = r.amountMinor
        for row in template {
          guard let name = accounts[row.receivableId]?.name, values[name] == nil, row.minor > 0,
            row.minor <= left
          else { throw Problem.invalid }
          left -= row.minor
          values[name] = row.minor
        }
        plan.template = values
      }
      let occurrences = (data.occurrences ?? []).filter { $0.recurringId == r.id }
      for o in occurrences {
        if let event = o.eventId, let i = book.rows.firstIndex(where: { $0.id == ids[event] }) {
          book.rows[i].bill = plan.id
          book.rows[i].occurrence = try day(o.dueDay)
        }
      }
      let resolved = try Set(
        occurrences.filter { $0.skipped || $0.eventId.flatMap { ids[$0] } != nil }.map {
          try day($0.dueDay)
        })
      let start = try day(r.activeFrom)
      while plan.date < start || resolved.contains(plan.date) {
        guard (plan.index ?? 0) < 10000 else { throw Problem.invalid }
        plan.advance()
      }
      book.plans.append(plan)
    }
    for item in data.reconciliations ?? [] {
      guard let i = book.wallets.firstIndex(where: { $0.id == walletIDs[item.accountId] }) else {
        continue
      }
      let date = try day(item.epochDay)
      if date > (book.wallets[i].checked ?? .distantPast) { book.wallets[i].checked = date }
    }
    for item in data.brokerPlans ?? [] {
      guard item.monthlyTargetMinor >= 0, item.monthlyTargetMinor <= 100_000_000_000_099,
        let i = book.wallets.firstIndex(where: {
          $0.kind == "Broker" && $0.id == walletIDs[item.accountId]
        })
      else { throw Problem.invalid }
      book.wallets[i].investmentTarget = item.monthlyTargetMinor
    }
    for item in (data.brokerValues ?? []).sorted(by: {
      ($0.epochDay, $0.createdAt) < ($1.epochDay, $1.createdAt)
    }) {
      let cash = item.cashMinor ?? 0
      guard item.valueMinor >= 0, item.valueMinor <= 100_000_000_000_099, cash >= 0,
        cash <= 100_000_000_000_099,
        let i = book.wallets.firstIndex(where: {
          $0.kind == "Broker" && $0.id == walletIDs[item.accountId]
        })
      else { throw Problem.invalid }
      let total = item.valueMinor + (item.includesCash ? 0 : cash)
      let when = try day(item.epochDay)
      if cal.startOfDay(for: when) <= Date() { book.wallets[i].market = total }
      if book.valuations == nil { book.valuations = [] }
      book.valuations?.append(Movement(date: when, subject: book.wallets[i].id, amount: total))
    }
    for rule in data.rules ?? [] where rule.source == nil && rule.fundId == nil {
      guard rule.accountId == nil || walletIDs[rule.accountId!] != nil else { continue }
      let category = rule.categoryId.flatMap { categories[$0] }
      let account = rule.accountId.flatMap { walletIDs[$0] }
      guard category != nil || account != nil || rule.title != nil else { continue }
      book.setRule(
        PaymentRule(
          merchant: rule.merchant ?? "", prefix: rule.prefix ?? false, income: rule.income,
          minimum: rule.minMinor, maximum: rule.maxMinor, hint: rule.accountHint,
          category: category, account: account, title: rule.title, enabled: rule.enabled ?? true))
    }
    book.monthReviews = try (data.closes ?? []).sorted { $0.closedAt < $1.closedAt }.map { item in
      let from = cal.startOfDay(for: try day(item.startDay))
      let until = cal.startOfDay(for: try day(item.endDay))
      guard from < until else { throw Problem.invalid }
      return MonthReview(
        start: from, end: until, date: Date(timeIntervalSince1970: Double(item.closedAt) / 1000),
        received: item.income, spent: item.spending, count: item.entryCount,
        balance: item.liquidAtEnd)
    }
    return book
  }
}
