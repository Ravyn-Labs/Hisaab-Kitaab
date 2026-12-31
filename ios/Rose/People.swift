import Photos
import SwiftUI

struct Detail: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  let id: UUID
  @State var reversing = false
  @State var export: URL?
  @State private var photoStatus = ""
  @State private var saving = false
  var body: some View {
    List {
      if let e = s.book.active.first(where: { $0.id == id }) {
        Section(e.kind.rawValue) {
          Text(s.money(e.value)).font(.largeTitle.bold())
          Text(e.title).font(.headline)
          Text(e.date, format: .dateTime.month().day().year())
          Text(e.category)
          if let w = s.book.wallets.first(where: { $0.id == e.wallet }) { Text(w.name) }
          if let to = s.book.wallets.first(where: { $0.id == e.to }) { Text("To " + to.name) }
          if e.fee > 0 { LabeledContent("Fee", value: s.money(e.fee)) }
          if !e.notes.isEmpty { Text(e.notes) }
          if !e.event.isEmpty { Text(e.event) }
          if let data = e.receipt, let photo = UIImage(data: data) {
            Image(uiImage: photo).resizable().scaledToFit()
          }
          if e.alert != nil { Label("Linked", systemImage: "link") }
          if let due = e.due {
            LabeledContent("Due", value: due.formatted(date: .abbreviated, time: .omitted))
          }
        }
        if e.kind == .split {
          Section("Split breakdown") {
            LabeledContent("Your share", value: s.money(e.value - e.shares.values.reduce(0, +)))
            if !s.hide {
              Button("Create split image") { makeImage(e) }
            }
          }
        }
        ForEach(e.debts.keys.sorted(), id: \.self) { p in DebtPanel(e: e, p: p) }
        let children = s.book.active.filter { $0.parent == id }
        if !children.isEmpty {
          Section(e.kind == .expense ? "Refunds" : "Repayment history") {
            ForEach(children) { payment in Row(e: payment) }
          }
        }
        if e.kind == .expense && s.book.refundable(e) > 0 {
          NavigationLink("Add a refund") { Editor(kind: .refund, origin: e) }
        }
        if e.kind == .repay && e.alert == nil {
          ForEach(s.book.alerts.filter { $0.out == e.out && $0.amount == e.value }) { a in
            Button("Link bank alert · " + a.party) { s.save { try $0.link(a, to: e) } }
          }
        }
        if !children.isEmpty && e.kind == .split {
          NavigationLink("Edit people and shares") { Editor(kind: .split, existing: e) }
        }
        if children.isEmpty {
          if e.kind == .expense {
            NavigationLink("Convert to split") { Editor(kind: .split, existing: e) }
          }
          if e.parent == nil && e.kind != .adjustment {
            NavigationLink("Edit") { Editor(kind: e.kind, existing: e) }
          }
          Button("Reverse transaction", role: .destructive) { reversing = true }
            .confirmationDialog("Reverse this transaction?", isPresented: $reversing) {
              Button("Reverse", role: .destructive) {
                if s.save({ try $0.reverse(e) }) { dismiss() }
              }
            }
        }
        let previous = s.book.history.filter { $0.id == id }
        if !previous.isEmpty {
          Section("Previous versions") {
            ForEach(previous.indices, id: \.self) { i in
              LabeledContent(previous[i].title, value: s.money(previous[i].value))
            }
          }
        }
      }
    }.rosePage("Transaction").onChange(
      of: s.book.rows.count
    ) { export = nil }
    .sheet(
      isPresented: Binding(get: { export != nil && !s.hide }, set: { if !$0 { export = nil } })
    ) {
      if let export, let png = UIImage(contentsOfFile: export.path) {
        NavigationStack {
          VStack(spacing: 16) {
            ScrollView {
              Image(uiImage: png).resizable().scaledToFit().clipShape(
                RoundedRectangle(cornerRadius: 16)
              ).accessibilityLabel("Split bill preview")
              Text(
                "The image shows the original shares. It leaves out bank details, notes and payment status."
              ).font(.anek(16)).foregroundStyle(Color.soft).padding(.vertical, 10)
            }
            if !photoStatus.isEmpty { Text(photoStatus).font(.footnote) }
            Button {
              saving = true
              Task {
                await saveImage(export)
                saving = false
              }
            } label: {
              Label("Save to Photos", systemImage: "photo.badge.plus").frame(
                maxWidth: .infinity, minHeight: 50
              ).foregroundStyle(.white).background(
                Color.sign, in: RoundedRectangle(cornerRadius: 15))
            }.disabled(saving)
            ShareLink(item: export) {
              Label("Share split image", systemImage: "square.and.arrow.up").frame(minHeight: 44)
            }
          }.padding(20).rosePage("Split bill").toolbar {
            Button("Done") { self.export = nil }.foregroundStyle(.white)
          }
        }
      }
    }
  }
  @MainActor func makeImage(_ e: Entry) {
    do {
      let data = try SplitImage.render(e)
      let file = URL.temporaryDirectory.appending(path: "Split-\(UUID()).png")
      try data.write(to: file, options: [.atomic, .completeFileProtection])
      photoStatus = ""
      export = file
    } catch { s.error = error.localizedDescription }
  }
  @MainActor func saveImage(_ url: URL) async {
    guard await PHPhotoLibrary.requestAuthorization(for: .addOnly) == .authorized else {
      photoStatus =
        "Allow Hisaab Kitaab to add photos in iPhone Settings, or use Share split image."
      return
    }
    do {
      try await PHPhotoLibrary.shared().performChanges {
        PHAssetCreationRequest.forAsset().addResource(with: .photo, fileURL: url, options: nil)
      }
      photoStatus = "Saved to Photos."
    } catch { photoStatus = error.localizedDescription }
  }

}
struct DebtPanel: View {
  @EnvironmentObject var s: Store
  let e: Entry, p: String
  var body: some View {
    let remaining = s.book.left(e, p)
    let out = [Kind.borrow, .otherPaid].contains(e.kind)
    let waived = s.book.active.filter { $0.parent == e.id && $0.person == p && $0.kind == .waive }
      .map(\.value).reduce(0, +)
    Section(p) {
      LabeledContent(
        e.kind == .split ? "Share" : out ? "Originally borrowed" : "Originally lent",
        value: s.money(e.debts[p]!))
      LabeledContent(
        out ? "Repaid" : "Received back", value: s.money(e.debts[p]! - remaining - waived))
      if waived > 0 { LabeledContent("Written off", value: s.money(waived)) }
      if remaining == 0 {
        Label("Settled", systemImage: "checkmark.circle.fill").foregroundStyle(Color.jade)
      } else {
        LabeledContent("Outstanding", value: s.money(remaining))
        if let part = e.installment, part > 0, let due = e.due {
          let paid = e.value - remaining
          let next =
            Calendar.current.date(
              byAdding: .month, value: Int(paid / part) * max(1, min(120, e.interval ?? 1)), to: due
            ) ?? due
          LabeledContent(
            "Due " + next.formatted(date: .abbreviated, time: .omitted),
            value: s.money(min(remaining, part - paid % part)))
        }
        NavigationLink(e.kind == .split ? "Mark as paid" : "Record repayment") {
          Editor(kind: .repay, origin: e, borrower: p)
        }
        ForEach(s.book.alerts.filter { $0.out == out && $0.amount <= remaining }) { a in
          NavigationLink("Link bank alert · " + a.party + " · " + s.money(a.amount)) {
            Editor(kind: .repay, origin: e, borrower: p, alert: a)
          }
        }
        if !out && !s.hide {
          ShareLink(
            item: "Hi \(p), a reminder that \(s.money(remaining)) is still due for \(e.title)."
          ) { Text("Share reminder") }
        }
        NavigationLink("Write off") { Editor(kind: .waive, origin: e, borrower: p) }
      }
    }
  }
}
