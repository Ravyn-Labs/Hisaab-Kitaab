import SwiftUI

@MainActor final class PhoneUpdates: ObservableObject {
  private let storeID = Bundle.main.object(forInfoDictionaryKey: "HKAppStoreID") as? String ?? ""
  private let installed =
    Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
  private let version =
    Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
  private let system = ProcessInfo.processInfo.operatingSystemVersion.majorVersion
  private let cache = "verifiedPhoneOffer"
  private var shown: Int?
  @Published private(set) var pending: PhoneRelease?
  @Published private(set) var checking = false
  @Published private(set) var status = ""
  @Published var prompt = false
  var configured: Bool {
    installed > 0 && PhoneRelease.components(version) != nil
      && storeID.range(of: #"^[1-9][0-9]{4,18}$"#, options: .regularExpression) != nil
  }
  var required: Bool { pending?.required(installed: installed, version: version) ?? false }
  var store: URL? { configured ? URL(string: "https://apps.apple.com/app/id" + storeID) : nil }
  init() {
    if configured, let data = UserDefaults.standard.data(forKey: cache) {
      pending = try? PhoneRelease.offer(
        data, storeID: storeID, installed: installed, system: system)
    }
  }
  func check(manual: Bool) async {
    guard configured else {
      if manual {
        status =
          "This development build has no App Store listing. Install a newer iPhone build through Xcode."
      }
      return
    }
    guard !checking else { return }
    checking = true
    defer { checking = false }
    do {
      let manifest = URL(
        string:
          "https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/latest/download/HisaabKitaab-update.json"
      )!
      let session = URLSession(configuration: .ephemeral)
      defer { session.invalidateAndCancel() }
      let (bytes, response) = try await session.bytes(
        for: URLRequest(
          url: manifest, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12))
      guard let http = response as? HTTPURLResponse, http.statusCode == 200,
        http.url?.scheme == "https", http.expectedContentLength <= 65536
      else { throw Problem.invalid }
      var data = Data()
      for try await byte in bytes {
        guard data.count < 65536 else { throw Problem.invalid }
        data.append(byte)
      }
      let latest = try PhoneRelease.offer(
        data, storeID: storeID, installed: installed, system: system)
      if let latest {
        pending = latest
        UserDefaults.standard.set(data, forKey: cache)
        status = ""
      } else if try JSONDecoder().decode(PhoneRelease.Manifest.self, from: data).ios != nil {
        UserDefaults.standard.removeObject(forKey: cache)
        pending = nil
        status = "No newer compatible iPhone version is available."
      } else {
        status = "No iPhone release is listed."
      }
    } catch { status = "Couldn’t check for updates. Try again later." }
    if let pending, manual || shown != pending.versionCode || required {
      shown = pending.versionCode
      prompt = true
    }
  }
}
struct UpdatePrompt: ViewModifier {
  @EnvironmentObject var updates: PhoneUpdates
  @Environment(\.scenePhase) var phase
  @Environment(\.openURL) var open
  func body(content: Content) -> some View {
    content.task(id: phase) {
      if phase == .active { await updates.check(manual: false) }
    }.alert(updates.required ? "Update required" : "Update available", isPresented: $updates.prompt)
    {
      if let url = updates.store {
        Button("Open App Store") { open(url) }
      }
      if !updates.required { Button("Later", role: .cancel) {} }
    } message: {
      Text("Hisaab Kitaab \(updates.pending?.version ?? "") is available for iPhone.")
    }
  }
}
struct UpdateSettings: View {
  @EnvironmentObject var updates: PhoneUpdates
  var body: some View {
    Section("Updates") {
      if let pending = updates.pending, let link = updates.store {
        Link(destination: link) {
          HStack {
            Circle().fill(.red).frame(width: 10, height: 10)
            Text("Update to \(pending.version)")
            Spacer()
            Image(systemName: "arrow.up.right")
          }
        }
      }
      Button(updates.checking ? "Checking…" : "Check for updates") {
        Task { await updates.check(manual: true) }
      }.disabled(updates.checking)
      if !updates.status.isEmpty { Text(updates.status).font(.footnote) }
    }
  }
}
