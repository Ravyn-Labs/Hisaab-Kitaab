import Charts
import SwiftUI

struct MonthlyCheck: View {
  @EnvironmentObject var s: Store
  var body: some View {
    List {
      MonthBar()
      Section("Where things stand") {
        LabeledContent("Received", value: s.money(s.received))
        LabeledContent("Spent", value: s.money(s.spent))
        LabeledContent("Difference", value: s.money(s.received - s.spent))
        NavigationLink("Review \(s.book.alerts.count) pending alerts") { Review() }
        NavigationLink("Check regular payments") { Planning() }
      }
      MonthHistory()
      Section("Check your balances") {
        ForEach(s.book.availableAccounts) { w in
          NavigationLink {
            AccountPage(id: w.id)
          } label: {
            LabeledContent(w.name, value: w.checked.map { shortDay($0) } ?? "Check balance")
          }
        }
      }
      Section("Other payments") {
        ForEach(s.current.filter { $0.category == "Other" && ($0.spent != 0 || $0.received != 0) })
        { e in Row(e: e) }
      }
      Section("Largest payments") {
        ForEach(s.current.filter { $0.spent > 0 }.sorted { $0.spent > $1.spent }.prefix(5)) { e in
          Row(e: e, contribution: e.spent)
        }
      }
    }.rosePage("Monthly review")
  }
}
struct Replay: View {
  @EnvironmentObject var s: Store
  @State private var count = 0
  @State private var running = false
  var body: some View {
    let weights = Array(
      s.scaleInput().weights.filter { $0.spent != 0 || $0.received != 0 }.reversed())
    VStack {
      Scale(
        input: ScaleInput(month: s.month, weights: Array(weights.prefix(count)), hidden: s.hide)
      ).background(Color.air)
      if count > 0 && count <= weights.count,
        let e = s.current.first(where: { $0.id.uuidString == weights[count - 1].id })
      {
        Row(e: e).padding()
      }
      Slider(
        value: Binding(
          get: { Double(min(count, weights.count)) },
          set: {
            running = false
            count = Int($0)
          }), in: 0...Double(max(1, weights.count)), step: 1
      ).padding(.horizontal)
      Button(running ? "Pause" : "Play", systemImage: running ? "pause" : "play") {
        if count >= weights.count { count = 0 }
        running.toggle()
      }.buttonStyle(.borderedProminent).disabled(weights.isEmpty)
      Spacer()
    }.rosePage("Replay").task(id: running) {
      guard running else { return }
      while count < weights.count && !Task.isCancelled {
        count += 1
        do { try await Task.sleep(for: .milliseconds(760)) } catch { return }
      }
      running = false
    }
  }
}
struct AnalyticsPage: View {
  @EnvironmentObject var s: Store
  let pdf: URL?
  let report: () -> Void
  @State private var filter = false
  @State private var account: UUID?
  @State private var custom = false
  @State private var from = Date().addingTimeInterval(-2_592_000)
  @State private var to = Date()
  func applies(_ e: Entry) -> Bool { account == nil || e.wallet == account || e.to == account }
  var rows: [Entry] {
    if !custom { return s.current.filter(applies) }
    return s.book.active.filter {
      applies($0) && $0.date >= Calendar.current.startOfDay(for: from)
        && Calendar.current.startOfDay(for: $0.date) <= to
    }
  }
  var before: [Entry] {
    let c = Calendar.current
    if !custom {
      return s.period(c.date(byAdding: .month, value: -1, to: s.month)!).filter(applies)
    }
    let end = c.startOfDay(for: from)
    let days = c.dateComponents([.day], from: end, to: to).day ?? 0
    let start = c.date(byAdding: .day, value: -(1 + days), to: end)!
    return s.book.active.filter { applies($0) && $0.date >= start && $0.date < end }
  }
  var body: some View {
    VStack(spacing: 0) {
      ShopHeader(title: "Insights") {
        Button {
          filter = true
        } label: {
          Image(systemName: "slider.horizontal.3").frame(width: 44, height: 44)
        }.accessibilityLabel("Filters")
      }
      ScrollView {
        VStack(alignment: .leading, spacing: 14) {
          HStack {
            if custom { Text(shortDay(from) + " – " + shortDay(to)) } else { MonthBar() }
            Spacer()
            if !s.hide {
              Button(action: report) {
                Label("Monthly PDF", systemImage: "arrow.down.to.line").font(.anek(15, "SemiBold"))
                  .padding(.horizontal, 13).frame(height: 40).background(
                    Color.pinkTile, in: Capsule())
              }.accessibilityLabel("Download monthly report")
            }
          }
          if custom || account != nil {
            Button("Clear filters · PDF includes the full month") {
              account = nil
              custom = false
            }.font(.anek(14))
          }
          if let pdf, !s.hide {
            ShareLink(
              item: pdf,
              label: { Label("Save or share report", systemImage: "square.and.arrow.up") })
          }
          stats
          categories
          if !s.hide { trend }
          flow
          links
        }.padding(16)
      }
    }.background(Color.paper).sheet(isPresented: $filter) {
      NavigationStack {
        Form {
          Picker("Account", selection: $account) {
            Text("All accounts").tag(nil as UUID?)
            ForEach(s.book.wallets) { Text($0.name).tag(Optional($0.id)) }
          }
          Toggle("Custom dates", isOn: $custom)
          if custom {
            DatePicker("From", selection: $from, in: ...to, displayedComponents: .date)
            DatePicker("To", selection: $to, in: from..., displayedComponents: .date)
          }
        }.rosePage("Filters").toolbar { Button("Apply") { filter = false } }
      }.presentationDetents([.medium, .large])
    }
  }
  func comparison(_ income: Bool) -> some View {
    let current = rows.map { income ? $0.received : $0.spent }.reduce(0, +)
    let prior = before.map { income ? $0.received : $0.spent }.reduce(0, +)
    return VStack(alignment: .leading, spacing: 5) {
      Text(income ? "Received" : "Spent").font(.anek(15))
      Text(s.money(current)).font(.anek(24, "SemiBold")).foregroundStyle(
        income ? Color.jade : .berry
      ).lineLimit(1).minimumScaleFactor(0.6)
      Text("Previous · " + s.money(prior)).font(.anek(13)).foregroundStyle(Color.soft)
    }.frame(maxWidth: .infinity, alignment: .leading)
  }
  var stats: some View {
    VStack(alignment: .leading, spacing: 12) {
      HStack {
        comparison(true)
        comparison(false)
      }
      Divider()
      LabeledContent("Difference", value: s.money(rows.map { $0.received - $0.spent }.reduce(0, +)))
    }.padding(14).shopCard()
  }
  var categories: some View {
    let grouped = Dictionary(grouping: rows.filter { $0.spent != 0 }, by: \.category)
    let totals = grouped.mapValues { $0.map(\.spent).reduce(0, +) }
    let total = max(1, totals.values.map { max(0, $0) }.reduce(0, +))
    return VStack(alignment: .leading, spacing: 14) {
      Text("Spending by category").font(.anek(21, "SemiBold"))
      if grouped.isEmpty { Text("No spending in this period.").foregroundStyle(Color.soft) }
      ForEach(totals.keys.sorted { totals[$0]! > totals[$1]! }, id: \.self) { k in
        let amount = totals[k] ?? 0
        let share = Double(max(0, amount)) / Double(total)
        NavigationLink {
          ScrollView { DayList(rows: grouped[k] ?? []).padding() }.rosePage(k)
        } label: {
          HStack(spacing: 12) {
            Image(systemName: iconFor(k)).frame(width: 38, height: 38).background(
              Color.tile, in: RoundedRectangle(cornerRadius: 12))
            VStack(spacing: 6) {
              LabeledContent(
                k,
                value: s.money(amount)
                  + (s.hide ? "" : " · " + share.formatted(.percent.precision(.fractionLength(0))))
              ).font(.anek(16, "Medium"))
              if !s.hide { ProgressView(value: share).tint(Color.berry) }
            }
          }
        }.buttonStyle(.plain)
      }
    }.padding(15).frame(maxWidth: .infinity, alignment: .leading).shopCard()
  }
  var trend: some View {
    let months = (0..<6).reversed().map {
      Calendar.current.date(byAdding: .month, value: -$0, to: s.month)!
    }
    return VStack(alignment: .leading) {
      Text("Six-month trend").font(.anek(20, "SemiBold"))
      Chart(months, id: \.self) { m in
        let entries = s.period(m).filter(applies)
        ForEach([true, false], id: \.self) { income in
          BarMark(
            x: .value("Month", m, unit: .month),
            y: .value(
              "Rs.", Double(entries.map { income ? $0.received : $0.spent }.reduce(0, +)) / 100)
          )
          .position(by: .value("Type", income ? "Received" : "Spent")).foregroundStyle(
            income ? Color.jade : .berry)
        }
      }.frame(height: 154)
      HStack {
        Text("● Received").foregroundStyle(Color.jade)
        Text("● Spent").foregroundStyle(Color.berry)
      }.font(.anek(14))
    }.padding().shopCard()
  }
  var flow: some View {
    let ids = s.book.wallets.filter {
      ["Cash", "Bank", "Digital wallet"].contains($0.kind) && (account == nil || account == $0.id)
    }.map(\.id)
    let amounts = rows.map { e in ids.map { e.delta($0) }.reduce(0, +) }
    return VStack(alignment: .leading, spacing: 12) {
      Text("Cash flow").font(.anek(20, "SemiBold"))
      LabeledContent("Cash in", value: s.money(amounts.filter { $0 > 0 }.reduce(0, +)))
      LabeledContent("Cash out", value: s.money(-amounts.filter { $0 < 0 }.reduce(0, +)))
      if !s.hide {
        let points = Dictionary(grouping: rows, by: { Calendar.current.startOfDay(for: $0.date) })
          .mapValues { $0.map(\.spent).reduce(0, +) }
        Text("Daily spending").font(.anek(18, "SemiBold"))
        Chart(points.keys.sorted(), id: \.self) { d in
          BarMark(x: .value("Day", d, unit: .day), y: .value("Rs.", Double(points[d] ?? 0) / 100))
            .foregroundStyle(Color.berry)
        }.frame(height: 105)
      }
    }.padding().shopCard()
  }
  var links: some View {
    VStack(alignment: .leading, spacing: 0) {
      NavigationLink {
        Replay()
      } label: {
        link("Replay the month", "play.circle")
      }
      NavigationLink {
        Planning()
      } label: {
        link("Regular payments", "repeat")
      }
      NavigationLink {
        Planning(type: "Budget")
      } label: {
        link("Budgets", "chart.pie")
      }
      NavigationLink {
        Planning(type: "Event")
      } label: {
        link("Events", "calendar")
      }
      NavigationLink {
        SpendingPlan()
      } label: {
        link("Spending plan", "plus.forwardslash.minus")
      }
      NavigationLink {
        MonthlyCheck()
      } label: {
        link("Monthly review", "calendar.badge.checkmark")
      }
    }.buttonStyle(.plain).shopCard()
  }
  func link(_ title: String, _ icon: String) -> some View {
    HStack {
      Image(systemName: icon).frame(width: 30)
      Text(title)
      Spacer()
      Image(systemName: "chevron.right").font(.caption)
    }.padding(14).contentShape(Rectangle())
  }
}

