import Foundation

struct PadMath {
  static let operators = "+−×÷"
  var input = ""
  var isExpression: Bool { input.contains(where: Self.operators.contains) }
  mutating func press(_ key: String) {
    if key == "back" {
      if !input.isEmpty { input.removeLast() }
      return
    }
    guard input.count < 64 else { return }
    if Self.operators.contains(key) {
      guard let last = input.last else { return }
      if Self.operators.contains(last) { input.removeLast() }
      input += key
      return
    }
    let n = String(input.reversed().prefix { !Self.operators.contains($0) }.reversed())
    if key == "." {
      if !n.contains(".") { input += n.isEmpty ? "0." : "." }
      return
    }
    guard key.count == 1, let char = key.first, char.isNumber, parse(n + key) != nil else { return }
    if n == "0" { input.removeLast() }
    input += key
  }
  var display: String {
    var line = ""
    var n = ""
    func show(_ part: String) -> String {
      let pair = part.components(separatedBy: ".")
      let first = Int64(pair[0]) ?? 0
      return first.formatted(.number.locale(Locale(identifier: "en_US")))
        + (pair.count == 2 ? "." + pair[1] : "")
    }
    for c in input {
      if Self.operators.contains(c) {
        line += show(n) + " " + String(c) + " "
        n = ""
      } else {
        n.append(c)
      }
    }
    if !n.isEmpty || line.isEmpty { line += show(n) }
    return line
  }
  var value: Money? {
    var source = input
    if let last = source.last, Self.operators.contains(last) { source.removeLast() }
    let terms = source.split(
      omittingEmptySubsequences: false, whereSeparator: Self.operators.contains)
    guard let first = terms.first, let initial = parse(String(first)) else { return nil }
    var total = Decimal.zero
    var part = Decimal(initial) / 100
    for (i, op) in source.filter(Self.operators.contains).enumerated() {
      guard let n = parse(String(terms[i + 1])) else { return nil }
      let rhs = Decimal(n) / 100
      switch op {
      case "×": part *= rhs
      case "÷":
        guard rhs != 0 else { return nil }
        part /= rhs
      default:
        total += part
        part = op == "+" ? rhs : -rhs
      }
    }
    var paisa = (total + part) * 100
    var rounded = Decimal.zero
    NSDecimalRound(&rounded, &paisa, 0, .plain)
    guard !rounded.isNaN, rounded > 0, rounded <= Decimal(100_000_000_000_099 as Int64) else {
      return nil
    }
    return NSDecimalNumber(decimal: rounded).int64Value
  }
}
