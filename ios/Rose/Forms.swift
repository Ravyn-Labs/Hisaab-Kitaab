import PhotosUI
import SwiftUI

struct Editor: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  let kind: Kind
  var preset: Entry?
  var existing: Entry?
  var origin: Entry?
  var borrower = ""
  var alert: AlertItem?
  var plan: Plan?
  var done: (() -> Void)?
  @State private var wallet: UUID?
  @State private var destination: UUID?
  @State private var text = ""
  @State private var title = ""
  @State private var person = ""
  @State private var fee = ""
  @State private var category = "Other"
  @State private var notes = ""
  @State private var date = Date()
  @State private var due = Date()
  @State private var installment = ""
  @State private var remember = false
  @State private var inTransit = false
  @State private var applied = false
  @State private var dated = false
  @State private var event = ""
  @State private var memberName = ""
  @State private var members = [Member]()
  @State private var includeMe = true
  @State private var interval = 1
  @State private var discard = false
  @State private var mode = 0

  @State private var photo: PhotosPickerItem?
  @State private var image: Data?
  @State private var error = ""
  @State private var initialized = false
  @AppStorage("favorites") private var favorites = ""
  var choices: [String] {
    var all =
      s.book.categoryList(income: kind == .income)
    if !all.contains(category) { all.append(category) }
    let preferred = favorites.components(separatedBy: "|")
    return all.filter { preferred.contains($0) } + all.filter { !preferred.contains($0) }
  }
  var out: Bool {
    kind == .repay || kind == .waive
      ? origin?.kind == .borrow || origin?.kind == .otherPaid : !kind.incoming
  }
  var body: some View {
    Form {
      Section {
        if kind == .expense || kind == .income {
          Scale(input: s.scaleInput(kind: kind, amount: parse(text) ?? 0, editing: existing?.id))
            .listRowBackground(Color.air)
        }
        HStack {
          Text("Rs.")
          Amount(label: "Amount", text: $text).font(.title.bold()).disabled(alert != nil)
        }
        if alert == nil { Calculator(text: $text) }
        if let origin {
          let limit = kind == .refund ? s.book.refundable(origin) : s.book.left(origin, borrower)
          LabeledContent("Outstanding", value: s.money(limit))
          if alert == nil { Button("Use full balance") { text = digits(limit) } }
        }
        if kind != .waive && kind != .otherPaid {
          walletPicker(out ? "Paid from" : "Received into", $wallet)
          if kind == .transfer {
            walletPicker("To", $destination)
            if s.book.wallets.contains(where: { $0.id == destination && $0.kind == "Broker" }) {
              Toggle("Money is still on the way", isOn: $inTransit)
            }
            if s.book.wallets.contains(where: { $0.id == destination && $0.kind == "Credit card" })
            {
              Text("Card payment").font(.caption)
            }
          }
          if out && kind != .repay { Amount(label: "Fee", text: $fee) }
        }
        if [.lend, .borrow, .otherPaid].contains(kind) {
          TextField("Person’s name", text: $person)
        }
        if [.expense, .income, .split, .otherPaid].contains(kind) {
          Picker("Category", selection: $category) { ForEach(choices, id: \.self) { Text($0) } }
          let favorite = favorites.components(separatedBy: "|").contains(category)
          Button(
            favorite ? "Remove favourite" : "Favourite category",
            systemImage: favorite ? "star.fill" : "star"
          ) {
            var names = favorites.components(separatedBy: "|").filter {
              !$0.isEmpty && $0 != category
            }
            if !favorite { names.append(category) }
            favorites = names.joined(separator: "|")
          }
        }
        TextField("Description", text: $title)
        DatePicker("Date", selection: $date, displayedComponents: .date)
      }
      if kind == .split {
        Section("Who shared it?") {
          HStack {
            TextField("Person’s name", text: $memberName)
            Button("Add") { insertMember() }.accessibilityLabel("Add person").buttonStyle(
              .borderless
            ).disabled(
              memberName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
          }
          let known = Set(s.book.active.flatMap { $0.debts.keys }).subtracting(members.map(\.name))
            .sorted()
          if !known.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
              HStack {
                ForEach(known, id: \.self) { name in
                  Button(name) {
                    memberName = name
                    insertMember()
                  }.buttonStyle(.bordered)
                }
              }
            }
          }
          if members.isEmpty {
            Text("Save now and add people later.").font(.anek(14)).foregroundStyle(Color.soft)
          }
          Picker("Split", selection: $mode) {
            Text("Equal").tag(0)
            Text("Amounts").tag(1)
            Text("Percent").tag(2)
          }
          if mode == 0 && !members.isEmpty { Toggle("Include me", isOn: $includeMe) }
          ForEach($members) { $member in
            HStack {
              Text(member.name)
              Spacer()
              if mode != 0 {
                Amount(label: mode == 1 ? "Amount" : "Percent", text: $member.value)
                  .multilineTextAlignment(.trailing).frame(maxWidth: 140)
              }
              Button {
                members.removeAll { $0.id == member.id }
              } label: {
                Image(systemName: "minus.circle")
              }.buttonStyle(.borderless).accessibilityLabel("Remove " + member.name)
            }
          }
          if let n = parse(text), let shares = try? shareMap(n) {
            ForEach(shares.keys.sorted(), id: \.self) { p in
              LabeledContent(p, value: s.money(shares[p]!))
            }
            LabeledContent("Your share", value: s.money(n - shares.values.reduce(0, +)))
          }
        }
      }
      Section {
        if [.lend, .borrow, .split].contains(kind) {
          Toggle("Due date", isOn: $dated)
          if dated { DatePicker("Due", selection: $due, displayedComponents: .date) }
        }
        if dated && [.lend, .borrow].contains(kind) {
          Amount(label: "Instalment amount", text: $installment)
          Stepper("Every \(interval) month(s)", value: $interval, in: 1...120)
        }
        if [.expense, .income].contains(kind) {
          Toggle("Remember category and account", isOn: $remember)
          if applied {
            Text("Suggested from a previous payment with the same description.").font(.caption)
          }
        }
        TextField("Event", text: $event)
        let events = s.book.plans.filter { $0.type == "Event" }
        if !events.isEmpty {
          Menu("Choose an event") { ForEach(events) { p in Button(p.name) { event = p.name } } }
        }
        TextField("Notes", text: $notes, axis: .vertical)
        PhotosPicker(selection: $photo, matching: .images) {
          Label(image == nil ? "Add receipt" : "Change receipt", systemImage: "photo")
        }
        if image != nil {
          Button("Remove receipt") {
            image = nil
            photo = nil
          }
        }
      }
      if !error.isEmpty { Text(error).foregroundStyle(.red) }

    }.rosePage(kind.rawValue)
      .toolbar {
        ToolbarItem(placement: .confirmationAction) {
          Button("Save", action: submit).font(.anek(16, "SemiBold")).foregroundStyle(.white)
        }
      }
      .onAppear {
        if !initialized {
          initialize()
          initialized = true
        }
      }
      .task(id: photo) {
        if let photo, let data = try? await photo.loadTransferable(type: Data.self) {
          image = UIImage(data: data)?.jpegData(compressionQuality: 0.75)
        }
      }
  }
  func walletPicker(_ title: String, _ id: Binding<UUID?>) -> some View {
    Picker(title, selection: id) {
      Text("Choose").tag(nil as UUID?)
      ForEach(s.book.wallets.filter { $0.archived != true || $0.id == id.wrappedValue }) {
        Text($0.name).tag(Optional($0.id))
      }
    }
  }
  func initialize() {
    wallet = existing?.wallet ?? origin?.wallet ?? s.book.availableAccounts.first?.id
    destination = existing?.to ?? preset?.to
    if let e = existing ?? preset {
      inTransit = e.inTransit ?? false
      wallet = e.wallet
      text = e.value == 0 ? "" : digits(e.value)
      title = e.title
      person = e.person
      date = e.date
      category = e.category
      notes = e.notes
      event = e.event
      image = e.receipt
      fee = digits(e.fee)
      remember = e.remember ?? false
      interval = e.interval ?? 1
      if let v = e.installment { installment = digits(v) }
      if let d = e.due {
        dated = true
        due = d
      }
      if !e.shares.isEmpty {
        mode = 1
        members = e.shares.keys.sorted().map { Member(name: $0, value: digits(e.shares[$0]!)) }

      }
    }
    if let origin {
      category = origin.category
      title = origin.title
      if !s.hide {
        text = digits(kind == .refund ? s.book.refundable(origin) : s.book.left(origin, borrower))
      }
    }
    if let a = alert {
      text = digits(a.amount)
      if let hint = a.hint, let match = s.book.wallets.first(where: { $0.suffix == hint }) {
        wallet = match.id
      }
      if let f = a.fee { fee = digits(f) }
      title = a.party
      date = a.date
      if a.party != "Bank alert",
        let previous = s.book.active.first(where: {
          $0.remember == true && $0.title.lowercased() == a.party.lowercased() && $0.kind == kind
        })
      {
        category = previous.category
        if a.hint == nil && s.book.availableAccounts.contains(where: { $0.id == previous.wallet }) {
          wallet = previous.wallet
        }
        applied = true
        remember = true
      }
      if [.expense, .income].contains(kind) {
        let suggestion = s.book.suggestion(a)
        if let t = suggestion.title { title = t }
        if let cat = suggestion.category { category = cat }
        if let w = suggestion.account { wallet = w }
        if suggestion.conflict {
          wallet = nil
          error = "Rules disagree. Check the account and category."
        }
        if let preset {
          wallet = preset.wallet
          title = preset.title
          date = preset.date
          category = preset.category
          notes = preset.notes
        }
      }
    }
    if let p = plan {
      text = digits(p.amount)
      title = p.name
      category = p.category
      if kind == .split,
        let shares = s.book.active.first(where: { $0.bill == p.id && $0.kind == .split })?.shares
          ?? p.template
      {
        members = shares.keys.sorted().map {
          Member(name: $0, value: digits(shares[$0]!))
        }
        mode = 1

        if alert == nil,
          let previous = s.book.active.first(where: { $0.bill == p.id && $0.kind == .split }),
          s.book.availableAccounts.contains(where: { $0.id == previous.wallet })
        {
          wallet = previous.wallet
        }
      }
    }
  }
  func insertMember() {
    let name = memberName.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !name.isEmpty, !members.contains(where: { $0.name.lowercased() == name.lowercased() })
    else {
      error = "Enter a different name."
      return
    }
    members.append(Member(name: name))
    memberName = ""
    error = ""
  }
  func shareMap(_ n: Money) throws -> [String: Money] {
    try Member.shares(n, people: members, mode: mode, includeMe: includeMe)
  }
  func submit() {
    do {
      guard let n = parse(text), let w = wallet, let f = parse(fee.isEmpty ? "0" : fee) else {
        throw Problem.invalid
      }
      let who = borrower.isEmpty ? person.trimmingCharacters(in: .whitespaces) : borrower
      var e = Entry(
        date: date, kind: kind, wallet: w, value: n,
        title: title.isEmpty ? (who.isEmpty ? kind.rawValue : who) : title, category: category,
        notes: notes, fee: f, to: destination, parent: origin?.id, person: who,
        due: dated ? due : nil, alert: alert?.id ?? existing?.alert, out: out, receipt: image,
        event: event, bill: plan?.id ?? existing?.bill)
      if dated && !installment.isEmpty {
        guard let amount = parse(installment) else { throw Problem.invalid }
        e.installment = amount
      }
      e.remember = remember
      e.interval = interval
      e.occurrence = plan?.date ?? existing?.occurrence
      e.importID = existing?.importID
      e.inTransit =
        inTransit && kind == .transfer
        && s.book.wallets.contains { $0.id == destination && $0.kind == "Broker" }
      if kind == .split {
        guard memberName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
          error = "Tap Add next to the name before saving."
          return
        }
        e.shares = try shareMap(n)
      }
      if let existing { e.id = existing.id }
      try s.commit { b in
        if existing == nil { try b.post(e) } else { try b.replace(e) }
        if let plan { try b.advanceBill(plan) }
      }
      if let done { done() } else { dismiss() }
    } catch { self.error = error.localizedDescription }
  }
}
