import SwiftUI
import WidgetKit

struct Snapshot: TimelineEntry {
  var date = Date()
  var balance: String?
  var details = "Enable widget balance in app settings"
}
struct Provider: TimelineProvider {
  func placeholder(in context: Context) -> Snapshot { Snapshot() }
  func getSnapshot(in context: Context, completion: @escaping (Snapshot) -> Void) {
    completion(Snapshot())
  }
  func getTimeline(in context: Context, completion: @escaping (Timeline<Snapshot>) -> Void) {
    let defaults = UserDefaults(suiteName: "group.labs.ravyn.HisaabKitaab")
    let summary = defaults?.dictionary(forKey: "figures") as? [String: String] ?? [:]
    let next = Calendar.current.date(
      byAdding: .day, value: 1, to: Calendar.current.startOfDay(for: Date()))!
    let valid =
      Double(summary["validUntil"] ?? "").map { Date(timeIntervalSince1970: $0) > Date() } ?? false
    var entry = Snapshot()
    if valid || summary["balance"] == nil {
      entry.balance = summary["balance"]
      entry.details = summary["details"] ?? entry.details
    } else {
      entry.details = "Open Hisaab Kitaab to refresh"
    }
    completion(Timeline(entries: [entry], policy: .after(next)))
  }
}
private struct WidgetContent: View {
  let summary: Bool
  let entry: Snapshot
  @Environment(\.colorScheme) var scheme
  private func color(_ light: Int, _ dark: Int) -> Color {
    let n = scheme == .dark ? dark : light
    return Color(
      red: Double(n >> 16) / 255, green: Double(n >> 8 & 255) / 255, blue: Double(n & 255) / 255)
  }
  var body: some View {
    VStack(alignment: .leading, spacing: 10) {
      HStack(spacing: 6) {
        Image(systemName: "scalemass").foregroundStyle(color(0xA62757, 0xF2C1D3))
        Text("Hisaab Kitaab").font(.subheadline.weight(.semibold))
      }
      if summary {
        HStack {
          VStack(alignment: .leading, spacing: 3) {
            Text("Combined balance").font(.caption).foregroundStyle(.secondary)
            Text(entry.balance ?? "••••").font(.title.bold()).lineLimit(1).minimumScaleFactor(0.45)
              .privacySensitive()
            Text(entry.details).font(.caption).foregroundStyle(.secondary).lineLimit(2)
              .privacySensitive()
          }.frame(maxWidth: .infinity, alignment: .leading)
          action("expense", "Expense", "plus")
        }
      } else {
        HStack(spacing: 8) {
          action("expense", "Expense", "arrow.up.right")
          action("income", "Receive", "arrow.down.left")
          action("transfer", "Transfer", "arrow.left.arrow.right")
        }
      }
    }.foregroundStyle(color(0x291719, 0xF7EDEE)).containerBackground(
      color(0xFFFFFF, 0x23191A), for: .widget
    )
    .widgetURL(
      URL(
        string: entry.balance == nil && summary ? "hisaabkitaab://settings" : "hisaabkitaab://home")
    )
  }
  func action(_ id: String, _ name: String, _ icon: String) -> some View {
    Link(destination: URL(string: "hisaabkitaab://" + id)!) {
      VStack(spacing: 5) {
        Image(systemName: icon).font(.headline)
        Text(name).font(.caption.bold()).lineLimit(1).minimumScaleFactor(0.68)
      }.foregroundStyle(color(0x3A1024, 0xFBE4EC)).padding(7).frame(
        maxWidth: summary ? 84 : .infinity, minHeight: 65
      )
      .background(color(0xF2D5DF, 0x5B3444), in: RoundedRectangle(cornerRadius: 15))
    }
  }
}
struct RoseWidget: Widget {
  let summary: Bool
  init() { summary = false }
  init(summary: Bool) { self.summary = summary }
  var body: some WidgetConfiguration {
    StaticConfiguration(kind: summary ? "RoseBalance" : "RoseActions", provider: Provider()) {
      entry in
      WidgetContent(summary: summary, entry: entry)
    }.configurationDisplayName(summary ? "Combined balance" : "Quick payment")
      .description(
        summary
          ? "Enable amounts in app settings. App lock and hidden amounts keep this widget private."
          : "Add an expense, receive money or make a transfer."
      )
      .supportedFamilies([.systemMedium])
  }
}
@main struct RoseWidgets: WidgetBundle {
  var body: some Widget {
    RoseWidget(summary: true)
    RoseWidget(summary: false)
  }
}
