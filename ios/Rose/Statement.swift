import Foundation

enum Statement {
  static func csv(_ text: String) throws -> Data {
    let pattern = try NSRegularExpression(
      pattern:
        #"^(\d{4}-\d\d-\d\d|\d\d/\d\d/\d{4})\s+(.+?)\s+([+-]?[\d,.]+)\s*(CR|DR)?\s+(-?[\d,.]+)$"#,
      options: .caseInsensitive)
    var lines = ["Date,Title,Amount,Balance"]
    for raw in text.components(separatedBy: .newlines) {
      let line = raw.trimmingCharacters(in: .whitespaces)
      guard let match = pattern.firstMatch(in: line, range: NSRange(line.startIndex..., in: line))
      else {
        if line.range(of: #"^\d{2,4}[-/]\d\d[-/]"#, options: .regularExpression) != nil {
          throw Problem.invalid
        }
        continue
      }
      func group(_ n: Int) -> String {
        Range(match.range(at: n), in: line).map { String(line[$0]) } ?? ""
      }
      let date = group(1)
      let iso =
        date.contains("/") ? date.split(separator: "/").reversed().joined(separator: "-") : date
      let amount = group(3).replacingOccurrences(of: ",", with: "")
      let direction = group(4).uppercased()
      guard !amount.hasPrefix("-") || direction != "CR" else { throw Problem.invalid }
      let sign = direction == "DR" && !amount.hasPrefix("-") ? "-" : ""
      lines.append(
        [
          iso, "\"" + group(2).replacingOccurrences(of: "\"", with: "\"\"") + "\"",
          sign + amount.replacingOccurrences(of: "+", with: ""),
          group(5).replacingOccurrences(of: ",", with: ""),
        ].joined(separator: ","))
    }
    guard lines.count > 2 else { throw Problem.invalid }
    return Data(lines.joined(separator: "\n").utf8)
  }
}
