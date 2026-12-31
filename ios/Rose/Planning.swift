import Charts
import LocalAuthentication
import SwiftUI
import UserNotifications

struct Planning: View {
  @EnvironmentObject var s: Store
  @State var name = ""
  @State var value = ""
  @State var type = "Bill"
  @State var category = "Other"
  @State var date = Date()
  @State var remind = false
  @State var cadence = Cadence.monthly
  @State var every = 1
  @State var removing: Plan?
  var body: some View {
    List {
      NavigationLink("Available to spend") { SpendingPlan() }
      DisclosureGroup("Add a plan") {
        Picker("Type", selection: $type) {
          ForEach(
            ["Bill", "Regular income", "Budget", "Event", "Fund", "Held for someone"], id: \.self
          ) { Text($0) }
        }
        TextField("Name", text: $name)
        Amount(label: "Amount", text: $value)
        Picker("Category", selection: $category) {
          if type == "Budget" { Text("All categories").tag("All categories") }
          ForEach(
            s.book.categoryList(income: type == "Regular income"),
            id: \.self
          ) { Text($0) }
        }.onChange(of: type) { category = "Other" }
        if type == "Bill" || type == "Regular income" {
          Picker("Repeat", selection: $cadence) {
            ForEach(Cadence.allCases, id: \.self) { Text($0.rawValue) }
          }
          Stepper("Interval · \(every)", value: $every, in: 1...99)
          DatePicker("Due", selection: $date)
          Toggle("Remind me", isOn: $remind)
        }
        Button("Save", action: add).disabled(name.isEmpty || (parse(value) ?? 0) <= 0)
      }
      ForEach(s.book.plans) { plan in
        Section(plan.type) {
          LabeledContent(plan.name, value: s.money(plan.amount))
          if plan.repeating {
            Text((plan.cadence ?? .monthly).rawValue + " · " + shortDay(plan.date))
            Button(plan.paused == true ? "Resume" : "Pause") {
              s.save { b in
                if let i = b.plans.firstIndex(where: { $0.id == plan.id }) {
                  b.plans[i].paused = plan.paused != true
                }
              }
            }
            Toggle(
              "Remind me",
              isOn: Binding(
                get: { plan.reminder == true },
                set: { enabled in
                  s.save { book in
                    if let i = book.plans.firstIndex(where: { $0.id == plan.id }) {
                      book.plans[i].reminder = enabled
                    }
                  }
                  if enabled { Task { await s.requestReminders() } }
                }))
            if plan.paused != true {
              Button("Skip this payment") { s.save { try $0.advanceBill(plan) } }
              if plan.type == "Regular income" {
                NavigationLink("Record income") { Editor(kind: .income, plan: plan) }
              } else {
                NavigationLink("Record payment") { Editor(kind: .expense, plan: plan) }
                NavigationLink("Split bill") { Editor(kind: .split, plan: plan) }
              }
            }
            ForEach(s.book.active.filter { $0.bill == plan.id }) { e in Row(e: e) }
          } else if plan.type == "Fund" || plan.type == "Held for someone" {
            FundActions(plan: plan)
          } else {
            let used = progress(plan)
            LabeledContent(plan.type == "Fund" ? "Set aside" : "Spent", value: s.money(used))
            if !s.hide {
              ProgressView(
                value: Double(min(max(used, 0), plan.amount)), total: Double(plan.amount)
              ).tint(used > plan.amount ? .red : .jade)
            }

          }
          Button("Remove plan", role: .destructive) { removing = plan }.disabled(
            (plan.saved ?? 0) > 0)
        }
      }
    }.rosePage("Planning").confirmationDialog(
      "Remove this plan?",
      isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
      titleVisibility: .visible, presenting: removing
    ) { plan in
      Button("Remove plan", role: .destructive) {
        if s.save({ $0.plans.removeAll { $0.id == plan.id } }) {
          UNUserNotificationCenter.current().removePendingNotificationRequests(
            withIdentifiers: [plan.id.uuidString])
        }
      }
    }
  }
  func progress(_ p: Plan) -> Money {
    if p.type == "Budget" {
      return s.current.filter { p.category == "All categories" || $0.category == p.category }.map(
        \.spent
      ).reduce(0, +)
    }
    let all = s.book.active.filter { $0.event == p.name }
    return all.map(\.spent).reduce(0, +)
  }
  func add() {
    guard let n = parse(value), n > 0 else { return }
    let plan = Plan(
      type: type, name: name, amount: n, date: date, category: category, cadence: cadence,
      every: every, anchor: date, index: 0, reminder: remind)
    if type == "Budget"
      && s.book.plans.contains(where: { $0.type == "Budget" && $0.category == category })
    {
      s.error = "A budget already exists for this category."
      return
    }
    guard s.save({ $0.plans.append(plan) }) else { return }
    name = ""
    value = ""
    if remind && plan.repeating {
      Task {
        do {
          guard
            try await UNUserNotificationCenter.current().requestAuthorization(options: [
              .alert, .sound,
            ])
          else {
            s.error = "Enable notifications in Settings to receive bill reminders."
            return
          }
          s.schedule()
        } catch { s.error = error.localizedDescription }
      }
    }
  }
}
extension Store {
  func schedule(previous: Book? = nil) {
    guard !isolated else { return }
    let now = Date()
    let center = UNUserNotificationCenter.current()
    let debts = UserDefaults.standard.bool(forKey: "debtReminders")
    let pending = book.reminders(after: now, loans: debts)
    let prior = previous?.reminders(after: now, loans: debts)
    guard prior != pending else { return }
    if let prior {
      center.removePendingNotificationRequests(
        withIdentifiers: prior.keys.filter { pending[$0] == nil })
    } else {
      // This application only schedules local bill and repayment reminders.
      center.removeAllPendingNotificationRequests()
    }
    for (id, item) in pending where prior?[id] != item {
      let message = UNMutableNotificationContent()
      message.title = "Hisaab Kitaab"
      message.body = item.bill ? "A regular payment is due today." : "A repayment is due today."
      message.sound = .default
      let trigger = UNCalendarNotificationTrigger(
        dateMatching: Calendar.current.dateComponents(
          [.year, .month, .day, .hour, .minute, .second], from: item.date), repeats: false)
      center.add(
        UNNotificationRequest(identifier: id, content: message, trigger: trigger),
        withCompletionHandler: nil)
    }
  }
  func requestReminders() async {
    let center = UNUserNotificationCenter.current()
    if await center.notificationSettings().authorizationStatus == .denied {
      if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
        await UIApplication.shared.open(url)
      }
      return
    }
    do {
      if try await center.requestAuthorization(options: [.alert, .sound]) {
        UserDefaults.standard.set(false, forKey: "skipReminderPrompt")
        schedule()
      }
    } catch { self.error = error.localizedDescription }
  }
}

