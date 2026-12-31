import CryptoKit
import Foundation

extension AlertItem {
  init?(_ message: String) {
    guard message.utf8.count <= 8192 else { return nil }
    let clean = message.replacingOccurrences(
      of: #"[\s\p{Z}\u200B-\u200F]+"#, with: " ", options: .regularExpression
    ).trimmingCharacters(in: .whitespaces)
    let lower = clean.lowercased()
    func has(_ regex: String) -> Bool { lower.range(of: regex, options: .regularExpression) != nil }
    func field(_ regex: String) -> String? {
      guard
        let match = try? NSRegularExpression(pattern: regex, options: .caseInsensitive).firstMatch(
          in: clean, range: NSRange(clean.startIndex..., in: clean)),
        let r = Range(match.range(at: 1), in: clean)
      else { return nil }
      return String(clean[r]).trimmingCharacters(in: .whitespacesAndNewlines)
    }
    guard
      !has(
        #"\b(otp|one[ -]?time (?:password|code)|verification code|cvv|pin|password|passcode|failed|declined|pending|unsuccessful|rejected|request(?:ed)?|invoice|payment link|asked you|reminder|coupon|voucher|off your|win up to|hasn.t paid|will be|use code|due date)\b"#
      )
    else { return nil }
    let currency = #"(?:\b(?:pkr|rs\.?)|₨)\s*"#
    let figure = #"([0-9][0-9,]*(?:\.[0-9]+)?)"#
    let pattern = currency + figure
    guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else {
      return nil
    }
    let hits = regex.matches(in: clean, range: NSRange(clean.startIndex..., in: clean))
    var main = [Money]()
    for hit in hits {
      guard let r = Range(hit.range(at: 1), in: clean), let range = Range(hit.range, in: clean)
      else { return nil }
      let raw = String(clean[r]).trimmingCharacters(in: CharacterSet(charactersIn: ","))
      guard let n = parse(raw) else { return nil }
      let prefix = String(clean[..<range.lowerBound].suffix(44)).lowercased()
      if prefix.range(
        of: #"(?:balance|bal|limit|outstanding)\s*(?:is|of|:|=)?\s*$"#, options: .regularExpression)
        != nil
      {
        balance = n
      } else if prefix.range(
        of: #"(?:fee|charges?|tax)\s*(?:is|of|:|=)?\s*$"#, options: .regularExpression) != nil
      {
        fee = n
      } else {
        main.append(n)
      }
    }
    if hits.isEmpty,
      let raw = field(figure + #"\s*PKR\b"#)
        ?? field(#"\b(?:amount|amount \(pkr\))\s*[:|]\s*"# + figure), let n = parse(raw)
    {
      main.append(n)
    }
    guard main.count == 1, let n = main.first, n > 0 else { return nil }
    let explicitOut = has(
      #"\b(?:you (?:have )?(?:paid|sent|spent|transferred|purchased)|debited from your|transferred from your|your (?:account|wallet|a/c).*?debited)\b"#
    )
    let incoming =
      has(
        #"\b(?:received|deposited|refund(?:ed)?|cashback|reversed|you got|you were paid|sent you\b|paid you\b|to you\b|to your (?:\w+ )?(?:account|wallet|a/c)|settled their share|credit alert|cr\b)"#
      ) || (has(#"\bcredited\b"#) && !explicitOut)
    let outgoing =
      explicitOut
      || has(
        #"\b(?:debited|withdrawn|withdrawal|purchased?|spent|charged|debit alert|dr|deducted)\b"#)
      || (!incoming && has(#"\b(?:paid|sent|transferred to)\b"#))
    guard incoming != outgoing else { return nil }
    amount = n
    out = outgoing
    var rawParty = field(#"(?:merchant|beneficiary|sender|receiver|party)\s*[:|]\s*([^|;]+)"#)
    if !outgoing && rawParty == nil {
      rawParty = field(
        #"(?:^|[.!]\s+)([\p{L}][\p{L} ]{0,40}?)\s+(?:just |has )?(?:sent you|paid you|settled their|transferred |sent (?:Rs|PKR))"#
      )
    }
    if rawParty == nil {
      rawParty = field(
        outgoing ? #"\b(?:to|at)\s+([^,;.!]+)"# : #"\b(?:from|sent by)\s+([^,;.!]+)"#)
    }
    let candidate = (rawParty ?? "").components(separatedBy: " | ").first ?? ""
    let end =
      candidate.range(
        of:
          #"(?i)\s+(?:on|at|via|ref|from|to|using|with|balance|available|amount|date|txn|a/c|id)\b|\(|[*#]|\d{4,}"#,
        options: .regularExpression)?.lowerBound ?? candidate.endIndex
    let title = String(candidate[..<end].prefix(48)).trimmingCharacters(in: .whitespaces)
    party = title.isEmpty || title.lowercased().hasPrefix("your ") ? "Bank alert" : title
    hint = field(#"(?:[*xX]{2,}|ending (?:in )?)(\d{4})\b"#)
    if let value = field(#"\b(\d{1,2}[/-]\d{1,2}[/-]\d{4}|\d{4}-\d\d-\d\d)\b"#) {
      let f = DateFormatter()
      f.locale = Locale(identifier: "en_US_POSIX")
      f.isLenient = false
      for fmt in ["dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd"] {
        f.dateFormat = fmt
        if let day = f.date(from: value) {
          date = day
          break
        }
      }
    }
    let ref = field(#"\b(?:ref(?:erence)?|txn id|transaction id|rrn)\s*[:#-]?\s*([A-Z0-9-]{5,36})"#)
    let payload =
      (ref.map { "ref:" + $0.lowercased() + ":" + String(n) + ":" + String(outgoing) } ?? lower)
    fingerprint = Data(SHA256.hash(data: Data(payload.utf8))).base64EncodedString()
    referenced = ref != nil
  }
}
extension Book {
  func seenAlert(_ a: AlertItem) -> Bool {
    guard let f = a.fingerprint else { return false }
    return (alerts + rows.compactMap(\.source)).contains {
      $0.fingerprint == f && (a.referenced == true || abs($0.date.timeIntervalSince(a.date)) < 120)
    }
  }
  mutating func receive(_ alert: AlertItem) throws {
    if seenAlert(alert) { throw Problem.duplicate }
    alerts.append(alert)
  }
}

struct PaymentRule: Codable, Identifiable, Equatable {
  var id = UUID()
  var merchant = ""
  var prefix = false
  var income: Bool?
  var minimum: Money?
  var maximum: Money?
  var hint: String?
  var category: String?
  var account: UUID?
  var title: String?
  var enabled = true
  static func normalize(_ text: String) -> String {
    String(text.prefix(200)).precomposedStringWithCompatibilityMapping.lowercased()
      .split { !$0.isLetter && !$0.isNumber }.filter { !$0.allSatisfy(\.isNumber) }.joined(
        separator: " ")
  }
  var rank: (Int, Int, Int, Int, Int) {
    let key = Self.normalize(merchant)
    return (
      key.isEmpty ? 0 : 1, !prefix && !key.isEmpty ? 1 : 0, key.count,
      [minimum != nil, maximum != nil, hint != nil].filter { $0 }.count, income == nil ? 0 : 1
    )
  }
  func matches(_ text: String, amount: Money, incoming: Bool, suffix: String?) -> Bool {
    guard enabled, income == nil || income == incoming, minimum == nil || amount >= minimum!,
      maximum == nil || amount <= maximum!, hint == nil || suffix == hint
    else { return false }
    let key = Self.normalize(merchant)
    if key.isEmpty { return merchant.isEmpty && hint?.isEmpty == false }
    let party = Self.normalize(text)
    return party == key || (prefix && party.hasPrefix(key + " "))
  }
}
struct CategoryChange: Codable, Identifiable {
  var id: UUID
  var before: String
  var after: String
}
struct PaymentSuggestion {
  var category: String?
  var account: UUID?
  var title: String?
  var conflict = false
  var matched: Bool { category != nil || account != nil || title != nil }
}
extension Book {
  func suggestion(_ a: AlertItem) -> PaymentSuggestion {
    let matching = (rules ?? []).filter {
      $0.matches(a.party, amount: a.amount, incoming: !a.out, suffix: a.hint)
    }
    var conflict = false
    func best<T: Hashable>(_ key: KeyPath<PaymentRule, T?>) -> T? {
      let items = matching.filter { $0[keyPath: key] != nil }
      guard let rank = items.map(\.rank).max(by: { $0 < $1 }) else { return nil }
      let values = Set(items.filter { $0.rank == rank }.compactMap { $0[keyPath: key] })
      if values.count != 1 {
        conflict = true
        return nil
      }
      return values.first
    }
    let cat = best(\.category)
    let account = best(\.account)
    let title = best(\.title)
    let known = availableAccounts.filter { a.hint != nil && $0.suffix == a.hint }
    let selected = availableAccounts.first { $0.id == account }
    let mismatch = selected != nil && known.count == 1 && known.first?.id != account
    return PaymentSuggestion(
      category: cat, account: mismatch ? nil : selected?.id, title: title,
      conflict: conflict || mismatch)
  }
  func categoryChanges(_ rule: PaymentRule) -> [CategoryChange] {
    guard let next = rule.category else { return [] }
    let valid = Set(availableAccounts.map(\.id))
    return active.compactMap { e in
      guard [.income, .expense].contains(e.kind), valid.contains(e.wallet), e.category != next,
        rule.matches(
          e.source?.party ?? e.title, amount: e.value, incoming: e.kind == .income,
          suffix: e.source?.hint)
      else { return nil }
      return CategoryChange(id: e.id, before: e.category, after: next)
    }
  }
  mutating func applyCategories(_ changes: [CategoryChange], undo: Bool = false) throws {
    let indices = Dictionary(uniqueKeysWithValues: rows.enumerated().map { ($1.id, $0) })
    guard Set(changes.map(\.id)).count == changes.count else { throw Problem.invalid }
    for change in changes {
      guard let i = indices[change.id], !rows[i].void,
        rows[i].category == (undo ? change.after : change.before)
      else { throw Problem.dependent }
    }
    for change in changes {
      let i = indices[change.id]!
      history.append(rows[i])
      rows[i].category = undo ? change.before : change.after
    }
    categoryUndo = undo ? nil : changes
  }
  mutating func setRule(_ rule: PaymentRule) {
    var saved = rules ?? []
    saved.removeAll { $0.id == rule.id }
    saved.insert(rule, at: 0)
    rules = saved
  }
}
