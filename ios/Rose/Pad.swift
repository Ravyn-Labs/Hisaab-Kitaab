import SwiftUI

struct Pad: View {
  @EnvironmentObject var s: Store
  @Binding var draft: Entry
  let close: () -> Void
  let details: () -> Void
  let save: (Entry, Bool) -> Bool
  @AppStorage("favorites") private var favorites = ""
  @State private var math = PadMath()
  @State private var calculator = false
  @State private var again = false
  @State private var noting = false
  @State private var changingDate = false
  @State private var discarding = false
  @State private var custom = false
  @State private var newName = ""
  @State private var compact = false
  @State private var tick = 0
  var income: Bool { draft.kind == .income }
  var categories: [String] {
    let starred = favorites.components(separatedBy: "|")
    let base =
      s.book.categoryList(income: income)
    var usage = [String: Int]()
    for r in s.book.active where r.kind == draft.kind { usage[r.category, default: 0] += 1 }
    return base.sorted { a, b in
      if (a == "Other") != (b == "Other") { return a == "Other" }
      if starred.contains(a) != starred.contains(b) { return starred.contains(a) }
      return (usage[a] ?? 0) > (usage[b] ?? 0)
    }
  }
  var body: some View {
    VStack(spacing: 5) {
      header
      categoryBar
      tools
      if calculator { keyRow(["+", "−", "×", "÷"]) }
      keyRow(["1", "2", "3"])
      keyRow(["4", "5", "6"])
      keyRow(["7", "8", "9"])
      keyRow([".", "0", "back"])
      Button {
        guard draft.value > 0 else { return }
        var entry = draft
        if entry.title.isEmpty {
          entry.title = entry.category == "Other" ? entry.kind.rawValue : entry.category
        }
        if save(entry, again) {
          math = PadMath()
          calculator = false
        }
      } label: {
        Text(income ? "Add income" : "Add expense").font(.anek(18, "SemiBold")).frame(
          maxWidth: .infinity, minHeight: 46
        ).foregroundStyle(Color.pair(0xFFFFFF, 0x2A111C)).background(
          Color.rose, in: RoundedRectangle(cornerRadius: 15))
      }.disabled(draft.value == 0).opacity(draft.value == 0 ? 0.55 : 1)
    }.buttonStyle(.plain).padding(.horizontal, 12).padding(.vertical, 9).background(
      Color.pad, in: RoundedRectangle(cornerRadius: 28)
    ).shadow(color: Color.wine.opacity(0.24), radius: 10, y: 2)
      .onGeometryChange(for: Bool.self) {
        $0.size.width < 360
      } action: {
        compact = $0
      }
      .sensoryFeedback(.selection, trigger: tick)
      .confirmationDialog(
        "Discard this payment?", isPresented: $discarding, titleVisibility: .visible
      ) { Button("Discard", role: .destructive, action: close) }
      .alert("Note", isPresented: $noting) {
        TextField("Note", text: $draft.notes)
        Button("Done") {}
      }
      .alert("New category", isPresented: $custom) {
        TextField("Name", text: $newName)
        Button("Add") {
          let name = newName.trimmingCharacters(in: .whitespaces)
          guard !name.isEmpty, !name.contains("|"), !categories.contains(name) else { return }
          if s.save({ try $0.saveCategory(name, old: nil, income: income) }) {
            draft.category = name
            newName = ""
          }
        }
        Button("Cancel", role: .cancel) {}
      }
      .sheet(isPresented: $changingDate) {
        DatePicker("Date", selection: $draft.date, displayedComponents: .date).datePickerStyle(
          .graphical
        ).padding().presentationDetents([.medium]).onChange(of: draft.date) { changingDate = false }
      }
  }
  var header: some View {
    HStack(spacing: 5) {
      Button {
        if math.input.isEmpty && draft.notes.isEmpty { close() } else { discarding = true }
      } label: {
        Image(systemName: "arrow.left").frame(width: 36, height: 44)
      }.accessibilityLabel("Back")
      Text(draft.kind.rawValue).font(.anek(15, "SemiBold"))
      VStack(spacing: 0) {
        Text("Rs. " + math.display).font(.anek(24, "Bold")).minimumScaleFactor(0.45).lineLimit(1)
        if math.isExpression {
          Text(math.value.map { "= Rs. " + digits($0) } ?? "Check amount").font(.anek(13))
        } else if let budget = s.book.plans.first(where: {
          $0.type == "Budget" && $0.category == draft.category
        }), !s.hide && !income {
          let left =
            budget.amount
            - s.current.filter { $0.category == draft.category }.map(\.spent).reduce(0, +)
            - draft.value
          Text(s.money(left) + " left").font(.anek(12)).foregroundStyle(
            left < 0 ? Color.red : .soft
          ).lineLimit(1)
        }
      }.frame(maxWidth: .infinity)
      Menu {
        ForEach(s.book.availableAccounts.filter { $0.kind != "Broker" }) { w in
          Button(w.name) { draft.wallet = w.id }
        }
      } label: {
        HStack(spacing: 4) {
          Image(systemName: "wallet.bifold")
          Text(s.book.wallets.first { $0.id == draft.wallet }?.name ?? "Account").lineLimit(1)
          Image(systemName: "chevron.down").font(.caption2)
        }.font(.anek(14, "SemiBold")).padding(.horizontal, 9).frame(maxWidth: 106, minHeight: 37)
          .background(Color.key, in: RoundedRectangle(cornerRadius: 12))
      }
    }.frame(minHeight: 44)
  }
  var categoryBar: some View {
    ScrollView(.horizontal, showsIndicators: false) {
      HStack(spacing: 7) {
        ForEach(categories, id: \.self) { name in
          let active = name == draft.category
          let marked = favorites.components(separatedBy: "|").contains(name)
          Button {
            draft.category = name
            tick += 1
          } label: {
            Label(name, systemImage: marked ? "star" : iconFor(name)).font(.anek(15, "SemiBold"))
              .padding(.horizontal, 12).frame(height: 42).foregroundStyle(
                active ? Color.card : Color.ink
              ).background(active ? Color.ink : Color.key, in: RoundedRectangle(cornerRadius: 13))
          }.contextMenu {
            Button(marked ? "Remove favourite" : "Favourite category") {
              var set = favorites.components(separatedBy: "|").filter { !$0.isEmpty && $0 != name }
              if !marked { set.append(name) }
              favorites = set.joined(separator: "|")
            }
          }
        }
        Button("Custom", systemImage: "plus") { custom = true }
      }
    }
  }
  var tools: some View {
    HStack(spacing: 6) {
      Button {
        noting = true
      } label: {
        Label(draft.notes.isEmpty ? "Note" : draft.notes, systemImage: "pencil")
      }
      Spacer()
      Button {
        changingDate = true
      } label: {
        Label(shortDay(draft.date), systemImage: "calendar")
      }
      Spacer()
      Button {
        calculator.toggle()
      } label: {
        Label("Calculator", systemImage: "plus.forwardslash.minus")
      }.foregroundStyle(calculator ? Color.rose : .soft)
      Spacer()
      Menu {
        Button("More details", action: details)
        Toggle("Add another", isOn: $again)
        Button("Clear") {
          math = PadMath()
          draft.value = 0
        }
      } label: {
        Label("More", systemImage: "ellipsis")
      }
    }.font(.anek(14, "Medium")).foregroundStyle(Color.soft).lineLimit(1).minimumScaleFactor(0.75)
      .frame(height: 34)
  }
  func keyRow(_ keys: [String]) -> some View {
    HStack(spacing: 6) {
      ForEach(keys, id: \.self) { key in
        Button {
          tick += 1
          math.press(key)
          draft.value = math.value ?? 0
        } label: {
          Group {
            if key == "back" {
              Image(systemName: "delete.left")
            } else {
              Text(key).font(.anek(22, "Medium"))
            }
          }
          .frame(maxWidth: .infinity, minHeight: compact ? 40 : 44).background(
            Color.key, in: RoundedRectangle(cornerRadius: 14))
        }.accessibilityLabel(key == "back" ? "Delete digit" : key)
      }
    }
  }
}
