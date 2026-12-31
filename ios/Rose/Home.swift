import SwiftUI

struct MonthBar: View {
  @EnvironmentObject var s: Store
  var body: some View {
    HStack(spacing: 3) {
      Button {
        move(-1)
      } label: {
        Image(systemName: "chevron.left").frame(width: 32, height: 38)
      }.accessibilityLabel("Previous month")
      Menu {
        ForEach(0..<36, id: \.self) { i in
          let month = Calendar.current.date(byAdding: .month, value: -i, to: s.periodMonth(Date()))!
          Button(month.formatted(.dateTime.month(.wide).year())) { s.month = month }
        }
      } label: {
        Text(s.month, format: .dateTime.month(.abbreviated).year()).font(.anek(16, "SemiBold"))
      }
      Button {
        move(1)
      } label: {
        Image(systemName: "chevron.right").frame(width: 32, height: 38)
      }.accessibilityLabel("Next month")
    }.font(.system(size: 14, weight: .semibold)).foregroundStyle(Color.ink).buttonStyle(.borderless)
  }
  func move(_ n: Int) { s.month = Calendar.current.date(byAdding: .month, value: n, to: s.month)! }
}
struct DayList: View {
  let rows: [Entry]
  var body: some View {
    let grouped = Dictionary(grouping: rows) { Calendar.current.startOfDay(for: $0.date) }
    LazyVStack(alignment: .leading, spacing: 6) {
      ForEach(grouped.keys.sorted(by: >), id: \.self) { date in
        Text(shortDay(date)).font(.anek(15, "SemiBold")).foregroundStyle(Color.soft).padding(
          .top, 6)
        ForEach(grouped[date] ?? []) { e in
          Row(e: e).buttonStyle(.plain).padding(.horizontal, 12).shopCard()
        }
      }
    }
  }
}
struct Activity: View {
  @EnvironmentObject var s: Store
  @State var search = ""
  @State var type: Kind?
  @State var account: UUID?
  @State var category = ""
  @State var min = ""
  @State var max = ""
  @State var people = false
  @State var filter = false
  @State var reversed = false
  @State var custom = false
  @State var from = Date().addingTimeInterval(-2_592_000)
  @State var to = Date()
  @State var restoring: Entry?
  var body: some View {
    let rows = (reversed ? s.book.rows.filter(\.void).reversed().map { $0 } : s.book.active).filter(
      matches)
    VStack(alignment: .leading, spacing: 10) {
      ShopHeader(title: "Activity") {
        Button {
          reversed.toggle()
        } label: {
          Image(systemName: "clock.arrow.circlepath").frame(width: 44, height: 44)
        }.accessibilityLabel("Reversed transactions")
      }
      HStack {
        Image(systemName: "magnifyingglass")
        TextField("Search", text: $search)
        if !search.isEmpty {
          Button {
            search = ""
          } label: {
            Image(systemName: "xmark")
          }
        }
      }.padding(14).background(RoundedRectangle(cornerRadius: 14).stroke(Color.thread)).padding(
        .horizontal, 16)
      ScrollView(.horizontal, showsIndicators: false) {
        HStack(spacing: 8) {
          chip(
            "Filters",
            active: custom || account != nil || !category.isEmpty || !min.isEmpty || !max.isEmpty
          ) { filter = true }
          chip("All", active: type == nil && !people) {
            type = nil
            people = false
          }
          ForEach([Kind.expense, .income, .transfer]) { k in
            chip(k.rawValue, active: type == k) {
              type = k
              people = false
            }
          }
          chip("People & refunds", active: people) {
            type = nil
            people = true
          }
        }.padding(.horizontal, 16)
      }
      ScrollView {
        if reversed {
          HStack {
            Text("Reversed").font(.anek(18, "SemiBold"))
            Spacer()
            Button("Done") { reversed = false }
          }.padding(.horizontal)
          ForEach(rows) { e in
            Button {
              restoring = e
            } label: {
              HStack {
                Text(e.title)
                Spacer()
                Text(s.money(e.value))
                Image(systemName: "arrow.uturn.backward")
              }.padding().shopCard()
            }.padding(.horizontal)
          }
        } else {
          DayList(rows: rows).padding(.horizontal, 16)
        }
        if rows.isEmpty {
          ContentUnavailableView("No payments found", systemImage: "magnifyingglass")
        }
      }.scrollDismissesKeyboard(.immediately)
    }.sheet(isPresented: $filter) {
      NavigationStack {
        Form {
          Picker("Account", selection: $account) {
            Text("All").tag(nil as UUID?)
            ForEach(s.book.wallets) { Text($0.name).tag(Optional($0.id)) }
          }
          TextField("Category", text: $category)
          Amount(label: "Minimum amount", text: $min)
          Amount(label: "Maximum amount", text: $max)
          Toggle("Custom dates", isOn: $custom)
          if custom {
            DatePicker("From", selection: $from, in: ...to, displayedComponents: .date)
            DatePicker("To", selection: $to, in: from..., displayedComponents: .date)
          }
          Button("Reset filters") {
            account = nil
            category = ""
            min = ""
            max = ""
            custom = false
            type = nil
            people = false
          }
        }.rosePage("Filters").toolbar { Button("Done") { filter = false } }
      }
    }.confirmationDialog(
      "Restore this transaction?",
      isPresented: Binding(get: { restoring != nil }, set: { if !$0 { restoring = nil } }),
      titleVisibility: .visible, presenting: restoring
    ) { e in Button("Restore") { s.save { try $0.restore(e) } } }
  }
  func chip(_ title: String, active: Bool, action: @escaping () -> Void) -> some View {
    Button(action: action) {
      Text(title).font(.anek(15, "Medium")).padding(.horizontal, 14).frame(height: 36).background(
        active ? Color.pinkTile : Color.card, in: RoundedRectangle(cornerRadius: 12)
      ).foregroundStyle(Color.ink)
    }
  }
  func matches(_ e: Entry) -> Bool {
    if custom
      && (e.date < Calendar.current.startOfDay(for: from)
        || Calendar.current.startOfDay(for: e.date) > to)
    {
      return false
    }
    if people && [.expense, .income, .transfer].contains(e.kind) { return false }
    return (type == nil || type == e.kind)
      && (account == nil || account == e.wallet || account == e.to)
      && (category.isEmpty || e.category.localizedCaseInsensitiveContains(category))
      && e.value >= (parse(min) ?? 0) && e.value <= (parse(max) ?? .max)
      && (search.isEmpty
        || [e.title, e.notes, e.person, e.category, e.event].joined(separator: " ")
          .localizedCaseInsensitiveContains(search))
  }
}
