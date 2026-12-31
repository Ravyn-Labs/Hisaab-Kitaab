import SwiftUI

struct Calculator: View {
  @Binding var text: String
  @State var second = ""
  @State var op = "+"
  var result: Money? {
    guard let a = parse(text), let b = parse(second) else { return nil }
    let n: Decimal
    switch op {
    case "+": n = Decimal(a) + Decimal(b)
    case "−": n = Decimal(a) - Decimal(b)
    case "×": n = Decimal(a) * Decimal(b) / 100
    default:
      guard b > 0 else { return nil }
      n = Decimal(a) * 100 / Decimal(b)
    }
    guard n >= 0, n <= Decimal(100_000_000_000_099 as Int64) else { return nil }
    return NSDecimalNumber(decimal: n + Decimal(0.5)).int64Value
  }
  var body: some View {
    DisclosureGroup("Calculator") {
      Picker("Operation", selection: $op) {
        ForEach(["+", "−", "×", "÷"], id: \.self) { Text($0) }
      }.pickerStyle(.segmented)
      Amount(label: "Second number", text: $second)
      if let result {
        Button("Use " + digits(result)) {
          text = digits(result)
          second = ""
        }
      }
    }
  }
}
struct FundActions: View {
  @EnvironmentObject var s: Store
  let plan: Plan
  @State var input = ""
  var body: some View {
    let balance = plan.saved ?? 0
    LabeledContent("Set aside", value: s.money(balance))
    Amount(label: "Amount", text: $input)
    ForEach((s.book.movements ?? []).filter { $0.subject == plan.id }.reversed()) { m in
      LabeledContent(shortDay(m.date), value: s.money(m.amount))
    }
    Button("Set money aside") { move(true) }
    Button("Take out") { move(false) }.disabled(balance == 0)
  }
  func move(_ adding: Bool) {
    guard let amount = parse(input), amount > 0 else { return }
    if s.save({ try $0.reserve(plan.id, adding ? amount : -amount) }) { input = "" }
  }
}
struct BrokerValue: View {
  @EnvironmentObject var s: Store
  let wallet: Wallet
  @State private var target = ""
  @State private var cash = ""
  @State private var includeCash = true
  @State var value = ""
  var body: some View {
    if let current = wallet.market { LabeledContent("Market value", value: s.money(current)) }
    let deposits = s.current.filter {
      $0.kind == .transfer && $0.to == wallet.id && $0.inTransit != true
    }.map(\.value).reduce(0, +)
    LabeledContent("Added this month", value: s.money(deposits))
    if let goal = wallet.investmentTarget, goal > 0 {
      LabeledContent("Left to invest", value: s.money(max(0, goal - deposits)))
    }
    DisclosureGroup("Monthly target") {
      Amount(label: "Target amount", text: $target)
      Button("Save target") {
        if let n = parse(target), let i = s.book.wallets.firstIndex(where: { $0.id == wallet.id }) {
          s.save { $0.wallets[i].investmentTarget = n }
          target = ""
        }
      }
    }
    if let latest = wallet.market {
      LabeledContent("Change from book value", value: s.money(latest - s.book.balance(wallet)))
    }
    Amount(label: "Current value", text: $value)
    Toggle("Value includes uninvested cash", isOn: $includeCash)
    if !includeCash { Amount(label: "Cash waiting to invest", text: $cash) }
    Button("Update value") {
      if let raw = parse(value), let extra = parse(includeCash ? "0" : cash),
        let i = s.book.wallets.firstIndex(where: { $0.id == wallet.id })
      {
        let v = raw + extra
        s.save {
          $0.wallets[i].market = v
          if $0.valuations == nil { $0.valuations = [] }
          $0.valuations?.append(Movement(subject: wallet.id, amount: v))
        }
        value = ""
      }
    }
  }
}
struct StatementShare: View {
  @EnvironmentObject var s: Store
  let name: String
  let loans: [Entry]
  var body: some View {
    if !s.hide {
      ShareLink(
        item: ([name + " · Hisaab Kitaab"]
          + loans.map { e in
            let direction = [Kind.borrow, .otherPaid].contains(e.kind) ? "I owe" : "You owe"
            return e.date.formatted(date: .abbreviated, time: .omitted) + " · " + e.title + " · "
              + direction + " " + s.money(s.book.left(e, name))
          }).joined(separator: "\n")
      ) { Text("Share statement") }
    }
  }
}