private struct MonthHistory: View {
  @EnvironmentObject var s: Store
  var body: some View {
    let cal = Calendar.current
    let month = cal.dateInterval(of: .month, for: s.month)!.start
    let from = cal.date(byAdding: .day, value: s.start - 1, to: month)!
    let end = cal.date(byAdding: .month, value: 1, to: from)!
    let now = s.book.review(start: from, end: end)
    let history = (s.book.monthReviews ?? []).filter { $0.start == from && $0.end == end }
    Section("Monthly snapshots") {
      LabeledContent("Closing balance", value: s.money(now.balance))
      if let last = history.last {
        let changed =
          last.spent != now.spent || last.received != now.received || last.balance != now.balance
          || last.count != now.count
        Label(
          changed
            ? "Totals have changed since the last snapshot" : "Totals match the last snapshot",
          systemImage: changed ? "clock.arrow.circlepath" : "checkmark.circle")
      }
      Button(history.isEmpty ? "Save month snapshot" : "Save updated snapshot") {
        s.save { book in
          if book.monthReviews == nil { book.monthReviews = [] }
          book.monthReviews?.append(now)
        }
      }.disabled(from > Date())
      ForEach(history.reversed()) { point in
        DisclosureGroup(point.date.formatted(date: .abbreviated, time: .shortened)) {
          LabeledContent("Received", value: s.money(point.received))
          LabeledContent("Spent", value: s.money(point.spent))
          LabeledContent("Closing balance", value: s.money(point.balance))
          LabeledContent("Payments", value: String(point.count))
        }
      }
    }
  }
}
