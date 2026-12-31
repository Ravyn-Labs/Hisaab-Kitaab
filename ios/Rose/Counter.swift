import SwiftUI

struct Home: View {
  @EnvironmentObject var s: Store
  @EnvironmentObject private var updates: PhoneUpdates
  var draft: Entry?
  var padTop: CGFloat = 0
  @State private var scaleArea = CGRect.zero
  private var scaleFactor: CGFloat {
    guard draft != nil, padTop > 0, scaleArea.height > 0 else { return 1 }
    return max(0.25, min(1, (padTop - scaleArea.minY - 4) / scaleArea.height))
  }
  @State private var side: Int?
  @State private var breakdown = false
  @State private var grouping = 0
  @State private var expanded: String?
  @State private var all = false
  @AppStorage("backupDays") private var backupDays = 14
  @AppStorage("lastBackup") private var lastBackup = 0.0
  @AppStorage("firstOpened") private var firstOpened = 0.0
  var change: Money {
    guard let draft, let w = s.book.wallets.first(where: { $0.id == draft.wallet }),
      !["Broker", "Credit card"].contains(w.kind),
      Calendar.current.startOfDay(for: draft.date) <= Date()
    else { return 0 }
    return draft.delta(w.id)
  }
  var current: Bool {
    Calendar.current.isDate(s.month, equalTo: s.periodMonth(Date()), toGranularity: .month)
  }
  var body: some View {
    ScrollViewReader { scroll in
      ScrollView {
        VStack(spacing: 0) {
          VStack(spacing: 0) {
            header.id("balance")
            Scale(input: s.scaleInput(kind: draft?.kind, amount: draft?.value ?? 0), selected: side)
            { i in
              guard draft == nil else { return }
              withAnimation(.snappy) {
                side = side == i ? nil : i
                expanded = nil
              }
            }.frame(maxWidth: draft == nil ? 440 : 315)
              .scaleEffect(scaleFactor, anchor: .top)
              .onGeometryChange(for: CGRect.self) {
                CGRect(x: 0, y: $0.frame(in: .global).minY, width: 0, height: $0.size.height)
              } action: {
                scaleArea = $0
              }
              .animation(
                .easeOut(duration: 0.22), value: draft != nil)
          }.frame(maxWidth: .infinity).background(Color.air)
          UnevenRoundedRectangle(topLeadingRadius: 24, topTrailingRadius: 24).fill(Color.paper)
            .frame(height: 24).padding(.top, 14).background(Color.wine)
          VStack(alignment: .leading, spacing: 10) {
            if let side {
              groups(side)
            } else {
              if !s.book.alerts.isEmpty {
                let count = s.book.alerts.count
                NavigationLink {
                  Review()
                } label: {
                  notice(
                    "tray",
                    count == 1 ? "1 transaction to review" : "\(count) transactions to review",
                    "Review")
                }.buttonStyle(.plain)
              }
              if current && backupDays > 0 && s.book.active.count >= 5
                && max(firstOpened, lastBackup) > 0
                && Date().timeIntervalSince1970 - max(firstOpened, lastBackup) > Double(backupDays)
                  * 86400
              {
                NavigationLink {
                  DataTools()
                } label: {
                  notice("externaldrive", "Time for a backup", "Back up")
                }.buttonStyle(.plain)
              }
              recent
              comingUp
            }
          }.padding(.horizontal, 16).padding(.bottom, 102)
        }
      }.scrollIndicators(.hidden).scrollDisabled(draft != nil).onAppear {
        if firstOpened == 0 { firstOpened = Date().timeIntervalSince1970 }
      }
      .onChange(of: draft != nil) { _, typing in
        if typing {
          side = nil
          scroll.scrollTo("balance", anchor: .top)
        }
      }
    }.safeAreaInset(edge: .top, spacing: 0) {
      Awning().background(Color.air, ignoresSafeAreaEdges: []).background(alignment: .top) {
        Color.sign.frame(height: 120).offset(y: -120)
      }
    }
    .background(Color.paper).toolbar(.hidden, for: .navigationBar)
    .sheet(isPresented: $breakdown) {
      NavigationStack { Wallets().toolbar { Button("Done") { breakdown = false } } }
        .presentationDetents([.medium, .large])
    }
    .sensoryFeedback(.selection, trigger: side)
  }
  var header: some View {
    VStack(alignment: .leading, spacing: 0) {
      HStack(spacing: 0) {
        Button {
          breakdown = true
        } label: {
          HStack(spacing: 5) {
            Text(
              change != 0 ? "Balance after saving" : current ? "Combined balance" : "Combined today"
            ).lineLimit(1).minimumScaleFactor(0.7)
            Image(systemName: "chevron.right").font(.system(size: 12, weight: .medium))
          }
          .font(.anek(15, "SemiBold")).frame(minHeight: 46)
        }
        Spacer()
        Button {
          s.hide.toggle()
        } label: {
          Image(systemName: s.hide ? "eye.slash" : "eye").frame(width: 45, height: 46)
        }.accessibilityLabel("Hide amounts")
        NavigationLink {
          Review()
        } label: {
          Image(systemName: "tray").frame(width: 45, height: 46).overlay(alignment: .topTrailing) {
            if !s.book.alerts.isEmpty {
              Text("\(s.book.alerts.count)").font(.anek(11, "Bold")).foregroundStyle(.white).frame(
                minWidth: 16, minHeight: 16
              ).background(Color.sign, in: Capsule()).offset(x: -2, y: 5)
            }
          }
        }.accessibilityLabel("Review inbox")
        NavigationLink {
          Settings()
        } label: {
          Image(systemName: "gearshape").frame(width: 45, height: 46).overlay(
            alignment: .topTrailing
          ) {
            if updates.pending != nil {
              Circle().fill(.red).frame(width: 11, height: 11).offset(x: -4, y: 4)
                .accessibilityLabel("Update available")
            }
          }
        }.accessibilityLabel("Settings")
      }.font(.system(size: 21, weight: .medium)).buttonStyle(.plain).padding(.trailing, 7)
      let total = s.book.combined + change
      Group {
        if s.hide {
          Text("••••")
        } else {
          Text("Rs. ").font(.anek(22, "SemiBold"))
            + Text(digits(total)).font(.anek(44, "Bold")).tracking(-0.8)
        }
      }.font(.anek(44, "Bold")).lineLimit(1).minimumScaleFactor(0.42).padding(.trailing, 18)
        .accessibilityLabel(s.money(total)).copyFigure(total, hidden: s.hide)
    }.padding(.leading, 20).foregroundStyle(Color.ink)
  }
  func notice(_ icon: String, _ text: String, _ action: String) -> some View {
    HStack(spacing: 12) {
      Image(systemName: icon).foregroundStyle(Color.soft)
      Text(text).font(.anek(16, "Medium"))
      Spacer()
      Text(action).font(.anek(15, "SemiBold")).foregroundStyle(.white).padding(.horizontal, 16)
        .frame(minHeight: 42).background(Color.wine, in: RoundedRectangle(cornerRadius: 13))
    }.padding(.leading, 14).padding(.trailing, 6).padding(.vertical, 6).shopCard()
  }
  var recent: some View {
    let rows = Array(s.current.prefix(all ? s.current.count : 10))
    let groups = Dictionary(grouping: rows, by: { Calendar.current.startOfDay(for: $0.date) })
    return VStack(alignment: .leading, spacing: 5) {
      HStack {
        Text("Recent activity").font(.anek(21, "SemiBold"))
        Spacer()
        MonthBar()
      }.frame(minHeight: 46)
      if rows.isEmpty {
        Label("No activity this month", systemImage: "calendar").foregroundStyle(Color.soft)
          .padding().frame(maxWidth: .infinity, alignment: .leading).shopCard()
      }
      ForEach(groups.keys.sorted(by: >), id: \.self) { day in
        VStack(alignment: .leading, spacing: 2) {
          Text(shortDay(day)).font(.anek(15, "SemiBold")).foregroundStyle(Color.soft).padding(
            .leading, 4
          ).offset(y: -3)
          VStack(spacing: 0) {
            ForEach(groups[day] ?? []) { e in
              if groups[day]?.first?.id != e.id { Divider().padding(.leading, 66) }
              Row(e: e).buttonStyle(.plain).padding(.horizontal, 14)
            }
          }.shopCard()
        }.padding(.bottom, 4)
      }
      if s.current.count > 10 { Button(all ? "Show less" : "View all activity") { all.toggle() } }
    }
  }
  var comingUp: some View {
    let bills = s.book.plans.filter { $0.repeating && $0.paused != true }.sorted {
      $0.date < $1.date
    }
    return VStack(alignment: .leading, spacing: 12) {
      Text("Coming up").font(.anek(21, "SemiBold"))
      NavigationLink {
        Planning()
      } label: {
        VStack(spacing: 10) {
          if bills.isEmpty {
            Label("Set up subscriptions and bills", systemImage: "calendar.badge.plus")
          }
          ForEach(bills.prefix(4)) { p in
            HStack {
              VStack(alignment: .leading) {
                Text(p.name)
                Text(shortDay(p.date)).font(.anek(14)).foregroundStyle(Color.soft)
              }
              Spacer()
              Text(s.money(p.amount))
            }
          }
        }.padding().frame(maxWidth: .infinity).shopCard()
      }
      NavigationLink {
        Wallets()
      } label: {
        HStack {
          ForEach(0..<2, id: \.self) { i in
            let amount = s.book.outstanding(mine: i == 0)
            if i == 1 { Divider().frame(height: 42) }
            VStack(alignment: .leading) {
              Text(i == 0 ? "Owed to me" : "I owe").font(.anek(14))
              Text(s.money(amount)).font(.anek(19, "SemiBold")).foregroundStyle(
                i == 0 ? Color.jade : .berry)
            }.frame(maxWidth: .infinity, alignment: .leading)
          }
        }.padding().shopCard()
      }
    }
  }
  func groups(_ i: Int) -> some View {
    let rows = s.current.filter { (i == 0 ? $0.received : $0.spent) != 0 }
    let grouped = Dictionary(grouping: rows) { e in
      grouping == 0
        ? e.category
        : grouping == 1 ? s.book.wallets.first { $0.id == e.wallet }?.name ?? "Other" : e.title
    }
    let totals = grouped.mapValues { $0.map { i == 0 ? $0.received : $0.spent }.reduce(0, +) }
    return VStack(alignment: .leading, spacing: 12) {
      HStack {
        Text(i == 0 ? "Received" : "Spent").font(.anek(22, "SemiBold"))
        Spacer()
        MonthBar()
      }
      Picker("Group by", selection: $grouping) {
        Text("Category").tag(0)
        Text("Account").tag(1)
        Text("Place").tag(2)
      }.pickerStyle(.segmented)
      if grouped.isEmpty { Text("No payments this month").padding() }
      ForEach(grouped.keys.sorted { totals[$0]! > totals[$1]! }, id: \.self) { key in
        DisclosureGroup(
          isExpanded: Binding(get: { expanded == key }, set: { expanded = $0 ? key : nil })
        ) {
          ForEach(grouped[key] ?? []) { e in
            Row(e: e, contribution: i == 0 ? e.received : e.spent).buttonStyle(.plain)
          }
        } label: {
          HStack {
            Image(systemName: iconFor(key))
            Text(key)
            Spacer()
            Text(s.money(totals[key] ?? 0))
          }.font(.anek(16, "SemiBold"))
        }.padding().shopCard()
      }
    }
  }
}
func shortDay(_ date: Date) -> String {
  let c = Calendar.current
  if c.isDateInToday(date) { return "Today" }
  if c.isDateInYesterday(date) { return "Yesterday" }
  let f = DateFormatter()
  f.locale = Locale(identifier: "en_GB")
  f.dateFormat = c.isDate(date, equalTo: Date(), toGranularity: .year) ? "d MMM" : "d MMM yyyy"
  return f.string(from: date)
}
struct Row: View {
  @EnvironmentObject var s: Store
  let e: Entry
  var contribution: Money?
  var body: some View {
    let name = s.book.wallets.first { $0.id == e.wallet }?.name ?? ""
    let detail =
      (!e.person.isEmpty && e.person != e.title)
      ? e.person : e.notes.isEmpty ? (e.category == "Other" ? name : e.category) : e.notes
    let cash = e.kind != .transfer && e.kind != .waive && e.kind != .otherPaid
    let value = contribution ?? e.value
    return NavigationLink {
      Detail(id: e.id)
    } label: {
      HStack(spacing: 12) {
        if contribution == nil {
          if e.kind == .lend || e.kind == .borrow || e.kind == .repay || e.kind == .split {
            Image(systemName: e.kind == .split ? "person.2" : "person.2.circle").font(
              .system(size: 23)
            ).frame(width: 42, height: 42).background(
              Color.tile, in: RoundedRectangle(cornerRadius: 12))
          } else {
            Mark(name: name)
          }
        }
        VStack(alignment: .leading, spacing: 1) {
          Text(e.title).font(.anek(16, "Medium")).lineLimit(2)
          Text(contribution == nil ? detail : shortDay(e.date)).font(.anek(14)).foregroundStyle(
            Color.soft
          ).lineLimit(1)
        }
        Spacer(minLength: 2)
        Text((cash && !s.hide ? (e.outgoing ? "−" : "+") : "") + s.money(abs(value))).font(
          .anek(16, "SemiBold")
        ).lineLimit(1).minimumScaleFactor(0.58).foregroundStyle(
          e.kind == .income || e.kind == .refund ? Color.jade : Color.ink
        ).copyFigure(value, hidden: s.hide)
      }.foregroundStyle(Color.ink).frame(minHeight: 62).contentShape(Rectangle())
    }
  }
}