struct PermissionPrompt: ViewModifier {
  @EnvironmentObject var s: Store
  @AppStorage("skipReminderPrompt") var off = false
  @Environment(\.scenePhase) private var phase
  @State private var show = false
  @State private var asked = false
  func body(content: Content) -> some View {
    content.task(id: phase) {
      if phase == .background {
        asked = false
        return
      }
      guard phase == .active, !asked, !s.isolated, !off else { return }
      let status = await UNUserNotificationCenter.current().notificationSettings()
        .authorizationStatus
      guard status == .denied || status == .notDetermined else { return }
      guard !Task.isCancelled else { return }
      asked = true
      show = true
    }.alert("Turn on reminders?", isPresented: $show) {
      Button("Turn on") { Task { await s.requestReminders() } }
      Button("Remind me later", role: .cancel) {}
      Button("Keep off") { off = true }
    } message: {
      Text(
        "Get a reminder when a bill or repayment is due. Notifications never include names or amounts. You can change this in Settings."
      )
    }
  }
}
private struct ReminderSettings: View {
  @EnvironmentObject var s: Store
  @Environment(\.scenePhase) var phase
  @AppStorage("debtReminders") var debts = false
  @AppStorage("skipReminderPrompt") var off = false
  @State var status = UNAuthorizationStatus.notDetermined
  var body: some View {
    Section("Notifications") {
      if status == .denied || status == .notDetermined {
        Button(
          status == .denied ? "Allow notifications in iPhone Settings" : "Turn on notifications"
        ) {
          Task {
            await s.requestReminders()
            status = await UNUserNotificationCenter.current().notificationSettings()
              .authorizationStatus
          }
        }
        Toggle("Remind me next time", isOn: Binding(get: { !off }, set: { off = !$0 }))
      } else {
        Link(
          "Notification settings",
          destination: URL(string: UIApplication.openNotificationSettingsURLString)!)
      }
      Toggle("Loan and split due dates", isOn: $debts).onChange(of: debts) { s.schedule() }
      Text(
        "Set bill reminders separately in Planning. Loan and split reminders arrive at 9 AM on the due date."
      ).font(.footnote)
    }.task(id: phase) {
      status = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }
  }
}
struct Breakdown: View {
  let label: String
  let amounts: [String: Money]
  @EnvironmentObject var s: Store
  var body: some View {
    VStack(alignment: .leading, spacing: 10) {
      Text(label).font(.headline)
      let keys = amounts.keys.sorted { amounts[$0]! > amounts[$1]! }
      if keys.isEmpty {
        Text("No payments this month").foregroundStyle(.secondary)
      } else {
        if !s.hide {
          Chart(keys, id: \.self) { key in
            SectorMark(
              angle: .value("Amount", amounts[key]!), innerRadius: .ratio(0.55), angularInset: 1
            ).foregroundStyle(by: .value("Category", key))
          }.frame(height: 190)
        }
        ForEach(keys, id: \.self) { k in LabeledContent(k, value: s.money(amounts[k]!)) }
      }
    }
  }
}
struct Insights: View {
  @EnvironmentObject var s: Store
  @State var pdf: URL?
  var body: some View {
    AnalyticsPage(pdf: pdf, report: report).onChange(of: s.month) { pdf = nil }.onChange(
      of: s.book.rows.count
    ) { pdf = nil }
  }
  func breakdown(_ income: Bool) -> some View {
    let totals = Dictionary(grouping: s.current, by: \.category).mapValues { rows in
      rows.map { income ? $0.received : $0.spent }.reduce(0, +)
    }.filter { $0.value > 0 }
    return Breakdown(label: income ? "Received by category" : "Spent by category", amounts: totals)
      .environmentObject(s)
  }
  @MainActor func report() {
    let url = URL.temporaryDirectory.appending(path: "Hisaab-Kitaab-\(UUID()).pdf")
    let bounds = CGRect(x: 0, y: 0, width: 595, height: 842)
    do {
      try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { ctx in
        for income in [false, true] {
          ctx.beginPage()
          let view = VStack(alignment: .leading, spacing: 16) {
            Text("Hisaab Kitaab").font(.title.bold()).foregroundStyle(Color.rose)
            Text(s.month, format: .dateTime.month(.wide).year()).font(.headline)
            LabeledContent("Received", value: s.money(s.received))
            LabeledContent("Spent", value: s.money(s.spent))
            breakdown(income)
            if income {
              let bills = s.current.filter { $0.bill != nil && $0.kind != .income }
              LabeledContent("Bills paid", value: s.money(bills.map(\.spent).reduce(0, +)))
              ForEach(bills.prefix(6)) { e in LabeledContent(e.title, value: s.money(e.spent)) }
              LabeledContent(
                "Other spending",
                value: s.money(
                  s.current.filter { $0.category == "Other" }.map(\.spent).reduce(0, +)))
              LabeledContent("Remaining after expenses", value: s.money(s.received - s.spent))
            }
          }.padding(36).frame(width: 595, alignment: .leading).environment(\.colorScheme, .light)
          let renderer = ImageRenderer(content: view)
          renderer.render { size, draw in
            let c = ctx.cgContext
            c.saveGState()
            c.translateBy(x: 0, y: 842)
            let f = min(1, 842 / size.height)
            c.scaleBy(x: f, y: -f)
            c.translateBy(x: 0, y: 842 / f - size.height)
            draw(c)
            c.restoreGState()
          }
        }
      }
      pdf = url
    } catch { s.error = error.localizedDescription }
  }
}
struct Settings: View {
  @EnvironmentObject var s: Store
  @AppStorage("theme") var theme = 0
  @AppStorage("widget") var widget = false
  @AppStorage("lock") var lock = false
  @State var csv: URL?
  var body: some View {
    Form {
      Section("Appearance") {
        Picker("Theme", selection: $theme) {
          Text("System").tag(0)
          Text("Light").tag(1)
          Text("Dark").tag(2)
        }
        Toggle("Hide amounts", isOn: $s.hide)
        Picker("Month starts on", selection: $s.start) {
          ForEach(1...28, id: \.self) { Text(String($0)) }
        }
      }
      Section("Accounts and categories") {
        NavigationLink("Categories") { CategorySettings() }
        NavigationLink("Regular payments") { Planning() }
      }
      Section("Privacy") {
        Toggle("Show balance on widget", isOn: $widget).disabled(lock || s.hide).onChange(
          of: widget
        ) { s.refreshWidget() }

        Button(lock ? "Disable app lock" : "Enable app lock") {
          Task {
            if (try? await LAContext().evaluatePolicy(
              .deviceOwnerAuthentication, localizedReason: "Change app lock")) == true
            {
              lock.toggle()
              s.refreshWidget()
            }
          }
        }

      }
      ReminderSettings()
      Section("Bank messages") {
        NavigationLink("Payment rules") { Rules() }
        NavigationLink("Review inbox") { Review() }
        Text(
          "In Shortcuts, create a Message automation for your bank. Pass the message text to Send bank message to Review. Check every payment before saving."
        ).font(.footnote)
      }
      Section("Your data") {
        NavigationLink("Backups and import") { DataTools() }
        Button("Create CSV") { export() }
        if let csv { ShareLink(item: csv) }
      }
      UpdateSettings()
      LabeledContent("Hisaab Kitaab", value: "Rose 0.7.7")
    }.rosePage("Settings")
  }
  func export() {
    let url = URL.temporaryDirectory.appending(path: "Ledger-\(UUID()).csv")
    var data = "Date,Type,Title,Amount,Category,Account,Notes\n"
    for e in s.book.active {
      let fields = [
        e.date.ISO8601Format(), e.kind.rawValue, e.title, digits(e.value), e.category,
        s.book.wallets.first { $0.id == e.wallet }?.name ?? "", e.notes,
      ]
      data +=
        fields.map { field in
          let prefix = "=+-@\t\r".contains(field.first ?? " ") ? "'" : ""
          return "\"" + prefix + field.replacingOccurrences(of: "\"", with: "\"\"") + "\""
        }.joined(separator: ",") + "\n"
    }
    do {
      try Data(data.utf8).write(to: url, options: .completeFileProtection)
      csv = url
    } catch { s.error = error.localizedDescription }
  }
}
