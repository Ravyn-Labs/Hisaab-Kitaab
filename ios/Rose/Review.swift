import SwiftUI

struct Review: View {
  @EnvironmentObject var s: Store
  @State private var message = ""
  @State private var status = ""
  @State private var expanded = false
  @State private var duplicate: AlertItem?
  @State private var discarded: AlertItem?
  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 14) {
        DisclosureGroup("Add a bank message", isExpanded: $expanded) {
          TextField("Paste an SMS or notification", text: $message, axis: .vertical).lineLimit(
            2...6
          ).padding(.vertical).accessibilityIdentifier("review.message")
          Button("Add to Review") {
            guard let alert = AlertItem(message) else {
              status = "Couldn’t identify one payment. Check the amount and direction."
              return
            }
            if s.book.seenAlert(alert) {
              duplicate = alert
              return
            }
            if s.save({ try $0.receive(alert) }) {
              message = ""
              status = ""
              expanded = false
            }
          }.buttonStyle(.borderedProminent)
          if !status.isEmpty { Text(status).foregroundStyle(.red) }
        }.padding().shopCard()
        if let a = discarded {
          HStack {
            Text("Alert dismissed")
            Spacer()
            Button("Undo") { if s.save({ try $0.receive(a) }) { discarded = nil } }
          }.padding().shopCard()
        }
        if s.book.alerts.isEmpty {
          ContentUnavailableView(
            "All caught up", systemImage: "tray",
            description: Text("New bank messages will appear here for your review."))
        }
        ForEach(s.book.alerts.sorted { $0.date > $1.date }) { a in
          Button {
            selected = a
          } label: {
            HStack(spacing: 12) {
              Mark(name: s.book.wallets.first { a.hint != nil && $0.suffix == a.hint }?.name ?? "")
              VStack(alignment: .leading) {
                Text(a.party).font(.anek(17, "SemiBold"))
                Text(shortDay(a.date) + (a.hint.map { " · ••" + $0 } ?? "")).font(.anek(14))
                  .foregroundStyle(Color.soft)
              }
              Spacer()
              Text((s.hide ? "" : a.out ? "−" : "+") + s.money(a.amount)).font(
                .anek(18, "SemiBold")
              ).foregroundStyle(a.out ? Color.berry : .jade)
              Image(systemName: "chevron.right").font(.caption)
            }.padding().shopCard()
          }.buttonStyle(.plain)
        }
      }.padding(16)
    }.background(Color.paper).rosePage("Review inbox")
      .confirmationDialog(
        "This looks like a duplicate. Keep both payments?",
        isPresented: Binding(get: { duplicate != nil }, set: { if !$0 { duplicate = nil } }),
        titleVisibility: .visible, presenting: duplicate
      ) { alert in
        Button("Keep both") {
          if s.save({ $0.alerts.append(alert) }) {
            message = ""
            expanded = false
          }
        }
      }
      .sheet(item: $selected) { alert in
        NavigationStack {
          AlertPage(a: alert) { dismissed in
            selected = nil
            if dismissed { discarded = alert }
          }
        }
      }
  }
  @State private var selected: AlertItem?
}
struct AlertPage: View {
  @EnvironmentObject var s: Store
  let a: AlertItem
  var finish: (Bool) -> Void
  @State private var wallet: UUID?
  @State private var category = "Other"
  @State private var remember = false
  @State private var confirm: Entry?
  @State private var applied = false
  @State private var title = ""
  @State private var initialized = false
  @State private var notes = ""
  @State private var date = Date()
  @State private var matched = false
  @State private var conflict = false
  func draft(_ id: UUID) -> Entry {
    var e = Entry(
      date: date, kind: standard, wallet: id, value: a.amount,
      title: title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? a.party : title,
      category: category, notes: notes, fee: a.fee ?? 0, alert: a.id)
    e.remember = remember
    return e
  }
  @State private var separate = false
  var standard: Kind { a.out ? .expense : .income }
  var candidates: [Entry] {
    s.book.active.filter {
      $0.alert == nil && $0.kind != .waive && $0.kind != .otherPaid && $0.outgoing == a.out
        && $0.value == a.amount && $0.fee == (a.fee ?? 0)
        && abs($0.date.timeIntervalSince(a.date)) < 3 * 86400
    }
  }
  var body: some View {
    List {
      VStack(spacing: 5) {
        Mark(name: s.book.wallets.first { $0.id == wallet }?.name ?? "", size: 55)
        TextField("Description", text: $title).multilineTextAlignment(.center).font(
          .anek(22, "SemiBold"))
        Text((s.hide ? "" : a.out ? "−" : "+") + s.money(a.amount)).font(.anek(34, "Bold"))
          .foregroundStyle(a.out ? Color.berry : .jade)
        Text((a.out ? "Paid" : "Received") + " · " + shortDay(a.date)).foregroundStyle(Color.soft)
        if let f = a.fee { LabeledContent("Fee", value: s.money(f)) }
        if let b = a.balance { LabeledContent("Balance in alert", value: s.money(b)) }
      }.frame(maxWidth: .infinity).listRowBackground(Color.clear)
      if !candidates.isEmpty {
        Section("Already recorded?") {
          ForEach(candidates) { e in
            Button {
              confirm = e
            } label: {
              Label("Link " + e.title + " · " + shortDay(e.date), systemImage: "link")
            }
          }
          Toggle("Record a separate payment", isOn: $separate)
        }
      }
      if candidates.isEmpty || separate {
        Section {
          Picker(a.out ? "Paid from" : "Received into", selection: $wallet) {
            Text("Choose account").tag(nil as UUID?)
            ForEach(s.book.availableAccounts) { w in Text(w.name).tag(Optional(w.id)) }
          }
          Picker("Category", selection: $category) {
            ForEach(
              s.book.categoryList(income: !a.out),
              id: \.self
            ) { Text($0) }
          }
          ScrollView(.horizontal, showsIndicators: false) {
            HStack {
              ForEach(Array(s.book.categoryList(income: !a.out).prefix(7)), id: \.self) {
                cat in
                Button {
                  category = cat
                } label: {
                  Label(cat, systemImage: iconFor(cat)).font(.anek(14, "Medium")).padding(10)
                    .foregroundStyle(cat == category ? Color.card : Color.ink).background(
                      cat == category ? Color.ink : Color.tile, in: Capsule())
                }.buttonStyle(.plain)
              }
            }
          }
          DatePicker("Date", selection: $date, displayedComponents: .date)
          TextField("Notes", text: $notes, axis: .vertical)
          if conflict {
            Text("Rules disagree. Check the account and category.").foregroundStyle(Color.berry)
          }
          if matched {
            Label("Suggested by your payment rules", systemImage: "checklist").font(.footnote)
          }
          Toggle("Remember for " + a.party, isOn: $remember).disabled(a.party == "Bank alert")
          if applied { Text("Suggested from a previous payment with this name.").font(.footnote) }
        }
        Section {
          NavigationLink("More details") {
            Editor(
              kind: standard, preset: wallet.map { draft($0) }, alert: a, done: { finish(false) })
          }
          DisclosureGroup("Not a normal payment?") {
            ForEach(a.out ? [Kind.lend, .split, .transfer] : [Kind.borrow]) { k in
              NavigationLink(k.rawValue) { Editor(kind: k, alert: a, done: { finish(false) }) }
            }
            if !a.out {
              ForEach(
                s.book.active.filter { $0.kind == .expense && s.book.refundable($0) >= a.amount }
              ) { e in
                NavigationLink("Refund · " + e.title) {
                  Editor(kind: .refund, origin: e, alert: a, done: { finish(false) })
                }
              }
            }
          }
        }
        if !a.out {
          ForEach(
            s.book.plans.filter {
              $0.type == "Regular income" && $0.paused != true && $0.amount == a.amount
            }
          ) { plan in
            NavigationLink("Regular income · " + plan.name) {
              Editor(kind: .income, alert: a, plan: plan, done: { finish(false) })
            }
          }
        }
        if a.out {
          ForEach(
            s.book.plans.filter { $0.type == "Bill" && $0.paused != true && $0.amount == a.amount }
          ) { p in
            NavigationLink("Pay bill · " + p.name) {
              Editor(kind: .expense, alert: a, plan: p, done: { finish(false) })
            }
            NavigationLink("Split bill · " + p.name) {
              Editor(kind: .split, alert: a, plan: p, done: { finish(false) })
            }
          }
        }
        ForEach(
          s.book.active.filter {
            !$0.debts.isEmpty && [.borrow, .otherPaid].contains($0.kind) == a.out
          }
        ) { e in
          ForEach(e.debts.keys.sorted(), id: \.self) { person in
            if s.book.left(e, person) >= a.amount {
              NavigationLink("Repayment · " + person + " · " + e.title) {
                Editor(kind: .repay, origin: e, borrower: person, alert: a, done: { finish(false) })
              }
            }
          }
        }
      }
      Button("Dismiss alert", role: .destructive) {
        if s.save({ $0.alerts.removeAll { $0.id == a.id } }) { finish(true) }
      }
    }.safeAreaInset(edge: .bottom, spacing: 0) {
      if candidates.isEmpty || separate {
        Button {
          if let w = wallet {
            let entry = draft(w)
            if s.save({ try $0.post(entry) }) { finish(false) }
          }
        } label: {
          Text("Save").font(.anek(17, "SemiBold")).frame(maxWidth: .infinity, minHeight: 46)
            .background(Color.sign, in: RoundedRectangle(cornerRadius: 14)).foregroundStyle(
              .white)
        }.buttonStyle(.plain).disabled(wallet == nil)
          .padding(.horizontal, 20).padding(.vertical, 9).background(Color.paper)
      }
    }.rosePage("Review payment").toolbar { Button("Close") { finish(false) } }
      .onAppear {
        guard !initialized else { return }
        initialized = true
        title = a.party
        date = a.date
        let match = s.book.availableAccounts.filter { a.hint != nil && $0.suffix == a.hint }
        if match.count == 1 { wallet = match[0].id }
        if let last = s.book.active.first(where: {
          $0.remember == true && ($0.source?.party ?? $0.title).lowercased() == a.party.lowercased()
            && $0.kind == standard
        }) {
          if wallet == nil, s.book.availableAccounts.contains(where: { $0.id == last.wallet }) {
            wallet = last.wallet
          }
          category = last.category
          remember = true
          applied = true
        }
        let rule = s.book.suggestion(a)
        matched = rule.matched
        conflict = rule.conflict
        if let cat = rule.category { category = cat }
        if let id = rule.account { wallet = id }
        if let label = rule.title { title = label }
        if conflict {
          wallet = nil
          return
        }
        if wallet == nil && s.book.availableAccounts.count == 1 {
          wallet = s.book.availableAccounts.first?.id
        }
      }
      .confirmationDialog(
        "Link this alert without recording another payment?",
        isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }),
        titleVisibility: .visible, presenting: confirm
      ) { entry in
        Button("Link payment") { if s.save({ try $0.link(a, to: entry) }) { finish(false) } }
      }
  }
}
