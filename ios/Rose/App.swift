import AppIntents
import LocalAuthentication
import SwiftUI
import UserNotifications
import WidgetKit

@MainActor final class Store: ObservableObject {
  static let shared = Store()
  @Published private(set) var book = Book()
  @Published var error: String?
  @Published var hide = UserDefaults.standard.bool(forKey: "hide") {
    didSet {
      UserDefaults.standard.set(hide, forKey: "hide")
      refreshWidget()
    }
  }
  @Published var month = Date()
  func periodMonth(_ date: Date) -> Date {
    let cal = Calendar.current
    let anchor = cal.dateInterval(of: .month, for: date)!.start
    return cal.component(.day, from: date) < start
      ? cal.date(byAdding: .month, value: -1, to: anchor)! : anchor
  }
  @Published var start = max(1, UserDefaults.standard.integer(forKey: "start")) {
    didSet {
      UserDefaults.standard.set(start, forKey: "start")
      month = periodMonth(Date())
      refreshWidget()
    }
  }
  let url: URL = {
    #if targetEnvironment(simulator)
      if let run = ProcessInfo.processInfo.environment["ROSE_UI_TEST"],
        let identifier = UUID(uuidString: run)
      {
        return URL.applicationSupportDirectory.appending(path: identifier.uuidString + ".json")
      }
    #endif
    return URL.applicationSupportDirectory.appending(path: "Rose.json")
  }()
  var isolated: Bool { url.lastPathComponent != "Rose.json" }
  var blocked = false
  init() {
    month = periodMonth(Date())
    do {
      var dir = url.deletingLastPathComponent()
      try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
      var values = URLResourceValues()
      values.isExcludedFromBackup = true
      try dir.setResourceValues(values)
      if FileManager.default.fileExists(atPath: url.path) {
        book = try JSONDecoder().decode(Book.self, from: Data(contentsOf: url))
      }
    } catch {
      blocked = true
      self.error = "Could not read your ledger. No changes will be saved."
    }
  }
  func commit(_ change: (inout Book) throws -> Void) throws {
    guard !blocked else { throw CocoaError(.fileReadUnknown) }
    var draft = book
    try change(&draft)
    try JSONEncoder().encode(draft).write(to: url, options: [.atomic, .completeFileProtection])
    let previous = book
    book = draft
    guard !isolated else { return }
    schedule(previous: previous)
    refreshWidget()
  }
  @discardableResult func save(_ change: (inout Book) throws -> Void) -> Bool {
    do {
      try commit(change)
      return true
    } catch {
      self.error = error.localizedDescription
      return false
    }
  }
  func collectShared() {
    guard url.lastPathComponent == "Rose.json", let folder = try? SharedQueue.folder(),
      let items = try? FileManager.default.contentsOfDirectory(
        at: folder, includingPropertiesForKeys: nil)
    else { return }
    for file in items where file.pathExtension == "pending" {
      do {
        let alert = try JSONDecoder().decode(AlertItem.self, from: Data(contentsOf: file))
        if !book.alerts.contains(where: { $0.id == alert.id })
          && !book.rows.contains(where: { $0.alert == alert.id })
        {
          if !book.seenAlert(alert) { try commit { try $0.receive(alert) } }
        }
        try FileManager.default.removeItem(at: file)
      } catch { self.error = "Could not collect a shared payment. It will be retried on launch." }
    }
  }
  func refreshWidget() {
    guard !isolated else { return }
    let defaults = UserDefaults.standard
    let group = UserDefaults(suiteName: "group.labs.ravyn.HisaabKitaab")
    var values = [String: String]()
    if defaults.bool(forKey: "lock") {
      values["details"] = "App lock keeps amounts hidden"
    } else if !defaults.bool(forKey: "widget") {
      values["details"] = "Enable widget balance in app settings"
    } else if hide {
      values["details"] = "Amounts hidden in the app"
    } else if book.wallets.isEmpty || blocked {
      values["details"] = "Open the app to check your accounts"
    } else {
      values["balance"] = money(book.combined)
      let thisMonth = period(periodMonth(Date())).map(\.spent).reduce(0, +)
      values["details"] = "Spent " + money(thisMonth) + " this month"
      let tomorrow = Calendar.current.date(
        byAdding: .day, value: 1, to: Calendar.current.startOfDay(for: Date()))!
      values["validUntil"] = String(tomorrow.timeIntervalSince1970)
    }
    group?.removeObject(forKey: "balance")
    group?.set(values, forKey: "figures")
    WidgetCenter.shared.reloadAllTimelines()
  }
  func money(_ n: Money) -> String { hide ? "••••" : "Rs. " + digits(n) }
  func period(_ date: Date) -> [Entry] {
    let cal = Calendar.current
    let from = cal.date(
      byAdding: .day, value: max(0, start - 1), to: cal.dateInterval(of: .month, for: date)!.start)!
    let until = cal.date(byAdding: .month, value: 1, to: from)!
    return book.active.filter { $0.date >= from && $0.date < until }
  }
  var current: [Entry] { period(month) }
  var spent: Money { current.map(\.spent).reduce(0, +) }
  var received: Money { current.map(\.received).reduce(0, +) }
}
struct CaptureBankAlert: AppIntent {
  static var title: LocalizedStringResource = "Send bank message to Review"
  static var authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication
  @Parameter(title: "Message") var message: String
  @MainActor func perform() async throws -> some IntentResult & ProvidesDialog {
    guard let a = AlertItem(message) else {
      return .result(dialog: "Could not identify a payment. Check the message.")
    }
    if Store.shared.book.seenAlert(a) {
      return .result(dialog: "This payment is already in Hisaab Kitaab.")
    }
    try Store.shared.commit { try $0.receive(a) }
    return .result(dialog: "Saved to Review.")
  }
}
@main struct HisaabKitaab: App {
  @StateObject var store = Store.shared
  @StateObject private var updates = PhoneUpdates()
  @AppStorage("theme") var theme = 0
  var body: some Scene {
    WindowGroup {
      Root().modifier(UpdatePrompt()).font(.anek(16)).environmentObject(store).environmentObject(
        updates
      ).preferredColorScheme(
        theme == 0 ? nil : theme == 1 ? .light : .dark
      ).tint(.rose)
    }
  }
}
struct Root: View {
  @EnvironmentObject var s: Store
  @AppStorage("lock") var lock = false
  @Environment(\.scenePhase) var phase
  @State var unlocked = false
  @State var authenticating = false
  @State var route: String?
  func unlock() {
    guard !authenticating else { return }
    authenticating = true
    Task {
      defer { authenticating = false }
      unlocked =
        (try? await LAContext().evaluatePolicy(
          .deviceOwnerAuthentication, localizedReason: "Unlock Hisaab Kitaab")) == true
    }
  }
  var body: some View {
    ZStack {
      if lock && !unlocked {
        Button("Unlock Hisaab Kitaab", systemImage: "lock", action: unlock).onAppear {
          if phase == .active { unlock() }
        }
      } else if s.book.wallets.isEmpty {
        Setup()
      } else {
        RoseShell().modifier(PermissionPrompt()).sheet(
          isPresented: Binding(get: { route != nil }, set: { if !$0 { route = nil } })
        ) {
          NavigationStack {
            if route == "settings" {
              Settings()
            } else {
              Editor(
                kind: route == "expense" ? .expense : route == "income" ? .income : .transfer,
                done: { route = nil })
            }
          }
        }
      }
      if phase != .active {
        Color.paper.ignoresSafeArea().overlay(Image(systemName: "lock.fill").font(.largeTitle))
      }
    }.onAppear {
      s.collectShared()
      s.refreshWidget()
    }.onOpenURL { url in
      if url.scheme == "hisaabkitaab", let key = url.host,
        ["settings", "expense", "income", "transfer"].contains(key)
      {
        route = key
      }
    }.onChange(of: phase) { _, p in
      if p == .active {
        s.collectShared()
        s.refreshWidget()
        s.schedule()
      }
      if p == .background { unlocked = false }
      if p == .active && lock && !unlocked { unlock() }
    }
    .alert(
      "Hisaab Kitaab",
      isPresented: Binding(get: { s.error != nil }, set: { if !$0 { s.error = nil } })
    ) {
      Button("OK") { s.error = nil }
    } message: {
      Text(s.error ?? "")
    }
  }
}
struct Amount: View {
  var label: String
  @Binding var text: String
  var body: some View {
    TextField(label, text: $text).keyboardType(.decimalPad).onChange(of: text) { _, v in
      let parts = v.replacingOccurrences(of: ",", with: "").components(separatedBy: ".")
      if parts.count <= 2, let n = Int64(parts[0]), n >= 0 {
        let value =
          n.formatted(.number.locale(Locale(identifier: "en_US")))
          + (parts.count == 2 ? "." + parts[1] : "")
        if value != v { text = value }
      }
    }
  }
}
struct Setup: View {
  @EnvironmentObject var s: Store
  var body: some View {
    NavigationStack {
      VStack(spacing: 0) {
        ShopHeader(title: "Hisaab Kitaab") { EmptyView() }
        ScrollView {
          VStack(alignment: .leading, spacing: 16) {
            Image("Logo").resizable().frame(width: 72, height: 72).clipShape(
              RoundedRectangle(cornerRadius: 18))
            Text("Your money, in balance.").font(.anek(32, "Bold"))
            Text(
              "Start with the money you have today. Your accounts and payments stay on this iPhone."
            ).font(.anek(18)).foregroundStyle(Color.soft)
            HStack {
              Mark(name: "Meezan Bank")
              VStack(alignment: .leading) {
                Text("Meezan Bank").font(.anek(18, "SemiBold"))
                Text("Ready to review").foregroundStyle(Color.soft)
              }
              Spacer()
              Text("−Rs. 1,250").foregroundStyle(Color.berry).font(.anek(18, "SemiBold"))
            }.padding().shopCard().accessibilityElement(children: .combine)
            Text(
              "Share a bank message or use Shortcuts to send payments to Review. You choose what gets saved."
            ).font(.anek(16))
            NavigationLink {
              OpeningAccounts()
            } label: {
              Text("Set up accounts").font(.anek(18, "SemiBold")).foregroundStyle(.white).frame(
                maxWidth: .infinity, minHeight: 52
              ).background(Color.sign, in: RoundedRectangle(cornerRadius: 16))
            }
            Button("Start with cash") {
              s.save {
                $0.wallets.append(Wallet(name: "Cash", kind: "Cash", opening: 0, opened: Date()))
              }
            }.frame(maxWidth: .infinity, minHeight: 42)
            NavigationLink("Restore a backup") { DataTools() }.frame(
              maxWidth: .infinity, minHeight: 42)
          }.padding(24)
        }
      }.background(Color.paper).toolbar(.hidden, for: .navigationBar)
    }
  }
}
private let institutions = ["Cash", "Meezan Bank", "JazzCash", "Easypaisa", "SadaPay", "NayaPay"]
private func institutionKind(_ name: String) -> String {
  name == "Cash" ? "Cash" : name == "Meezan Bank" ? "Bank" : "Digital wallet"
}
private struct OpeningAccount: Identifiable {
  let id = UUID()
  var name: String
  var kind: String
  var amount = ""
  var suffix = ""
  var negative = false
}
private struct OpeningAccounts: View {
  @EnvironmentObject var s: Store
  @State private var accounts = [OpeningAccount]()
  @State private var error = ""
  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 12) {
        Text("Where do you keep money?").font(.anek(24, "SemiBold"))
        LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3)) {
          ForEach(institutions, id: \.self) { bank in
            Button {
              if let idx = accounts.firstIndex(where: { $0.name == bank }) {
                accounts.remove(at: idx)
              } else {
                accounts.append(OpeningAccount(name: bank, kind: institutionKind(bank)))
              }
            } label: {
              VStack {
                Mark(name: bank)
                Text(bank).font(.anek(14, "Medium")).lineLimit(1).minimumScaleFactor(0.65)
              }
              .frame(maxWidth: .infinity, minHeight: 92).background(
                accounts.contains { $0.name == bank } ? Color.pinkTile : Color.card,
                in: RoundedRectangle(cornerRadius: 16))
            }.buttonStyle(.plain)
          }
        }
        Button("Add another account") { accounts.append(OpeningAccount(name: "", kind: "Bank")) }
        ForEach($accounts) { $w in
          VStack(alignment: .leading, spacing: 10) {
            HStack {
              TextField("Account name", text: $w.name)
              Button {
                accounts.removeAll { $0.id == w.id }
              } label: {
                Image(systemName: "minus.circle")
              }.accessibilityLabel("Remove account")
            }
            Picker("Type", selection: $w.kind) {
              ForEach(["Bank", "Cash", "Credit card", "Digital wallet", "Broker"], id: \.self) {
                Text($0)
              }
            }
            if w.kind != "Cash" {
              TextField("Last four digits (optional)", text: $w.suffix).keyboardType(.numberPad)
            }
            Amount(
              label: w.kind == "Credit card" ? "Amount owed" : "Opening balance", text: $w.amount)
            if w.kind == "Bank" { Toggle("Overdrawn", isOn: $w.negative) }
          }.textFieldStyle(.roundedBorder).padding().shopCard()
        }
        if !error.isEmpty { Text(error).foregroundStyle(Color.berry) }
        Button("Continue", action: save).buttonStyle(.borderedProminent).disabled(accounts.isEmpty)
      }.padding(20)
    }.rosePage("Accounts")
  }
  func save() {
    var list = [Wallet]()
    for a in accounts {
      let name = a.name.trimmingCharacters(in: .whitespacesAndNewlines)
      guard !name.isEmpty, !list.contains(where: { $0.name.lowercased() == name.lowercased() }),
        let amount = parse(a.amount.isEmpty ? "0" : a.amount),
        a.kind == "Cash" || a.suffix.isEmpty
          || (a.suffix.count == 4 && a.suffix.allSatisfy(\.isNumber))
      else {
        error = "Use distinct account names, valid amounts and four digits or no suffix."
        return
      }
      let debt = a.kind == "Credit card" || (a.kind == "Bank" && a.negative)
      list.append(
        Wallet(
          name: name, kind: a.kind, opening: debt ? -amount : amount,
          suffix: a.kind == "Cash" || a.suffix.isEmpty ? nil : a.suffix, opened: Date()))
    }
    s.save { $0.wallets = list }
  }
}

