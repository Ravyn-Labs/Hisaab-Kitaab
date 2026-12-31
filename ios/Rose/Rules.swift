import SwiftUI

struct Rules: View {
  @EnvironmentObject var s: Store
  @State private var editing: PaymentRule?
  @State private var remove: PaymentRule?
  var body: some View {
    List {
      Section {
        Button("Add a rule", systemImage: "plus") { editing = PaymentRule(income: false) }
        Text(
          "Use the whole merchant name or the beginning of a name. A rule suggests details for you to check in Review."
        ).font(.footnote).foregroundStyle(Color.soft)
      }
      ForEach(s.book.rules ?? []) { rule in
        Section {
          Button {
            editing = rule
          } label: {
            VStack(alignment: .leading, spacing: 4) {
              Text(
                rule.merchant.isEmpty
                  ? "Account ending in " + (rule.hint ?? "")
                  : rule.merchant + (rule.prefix ? "…" : "")
              ).font(.anek(19, "SemiBold"))
              Text(
                [rule.category, s.book.wallets.first { $0.id == rule.account }?.name, rule.title]
                  .compactMap { $0 }.joined(separator: " · ")
              ).font(.anek(16)).foregroundStyle(Color.soft)
            }
          }
          Toggle(
            "Enabled",
            isOn: Binding(
              get: { rule.enabled },
              set: { on in
                var next = rule
                next.enabled = on
                s.save { $0.setRule(next) }
              }))
          if rule.enabled && rule.category != nil {
            NavigationLink("Preview past payments") { RulePreview(rule: rule) }
          }
          Button("Delete rule", role: .destructive) { remove = rule }
        }
      }
      if let undo = s.book.categoryUndo, !undo.isEmpty {
        Button("Undo last category change (\(undo.count))") {
          s.save { try $0.applyCategories(undo, undo: true) }
        }
      }
      let saved = s.book.active.filter { $0.remember == true }
      if !saved.isEmpty {
        Section("Remembered payments") {
          ForEach(saved) { e in
            HStack {
              Text(e.source?.party ?? e.title)
              Spacer()
              Button("Forget") {
                s.save { book in
                  if let i = book.rows.firstIndex(where: { $0.id == e.id }) {
                    book.rows[i].remember = false
                  }
                }
              }
            }
          }
        }
      }
    }.rosePage("Payment rules").sheet(item: $editing) { rule in
      NavigationStack { RuleForm(rule: rule) }
    }
    .confirmationDialog(
      "Delete this rule?",
      isPresented: Binding(get: { remove != nil }, set: { if !$0 { remove = nil } }),
      titleVisibility: .visible, presenting: remove
    ) { rule in
      Button("Delete", role: .destructive) { s.save { $0.rules?.removeAll { $0.id == rule.id } } }
    }
  }
}
private struct RuleForm: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  @State var rule: PaymentRule
  @State private var low = ""
  @State private var high = ""
  @State private var hint = ""
  @State private var title = ""
  @State private var error = ""
  @State private var started = false
  var body: some View {
    Form {
      Section("Match") {
        TextField("Merchant", text: $rule.merchant)
        Toggle("Starts with these words", isOn: $rule.prefix)
        Picker("Direction", selection: $rule.income) {
          Text("Expense").tag(Optional(false))
          Text("Received").tag(Optional(true))
          Text("Both").tag(nil as Bool?)
        }.onChange(of: rule.income) { rule.category = nil }
        TextField("Last four digits", text: $hint).keyboardType(.numberPad)
        Amount(label: "Minimum amount", text: $low)
        Amount(label: "Maximum amount", text: $high)
      }
      Section("Suggest") {
        if let incoming = rule.income {
          Picker("Category", selection: $rule.category) {
            Text("No change").tag(nil as String?)
            ForEach(
              s.book.categoryList(income: incoming),
              id: \.self
            ) { cat in Text(cat).tag(Optional(cat)) }
          }
        }
        Picker("Account", selection: $rule.account) {
          Text("No change").tag(nil as UUID?)
          ForEach(s.book.availableAccounts) { w in Text(w.name).tag(Optional(w.id)) }
        }
        TextField("Description", text: $title)
      }
      if !error.isEmpty { Text(error).foregroundStyle(Color.berry) }
      Button("Save rule", action: save)
    }.rosePage("Payment rule").onAppear {
      guard !started else { return }
      low = rule.minimum.map(digits) ?? ""
      high = rule.maximum.map(digits) ?? ""
      title = rule.title ?? ""
      hint = rule.hint ?? ""
      started = true
    }
  }
  func save() {
    let key = rule.merchant.trimmingCharacters(in: .whitespacesAndNewlines)
    let description = title.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !PaymentRule.normalize(key).isEmpty || (key.isEmpty && !hint.isEmpty),
      hint.isEmpty || (hint.count == 4 && hint.allSatisfy(\.isNumber))
    else {
      error = "Enter a merchant or four account digits."
      return
    }
    guard let min = parse(low.isEmpty ? "0" : low),
      let max = parse(high.isEmpty ? "1000000000000.99" : high), min <= max
    else {
      error = "Check the amount range."
      return
    }
    guard rule.account != nil || rule.category != nil || !description.isEmpty else {
      error = "Choose a detail to suggest."
      return
    }
    rule.merchant = key
    rule.hint = hint.isEmpty ? nil : hint
    rule.minimum = low.isEmpty ? nil : min
    rule.maximum = high.isEmpty ? nil : max
    rule.title = description.isEmpty ? nil : description
    if s.save({ $0.setRule(rule) }) { dismiss() }
  }
}
private struct RulePreview: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  let rule: PaymentRule
  @State private var ignored = Set<UUID>()
  @State private var confirm = false
  var body: some View {
    let changes = s.book.categoryChanges(rule)
    let selected = changes.filter { !ignored.contains($0.id) }
    let entries = Dictionary(uniqueKeysWithValues: s.book.active.map { ($0.id, $0) })
    List {
      Text("Only the category will change. Accounts, amounts and descriptions stay the same.")
      Button("Change category for \(selected.count) payments") { confirm = true }.disabled(
        selected.isEmpty)
      ForEach(changes) { change in
        if let e = entries[change.id] {
          Toggle(
            isOn: Binding(
              get: { !ignored.contains(e.id) },
              set: { enabled in if enabled { ignored.remove(e.id) } else { ignored.insert(e.id) } })
          ) {
            VStack(alignment: .leading) {
              Text(e.title + " · " + s.money(e.value))
              Text(shortDay(e.date) + " · " + change.before + " → " + change.after).font(.caption)
            }
          }
        }
      }
    }.rosePage("Past payments").confirmationDialog(
      "Apply this category to the selected payments?", isPresented: $confirm,
      titleVisibility: .visible
    ) {
      Button("Apply") { if s.save({ try $0.applyCategories(selected) }) { dismiss() } }
    }
  }
}
