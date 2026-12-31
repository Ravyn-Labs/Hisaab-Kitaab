import SwiftUI

struct Wallets: View {
  @EnvironmentObject var s: Store
  var body: some View {
    VStack(spacing: 0) {
      ShopHeader(title: "Wallets") {
        NavigationLink {
          WalletForm()
        } label: {
          Image(systemName: "plus").frame(width: 40, height: 40)
        }.accessibilityLabel("Add account")
      }
      ScrollView {
        VStack(alignment: .leading, spacing: 14) {
          HStack {
            Text("Accounts").font(.anek(21, "SemiBold"))
            Spacer()
            Text(s.money(s.book.combined)).font(.anek(21, "SemiBold"))
          }
          ForEach(["Cash and banks", "Credit cards", "Brokers", "Archived"], id: \.self) {
            section in
            let accounts = s.book.wallets.filter {
              ($0.archived == true
                ? "Archived"
                : $0.kind == "Credit card"
                  ? "Credit cards" : $0.kind == "Broker" ? "Brokers" : "Cash and banks") == section
            }
            if !accounts.isEmpty {
              if section != "Cash and banks" { Text(section).font(.anek(19, "SemiBold")) }
              VStack(spacing: 0) {
                ForEach(accounts) { w in
                  if w.id != accounts.first?.id { Divider().padding(.leading, 62) }
                  NavigationLink {
                    AccountPage(id: w.id)
                  } label: {
                    HStack(spacing: 12) {
                      Mark(name: w.name)
                      VStack(alignment: .leading) {
                        Text(w.name).font(.anek(17, "Medium"))
                        Text(w.kind + (w.suffix.map { " · ••" + $0 } ?? "")).font(.anek(14))
                          .foregroundStyle(Color.soft)
                      }
                      Spacer()
                      Text(s.money(w.market ?? s.book.balance(w))).font(.anek(17, "SemiBold"))
                        .lineLimit(1).minimumScaleFactor(0.56)
                      Image(systemName: "chevron.right").font(.caption).foregroundStyle(Color.soft)
                    }.padding(13).contentShape(Rectangle())
                  }
                }
              }.shopCard()
            }
          }
          NavigationLink {
            WalletForm()
          } label: {
            Label("Add account", systemImage: "plus").foregroundStyle(Color.rose)
          }
          Text("Funds").font(.anek(21, "SemiBold"))
          NavigationLink {
            Planning(type: "Fund")
          } label: {
            VStack(alignment: .leading, spacing: 9) {
              ForEach(s.book.plans.filter { $0.type == "Fund" || $0.type == "Held for someone" }) {
                p in
                LabeledContent(p.name, value: s.money(p.saved ?? 0))
              }
              Label("Manage funds", systemImage: "tray.2").foregroundStyle(Color.rose)
            }.frame(maxWidth: .infinity, alignment: .leading).padding(14).shopCard()
          }
          let names = Array(Set(s.book.active.flatMap { $0.debts.keys })).sorted()
          if !names.isEmpty {
            Text("People").font(.anek(21, "SemiBold"))
            VStack(spacing: 0) {
              ForEach(names, id: \.self) { p in
                if p != names.first { Divider().padding(.leading, 66) }
                NavigationLink {
                  PersonPage(name: p)
                } label: {
                  let loans = s.book.active.filter { $0.debts[p] != nil }
                  let mine = loans.filter { [Kind.lend, .split].contains($0.kind) }.map {
                    s.book.left($0, p)
                  }.reduce(0, +)
                  let theirs = loans.filter { [Kind.borrow, .otherPaid].contains($0.kind) }.map {
                    s.book.left($0, p)
                  }.reduce(0, +)
                  HStack {
                    Mark(name: p)
                    Text(p).font(.anek(17, "Medium"))
                    Spacer()
                    VStack(alignment: .trailing) {
                      if mine > 0 { Text("Owes you " + s.money(mine)).foregroundStyle(Color.jade) }
                      if theirs > 0 {
                        Text("You owe " + s.money(theirs)).foregroundStyle(Color.berry)
                      }
                      if mine + theirs == 0 { Text("Settled").foregroundStyle(Color.jade) }
                    }.font(.anek(15, "Medium"))
                  }.padding(12).contentShape(Rectangle())
                }
              }
            }.shopCard()
          }
          NavigationLink {
            SpendingPlan()
          } label: {
            Label("Available to spend", systemImage: "calendar").padding().frame(
              maxWidth: .infinity, alignment: .leading
            ).shopCard()
          }
          NavigationLink("Budgets, funds and bills") { Planning() }
          NavigationLink("Settings") { Settings() }
        }.padding(16).buttonStyle(.plain)
      }
    }.background(Color.paper).foregroundStyle(Color.ink)
  }
}
struct AccountPage: View {
  @EnvironmentObject var s: Store
  let id: UUID
  @State private var name = ""
  @State private var hint = ""
  @State private var actual = ""
  @State private var archive = false
  var body: some View {
    List {
      if let w = s.book.wallets.first(where: { $0.id == id }) {
        let balance = s.book.balance(w)
        Section(w.kind) {
          Text(w.name).font(.anek(20, "SemiBold"))
          Text(s.money(balance)).font(.anek(34, "Bold"))
          if w.archived != true {
            if w.kind == "Credit card" || w.kind == "Broker",
              let first = s.book.availableAccounts.first(where: {
                !["Credit card", "Broker"].contains($0.kind)
              })
            {
              NavigationLink(w.kind == "Credit card" ? "Pay card" : "Send money") {
                Editor(
                  kind: .transfer,
                  preset: Entry(
                    kind: .transfer, wallet: first.id, value: 0,
                    title: w.kind == "Credit card" ? "Card payment" : "Broker deposit", to: id))
              }
            }
            if w.kind == "Broker" {
              BrokerValue(wallet: w)
              NavigationLink("Record dividend") {
                Editor(
                  kind: .income,
                  preset: Entry(
                    kind: .income, wallet: w.id, value: 0, title: "Dividends", category: "Dividends"
                  ))
              }
              NavigationLink("Free to invest") { SpendingPlan() }
              ForEach(s.book.active.filter { $0.to == w.id && $0.inTransit == true }) { item in
                Button("Mark received · " + s.money(item.value)) {
                  s.save { b in
                    if let i = b.rows.firstIndex(where: { $0.id == item.id }) {
                      b.history.append(b.rows[i])
                      b.rows[i].inTransit = false
                    }
                  }
                }
              }
              ForEach((s.book.valuations ?? []).filter { $0.subject == id }.reversed()) { m in
                LabeledContent(shortDay(m.date), value: s.money(m.amount))
              }
            }
          }
        }
        Section("Account details") {
          TextField("Account name", text: $name)
          if w.kind != "Cash" {
            TextField("Last four digits", text: $hint).keyboardType(.numberPad)
          }
          Button("Save changes") {
            s.save { b in
              guard let i = b.wallets.firstIndex(where: { $0.id == id }) else {
                throw Problem.invalid
              }
              b.wallets[i].name = name
              b.wallets[i].suffix = hint.isEmpty ? nil : hint
            }
          }.disabled(
            name.trimmingCharacters(in: .whitespaces).isEmpty
              || (!hint.isEmpty && (hint.count != 4 || !hint.allSatisfy(\.isNumber))))
          Button(w.archived == true ? "Unarchive" : "Archive") { archive = true }.disabled(
            w.archived != true && s.book.availableAccounts.count <= 1
          )
          .confirmationDialog(
            "Change account visibility? Recorded balances and payments will stay in your ledger.",
            isPresented: $archive, titleVisibility: .visible
          ) {
            Button("Continue") {
              s.save { b in
                if let i = b.wallets.firstIndex(where: { $0.id == id }) {
                  b.wallets[i].archived = w.archived != true
                }
              }
            }
          }
        }.onAppear {
          name = w.name
          hint = w.suffix ?? ""
        }
        if w.kind != "Broker" {
          Section("Check balance") {
            if let day = w.checked { Text("Last checked " + shortDay(day)) }
            Amount(
              label: w.kind == "Credit card" ? "Actual amount owed" : "Actual balance",
              text: $actual)
            if let n = parse(actual) {
              let diff = (w.kind == "Credit card" ? -n : n) - balance
              LabeledContent("Difference", value: s.money(diff))
              if diff == 0 {
                Button("Mark checked") {
                  s.save { b in
                    if let i = b.wallets.firstIndex(where: { $0.id == id }) {
                      b.wallets[i].checked = Date()
                    }
                  }
                  actual = ""
                }
              } else {
                NavigationLink("Record missing payment") {
                  Editor(
                    kind: diff > 0 ? .income : .expense,
                    preset: Entry(
                      kind: diff > 0 ? .income : .expense, wallet: id, value: abs(diff),
                      title: "Balance difference"))
                }
              }
            }
          }
        }
        Section("Activity") {
          ForEach(s.book.active.filter { $0.wallet == id || $0.to == id }) { e in Row(e: e) }
        }
      }
    }.rosePage("Account")
  }
}
struct PersonPage: View {
  @EnvironmentObject var s: Store
  @State var name: String
  @State private var newName = ""
  @State private var show = false
  var body: some View {
    let loans = s.book.active.filter { $0.debts[name] != nil }
    List {
      ForEach(loans) { e in
        Section(e.kind.rawValue) {
          Row(e: e)
          DebtPanel(e: e, p: name)
        }
      }
      Section("Activity") {
        ForEach(s.book.active.filter { $0.person == name || $0.debts[name] != nil }) { e in
          Row(e: e)
        }
      }
      StatementShare(name: name, loans: loans)
      Button("Rename") {
        newName = name
        show = true
      }
    }.rosePage(name).alert("Rename person", isPresented: $show) {
      TextField("Name", text: $newName)
      Button("Save") {
        if s.save({ try $0.rename(name, to: newName) }) {
          name = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        }
      }
      Button("Cancel", role: .cancel) {}
    }
  }
}
struct SpendingPlan: View {
  @EnvironmentObject var s: Store
  @AppStorage("reserve") private var reserve = "0"
  var body: some View {
    let plan = s.book.forecast(start: s.start, extra: parse(reserve) ?? 0)
    List {
      Section("Available to spend") {
        Text(s.money(max(0, plan.available))).font(.anek(34, "Bold"))
        LabeledContent("Per day · \(plan.days) days", value: s.money(plan.daily))
        if plan.available < 0 { LabeledContent("Shortfall", value: s.money(-plan.available)) }
        LabeledContent("Free to invest", value: s.money(plan.invest))
      }
      Section("How it’s calculated") {
        LabeledContent("Combined balance", value: s.money(plan.cash))
        LabeledContent("Set aside and held", value: s.money(plan.reserved))
        LabeledContent("Credit card debt", value: s.money(plan.cards))
        LabeledContent("I owe", value: s.money(plan.people))
        LabeledContent("Bills due", value: s.money(plan.bills))
        if let budget = plan.remaining { LabeledContent("Budget left", value: s.money(budget)) }
        Amount(label: "Extra reserve", text: $reserve)
        Text(
          "The daily amount is capped by your remaining budget. Money owed to you and expected income are excluded."
        ).font(.anek(14)).foregroundStyle(Color.soft)
      }
    }.rosePage("Spending plan")
  }
}