struct WalletForm: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  @State var name = ""
  @State var kind = "Bank"
  @State var value = "0"
  @State var suffix = ""
  var body: some View {
    Form {
      Menu("Choose a bank or wallet") {
        ForEach(institutions, id: \.self) { bank in
          Button(bank) {
            name = bank
            kind = institutionKind(bank)
          }
        }
      }
      Picker("Type", selection: $kind) {
        ForEach(["Cash", "Bank", "Digital wallet", "Credit card", "Broker"], id: \.self) {
          Text($0)
        }
      }
      TextField("Account name", text: $name)
      if kind != "Cash" {
        TextField("Last four digits (optional)", text: $suffix).keyboardType(.numberPad)
      }
      Amount(label: kind == "Credit card" ? "Amount owed" : "Opening balance", text: $value)
      Button("Save") {
        guard let n = parse(value) else { return }
        if s.save({
          let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
          let chosen = trimmed.isEmpty ? kind : trimmed
          guard !$0.wallets.contains(where: { $0.name.lowercased() == chosen.lowercased() }) else {
            throw Problem.duplicateName
          }
          $0.wallets.append(
            Wallet(
              name: chosen, kind: kind, opening: kind == "Credit card" ? -n : n,
              suffix: kind == "Cash" || suffix.isEmpty ? nil : suffix, opened: Date())
          )
        }) {
          dismiss()
        }
      }.disabled(
        parse(value) == nil
          || (kind != "Cash" && !suffix.isEmpty
            && (suffix.count != 4 || !suffix.allSatisfy(\.isNumber)))
      )
    }.rosePage("Add account")
  }
}
