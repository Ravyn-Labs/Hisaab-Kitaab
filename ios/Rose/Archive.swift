import CryptoKit
import Foundation

enum Archive {
  static func backup(_ book: Book) throws -> (Data, String) {
    let key = SymmetricKey(size: .bits256)
    let code = key.withUnsafeBytes { Data($0).base64EncodedString() }
    let data = try JSONEncoder().encode(book)
    guard let encrypted = try AES.GCM.seal(data, using: key).combined else { throw Problem.invalid }
    return (encrypted, code)
  }
  static func open(_ data: Data, code: String) throws -> Book {
    guard let bytes = Data(base64Encoded: code.trimmingCharacters(in: .whitespacesAndNewlines)),
      bytes.count == 32
    else { throw Problem.invalid }
    let plain = try AES.GCM.open(
      AES.GCM.SealedBox(combined: data), using: SymmetricKey(data: bytes))
    let book = try JSONDecoder().decode(Book.self, from: plain)
    guard !book.wallets.isEmpty, Set(book.wallets.map(\.id)).count == book.wallets.count,
      Set(book.rows.map(\.id)).count == book.rows.count,
      Set(book.alerts.map(\.id)).count == book.alerts.count,
      Set(book.plans.map(\.id)).count == book.plans.count,
      book.wallets.allSatisfy({ $0.opening.magnitude <= 100_000_000_000_099 }),
      book.plans.count < 10000,
      book.plans.allSatisfy({
        ($0.saved ?? 0) >= 0 && ($0.saved ?? 0) <= 100_000_000_000_099 && $0.amount > 0
      }), book.rows.count < 40000, book.wallets.count < 10000
    else { throw Problem.invalid }
    var audit = Book(wallets: book.wallets)
    for var e in book.active.sorted(by: { ($0.parent == nil ? 0 : 1) < ($1.parent == nil ? 0 : 1) })
    {
      e.alert = nil
      try audit.post(e)
    }
    return book
  }
}
struct ImportBatch {
  var rows = [Entry]()
  var skipped = 0
  var reconciled = false
  static func fields(_ text: String) throws -> [[String]] {
    var quoted = false
    var field = ""
    var row = [String]()
    var result = [[String]]()
    var i = text.startIndex
    while i < text.endIndex {
      let c = text[i]
      i = text.index(after: i)
      if c == "\"" {
        if quoted && i < text.endIndex && text[i] == "\"" {
          field.append(c)
          i = text.index(after: i)
        } else {
          quoted.toggle()
        }
      } else if !quoted && (c == "," || c.isNewline) {
        row.append(field)
        field = ""
        if c.isNewline {
          if row != [""] { result.append(row) }
          row = []
        }
      } else {
        field.append(c)
      }
    }
    guard !quoted else { throw Problem.invalid }
    if !row.isEmpty || !field.isEmpty {
      row.append(field)
      result.append(row)
    }
    return result
  }
  struct Columns: Equatable {
    enum Flow: String, CaseIterable {
      case automatic = "From sign or type"
      case expense = "Expenses"
      case income = "Income"
    }
    static let names = [
      "Date", "Title", "Amount", "Type", "Category", "Notes", "Debit", "Credit", "Balance",
    ]
    var headers: [String]
    var indices: [Int]
    var flow = Flow.automatic
    init(_ data: Data) throws {
      guard let text = String(data: data, encoding: .utf8),
        let row = try ImportBatch.fields(text).first, row.count >= 3, row.count <= 128
      else { throw Problem.invalid }
      headers = row.map {
        $0.replacingOccurrences(of: "\u{feff}", with: "").trimmingCharacters(
          in: .whitespacesAndNewlines)
      }
      let lower = headers.map { $0.lowercased() }
      indices = [
        ["date", "transaction date", "posted date", "created time", "payment date"],
        [
          "title", "name", "description", "transaction", "merchant", "payee", "particulars", "item",
        ],
        ["amount", "amount (pkr)", "amount (rs.)", "price", "cost", "value", "total"],
        ["type", "direction", "transaction type"],
        ["category", "tags", "group"], ["notes", "note", "memo", "details"],
        ["debit", "withdrawal", "money out"], ["credit", "deposit", "money in"],
        ["balance", "running balance"],
      ].map { aliases in lower.firstIndex(where: aliases.contains) ?? -1 }
    }
    func normalized() throws -> [String] {
      var names = Array(repeating: "", count: headers.count)
      for (n, i) in indices.enumerated() where i >= 0 {
        guard names.indices.contains(i), names[i].isEmpty else { throw Problem.invalid }
        names[i] = Self.names[n].lowercased()
      }
      guard (indices[6] < 0) == (indices[7] < 0) else { throw Problem.invalid }
      return names
    }
  }
  private struct Key: Hashable {
    let day: Date, title: String, value: Money, kind: Kind
    init(_ e: Entry) {
      day = Calendar.current.startOfDay(for: e.date)
      title = e.title
      value = e.value
      kind = e.kind
    }
  }
  init(_ data: Data, book: Book, wallet: UUID, columns: Columns? = nil) throws {
    guard let text = String(data: data, encoding: .utf8) else { throw Problem.invalid }
    let records = try Self.fields(text)
    let mapping = try columns ?? Columns(data)
    let headers = try mapping.normalized()
    guard records.count > 1, records.count <= 40001, let when = headers.firstIndex(of: "date"),
      let name = headers.firstIndex(of: "title"),
      book.availableAccounts.contains(where: { $0.id == wallet })
    else { throw Problem.invalid }
    var seen = Set(book.active.filter { $0.wallet == wallet }.map(Key.init))
    func clean(_ value: String) -> String {
      value.replacingOccurrences(of: "−", with: "-").replacingOccurrences(
        of: #"(?i)^\s*(PKR|RS\.?|₨)\s*"#, with: "", options: .regularExpression
      ).trimmingCharacters(in: .whitespacesAndNewlines)
    }
    let debit = headers.firstIndex(of: "debit")
    let credit = headers.firstIndex(of: "credit")
    let balance = headers.firstIndex(of: "balance")
    var previous: Money?
    let formats = [
      "yyyy-MM-dd", "d/M/yyyy", "d-M-yyyy", "d MMM yyyy", "MMMM d, yyyy", "MMMM d, yyyy h:mm a",
      "MMM d, yyyy", "MMM d, yyyy h:mm a",
    ].map { pattern in
      let fmt = DateFormatter()
      fmt.locale = Locale(identifier: "en_US_POSIX")
      fmt.dateFormat = pattern
      fmt.isLenient = false
      return fmt
    }
    let iso = ISO8601DateFormatter()
    for row in records.dropFirst() {
      guard row.count == headers.count else { throw Problem.invalid }
      let dateText = row[when].components(separatedBy: " → ")[0].trimmingCharacters(
        in: .whitespacesAndNewlines)
      guard
        let date = iso.date(from: dateText)
          ?? formats.lazy.compactMap({ $0.date(from: dateText) }).first
      else { throw Problem.invalid }
      let raw: String
      if let debit, let credit {
        let d = clean(row[debit]).isEmpty ? 0 : parse(clean(row[debit]))
        let c = clean(row[credit]).isEmpty ? 0 : parse(clean(row[credit]))
        guard let d, let c, (d > 0) != (c > 0) else { throw Problem.invalid }
        raw = d > 0 ? "-" + digits(d) : digits(c)
      } else if let amount = headers.firstIndex(of: "amount") {
        raw = clean(row[amount])
      } else {
        throw Problem.invalid
      }
      guard let n = parse(raw.hasPrefix("-") ? String(raw.dropFirst()) : raw), n > 0 else {
        throw Problem.invalid
      }
      let type =
        mapping.flow != .automatic && debit == nil
        ? mapping.flow == .expense ? "expense" : "income"
        : headers.firstIndex(of: "type").map {
          row[$0].lowercased().trimmingCharacters(in: .whitespaces)
        }
          ?? (raw.hasPrefix("-") ? "expense" : "income")
      guard ["expense", "income", "receive", "credit", "debit"].contains(type) else {
        if balance != nil { throw Problem.invalid }
        skipped += 1
        continue
      }
      let k: Kind = ["expense", "debit"].contains(type) ? .expense : .income
      if let balance {
        let value = clean(row[balance])
        guard let mag = parse(value.hasPrefix("-") ? String(value.dropFirst()) : value) else {
          throw Problem.invalid
        }
        let signed = value.hasPrefix("-") ? -mag : mag
        if let previous {
          guard previous + (k == .income ? n : -n) == signed else { throw Problem.excess }
          reconciled = true
        }
        previous = signed
      }
      let e = Entry(
        date: date, kind: k, wallet: wallet, value: n, title: row[name],
        category: headers.firstIndex(of: "category").map { row[$0] } ?? "Other",
        notes: headers.firstIndex(of: "notes").map { row[$0] } ?? "")
      if !seen.insert(Key(e)).inserted {
        skipped += 1
      } else {
        rows.append(e)
      }
    }
  }
}
