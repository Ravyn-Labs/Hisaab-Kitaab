import PDFKit
import SwiftUI
import UniformTypeIdentifiers

private struct BackupFile: FileDocument {
  static let readableContentTypes: [UTType] = [.data]
  let data: Data
  init(data: Data) { self.data = data }
  init(configuration: ReadConfiguration) throws {
    guard let d = configuration.file.regularFileContents else { throw Problem.invalid }
    data = d
  }
  func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
    FileWrapper(regularFileWithContents: data)
  }
}
struct DataTools: View {
  @State private var saving = false
  @State private var undo = false
  @State private var mapping: ImportBatch.Columns?
  @State private var input: Data?
  @State private var backupFile: BackupFile?
  @EnvironmentObject var s: Store
  @AppStorage("backupDays") private var backupDays = 14
  @AppStorage("lastBackup") private var lastBackup = 0.0
  @State private var code = ""
  @State private var key = ""
  @State private var importing = false
  @State private var csv = false
  @State private var restored: Book?
  @State private var batch: ImportBatch?
  @State private var selection: UUID?
  @State private var android = false
  var last: [Entry] {
    guard let id = s.book.lastImport else { return [] }
    return s.book.active.filter { $0.importID == id }
  }
  @State private var status = ""
  var body: some View {
    Form {
      Section("Encrypted backup") {
        LabeledContent(
          "Last saved",
          value: lastBackup == 0
            ? "Never"
            : Date(timeIntervalSince1970: lastBackup).formatted(date: .abbreviated, time: .omitted))
        Picker("Remind me", selection: $backupDays) {
          ForEach([0, 7, 14, 30, 90], id: \.self) { days in
            Text(days == 0 ? "Off" : "Every \(days) days").tag(days)
          }
        }
        Button("Create backup") {
          do {
            let (data, recovery) = try Archive.backup(s.book)
            _ = try Archive.open(data, code: recovery)
            backupFile = BackupFile(data: data)
            code = recovery
          } catch { status = error.localizedDescription }
        }
        if backupFile != nil {
          Text("Keep this recovery key separately. Without it the backup cannot be opened.").font(
            .footnote)
          Text(code).font(.body.monospaced()).textSelection(.enabled)
          Button("Save verified backup") { saving = true }
        }
      }
      Section("Restore or migrate") {
        Text(
          "For Android 0.7.7 use your backup passphrase. Import includes active payments, accounts, loan and split balances, budgets, allocations, scheduled payments, broker values and compatible rules. Receipt photos, pending alerts, source and fund rules, old versions and app preferences stay on Android. Keep your original backup."
        ).font(.footnote)
        SecureField("Recovery key or passphrase", text: $key).autocorrectionDisabled()
          .textInputAutocapitalization(.never)
        Button("Choose backup") {
          csv = false
          importing = true
        }.disabled(key.isEmpty)
      }
      Section("Statement and CSV import") {
        Text(
          "Choose a CSV, a Notion export or a text PDF. Match columns and check the amounts before importing. Dates with slashes use day/month/year."
        ).font(.footnote)
        Picker("Account", selection: $selection) {
          Text("Choose").tag(nil as UUID?)
          ForEach(s.book.availableAccounts) { Text($0.name).tag(Optional($0.id)) }
        }
        .onChange(of: selection) { batch = nil }
        Text(
          "For text PDFs use date, description, signed amount or CR/DR, then balance in chronological order. Check the preview against the original."
        ).font(.footnote)
        Button("Preview CSV or PDF") {
          csv = true
          importing = true
        }.disabled(selection == nil)
        if let mapping, let input, let selection {
          DisclosureGroup("Match CSV columns") {
            ForEach(ImportBatch.Columns.names.indices, id: \.self) { i in
              Picker(
                ImportBatch.Columns.names[i],
                selection: Binding(
                  get: { mapping.indices[i] },
                  set: {
                    self.mapping?.indices[i] = $0
                    batch = nil
                  })
              ) {
                Text("None").tag(-1)
                ForEach(mapping.headers.indices, id: \.self) { idx in
                  Text("\(idx+1). " + mapping.headers[idx]).tag(idx)
                }
              }
            }
            if mapping.indices[6] < 0 {
              Picker(
                "Amounts",
                selection: Binding(
                  get: { mapping.flow },
                  set: {
                    self.mapping?.flow = $0
                    batch = nil
                  })
              ) {
                ForEach(ImportBatch.Columns.Flow.allCases, id: \.self) { Text($0.rawValue) }
              }
            }
            Text(
              "Use Date and Title with Amount or separate Debit and Credit columns. In automatic mode, positive amounts are income unless Type says otherwise."
            ).font(.footnote)
          }
          Button("Refresh preview") {
            do {
              batch = try ImportBatch(input, book: s.book, wallet: selection, columns: mapping)
              status = ""
            } catch {
              batch = nil
              status = "Check each column, date and running balance."
            }
          }
        }
        if let batch {
          if batch.reconciled {
            Label("Running balances match between parsed rows", systemImage: "checkmark.circle")
          }
          Text("\(batch.rows.count) to import · \(batch.skipped) duplicates or unsupported rows")
          LabeledContent("Received", value: s.money(batch.rows.map(\.received).reduce(0, +)))
          LabeledContent("Spent", value: s.money(batch.rows.map(\.spent).reduce(0, +)))
          ForEach(batch.rows.prefix(100)) { e in
            LabeledContent(e.title, value: s.money(e.kind == .income ? e.value : -e.value))
          }
          if batch.rows.count > 100 {
            Text("Showing the first 100 payments. Totals include all payments.")
          }
          Button("Import") {
            if s.save({ b in
              let id = UUID()
              for var e in batch.rows {
                e.importID = id
                try b.post(e)
              }
              b.lastImport = id
            }) {

              self.batch = nil
              mapping = nil
              input = nil
              status = "Import saved."
            }
          }.disabled(batch.rows.isEmpty)
        }
        if !last.isEmpty {
          Button("Undo last import", role: .destructive) { undo = true }
            .confirmationDialog(
              "Reverse the last \(last.count) imported payments?", isPresented: $undo,
              titleVisibility: .visible
            ) {
              Button("Reverse import", role: .destructive) {
                if s.save({ b in
                  for e in last { try b.reverse(e) }
                  b.lastImport = nil
                }) {

                  batch = nil
                  status = "Import reversed."
                }
              }
            }
        }
      }
      if !status.isEmpty { Text(status) }
    }.rosePage("Backups and import")
      .fileExporter(
        isPresented: $saving, document: backupFile, contentType: .data,
        defaultFilename: "Hisaab-\(Date().formatted(.iso8601.year().month().day())).hkios"
      ) { result in
        switch result {
        case .success:
          UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: "lastBackup")
          status = "Backup saved. Keep your recovery key separately."
        case .failure(let error): status = error.localizedDescription
        }
      }
      .fileImporter(isPresented: $importing, allowedContentTypes: [.data]) { result in
        batch = nil
        mapping = nil
        input = nil
        do {
          let url = try result.get()
          let access = url.startAccessingSecurityScopedResource()
          defer { if access { url.stopAccessingSecurityScopedResource() } }
          guard let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize,
            size <= (csv ? 2_000_000 : 200_000_000)
          else { throw Problem.invalid }
          let data = try Data(contentsOf: url)
          batch = nil
          status = ""
          if csv, let selection {
            var input = data
            if data.starts(with: Data("%PDF".utf8)) {
              guard let doc = PDFDocument(data: data), !doc.isLocked, let contents = doc.string
              else { throw Problem.invalid }
              input = try Statement.csv(contents)
            } else {
              self.input = input
              mapping = try ImportBatch.Columns(input)
            }
            batch = try ImportBatch(input, book: s.book, wallet: selection)
          } else {
            android = data.starts(with: Data("HKBK".utf8))
            restored =
              android
              ? try AndroidBackup.open(data, passphrase: key) : try Archive.open(data, code: key)
          }
        } catch {
          status =
            mapping != nil
            ? "Match your CSV columns, then refresh the preview."
            : csv
              ? "Could not import. Check the file layout, dates and running balances."
              : "Could not restore. Check the key or passphrase. Unsupported records or inconsistent balances also stop migration."
        }
      }
      .confirmationDialog(
        "Replace your current ledger with \(restored?.wallets.count ?? 0) accounts and \(restored?.active.count ?? 0) active payments from this \(android ? "Android":"iPhone") backup?",
        isPresented: Binding(get: { restored != nil }, set: { if !$0 { restored = nil } }),
        titleVisibility: .visible, presenting: restored
      ) { book in
        Button("Replace ledger", role: .destructive) {
          if s.save({ $0 = book }) {
            key = ""
            backupFile = nil
            code = ""

            selection = nil
            status = "Restored."
          }
        }
        Button("Cancel", role: .cancel) {}
      }
  }
}
