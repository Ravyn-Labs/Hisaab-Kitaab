import SwiftUI

extension Color {
  static func pair(_ light: Int, _ dark: Int) -> Color {
    Color(
      uiColor: UIColor { traits in
        let n = traits.userInterfaceStyle == .dark ? dark : light
        return UIColor(
          red: CGFloat(n >> 16) / 255, green: CGFloat(n >> 8 & 255) / 255,
          blue: CGFloat(n & 255) / 255, alpha: 1)
      })
  }
  static let paper = pair(0xF8F2F2, 0x130C0D)
  static let rose = pair(0xA62757, 0xF2C1D3)
  static let wine = pair(0x682943, 0x5A2440)
  static let ink = pair(0x291719, 0xF7EDEE)
  static let iron = pair(0x291719, 0xEDD8DA)
  static let soft = pair(0x685657, 0xC2AFB0)
  static let thread = pair(0x85696C, 0x866D6F)
  static let tile = pair(0xF2E8E9, 0x382B2C)
  static let pad = pair(0xFDEEF0, 0x3A232A)
  static let key = pair(0xFFFFFF, 0x4B3038)
  static let card = pair(0xFFFFFF, 0x23191A)
  static let air = pair(0xF7CDD1, 0x371C21)
  static let sign = pair(0xA62757, 0x8D2450)
  static let stripe = pair(0xFFFFFF, 0xF0D3DA)
  static let jade = pair(0x04585C, 0x7CCED2)
  static let sea = pair(0x196D71, 0x9EDEE2)
  static let berry = pair(0xB22F5E, 0xF487A2)
  static let cherry = pair(0xC9496E, 0xFBA4B6)
  static let mintTile = pair(0xD3EEEF, 0x193C3D)
  static let pinkTile = pair(0xFDDDE2, 0x4F2731)
}
extension Font {
  static func anek(_ size: CGFloat, _ weight: String = "Regular") -> Font {
    .custom("AnekLatin-" + weight, size: size, relativeTo: .body)
  }
}
struct Awning: View {
  var height: CGFloat = 34
  var body: some View {
    Canvas { ctx, size in
      let n = Int((size.width / 80).rounded()) * 2 + 1
      let width = size.width / CGFloat(n)
      let r = min(height * 0.42, width * 0.5)
      for shift in [3.0, 0.0] {
        for i in 0..<n {
          let rect = CGRect(x: width * CGFloat(i), y: 0, width: width + 0.5, height: height + shift)
          let flap = UnevenRoundedRectangle(
            bottomLeadingRadius: r, bottomTrailingRadius: r, style: .circular
          ).path(in: rect)
          ctx.fill(
            flap, with: .color(shift > 0 ? .black.opacity(0.13) : (i % 2 == 0 ? .sign : .stripe)))
        }
      }
    }.frame(height: height + 3).accessibilityHidden(true)
  }
}
struct ShopHeader<T: View>: View {
  let title: String
  @ViewBuilder var actions: () -> T
  var body: some View {
    VStack(spacing: 0) {
      HStack {
        Text(title).font(.anek(24, "SemiBold"))
        Spacer()
        actions()
      }.foregroundStyle(.white)
        .padding(.horizontal, 18).frame(minHeight: 52).background(
          Color.sign.ignoresSafeArea(edges: .top))
      Awning(height: 19)
    }
  }
}
extension View {
  func shopCard() -> some View {
    self.background(Color.card, in: RoundedRectangle(cornerRadius: 18))
  }
  func copyFigure(_ amount: Money, hidden: Bool) -> some View {
    contextMenu {
      if !hidden {
        Button("Copy amount", systemImage: "doc.on.doc") {
          UIPasteboard.general.setItems(
            [
              [
                "public.utf8-plain-text": digits(amount).replacingOccurrences(of: ",", with: "")
                  .replacingOccurrences(of: "−", with: "-")
              ]
            ], options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(60)])
        }
      }
    }
  }
}
func iconFor(_ category: String) -> String {
  switch category {
  case "Restaurant", "Food & Dining": return "fork.knife"
  case "Groceries": return "cart"
  case "Coffee & Snacks": return "cup.and.saucer"
  case "Fuel": return "fuelpump"
  case "Transportation", "Ride", "Parking & Toll", "Maintenance": return "car"
  case "Education": return "graduationcap"
  case "Healthcare": return "cross.case"
  case "Housing": return "house"
  case "Entertainment": return "play.rectangle"
  case "Subscriptions": return "repeat"
  case "Bills & Utilities", "Fees": return "doc.text"
  case "Phone & Internet": return "wifi"
  case "Gifts", "Family gift": return "gift"
  case "Salary", "Freelance": return "briefcase"
  case "Travel": return "airplane"
  case "Shopping": return "bag"
  default: return "square.grid.2x2"
  }
}
struct Mark: View {
  let name: String
  var size: CGFloat = 42
  var body: some View {
    Group {
      if ["cash", "cash in hand"].contains(name.lowercased()) {
        Image(systemName: "banknote")
      } else if name.isEmpty {
        Image(systemName: "wallet.bifold")
      } else {
        let initials = name.split(separator: " ").prefix(2).compactMap(\.first)
        Text(
          ["JazzCash": "JC", "Easypaisa": "EP", "SadaPay": "SP", "NayaPay": "NP"][name]
            ?? (initials.count == 1 ? String(name.prefix(2)) : String(initials)).uppercased()
        ).font(
          .anek(size * 0.42, "Bold"))
      }
    }.frame(width: size, height: size).foregroundStyle(Color.ink).background(
      Color.tile, in: RoundedRectangle(cornerRadius: size * 0.29))
  }
}
extension View {
  func rosePage(_ title: String) -> some View {
    self.navigationTitle(title).navigationBarTitleDisplayMode(.inline)
      .toolbarBackground(Color.sign, for: .navigationBar).toolbarBackground(
        .visible, for: .navigationBar
      )
      .toolbarColorScheme(.dark, for: .navigationBar)
      .safeAreaInset(edge: .top, spacing: 0) { Awning(height: 14) }
      .scrollContentBackground(.hidden).background(Color.paper)
  }
}
