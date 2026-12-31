import UIKit

/// Keep the export independent of device font scaling, appearance and repayment status.
/// Only include the title, date, total and original shares.
@MainActor enum SplitImage {
  static func render(_ bill: Entry) throws -> Data {
    guard bill.kind == .split else { throw Problem.invalid }
    let shares = bill.shares.sorted {
      $0.key.localizedCaseInsensitiveCompare($1.key) == .orderedAscending
    }
    let rows = max(2, shares.count + 1)
    let columns = min(8, (rows + 24) / 25)
    let perColumn = (rows + columns - 1) / columns
    guard perColumn <= 35 else { throw Problem.invalid }
    let w = CGFloat(960 + (columns - 1) * 590)
    let h = CGFloat(498 + perColumn * 68)
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    format.opaque = true
    let size = CGSize(width: w, height: h)
    return UIGraphicsImageRenderer(size: size, format: format).pngData { ctx in
      func color(_ rgb: Int) -> UIColor {
        UIColor(
          red: CGFloat(rgb >> 16) / 255, green: CGFloat((rgb >> 8) & 255) / 255,
          blue: CGFloat(rgb & 255) / 255, alpha: 1)
      }
      let ink = color(0x352027)
      let soft = color(0x69505B)
      let accent = color(0x963F5A)
      let brand = color(0x75233F)
      let paper = color(0xFAF1F4)
      func fill(
        _ x: CGFloat, _ y: CGFloat, _ width: CGFloat, _ height: CGFloat, _ r: CGFloat,
        _ tint: UIColor
      ) {
        tint.setFill()
        UIBezierPath(roundedRect: CGRect(x: x, y: y, width: width, height: height), cornerRadius: r)
          .fill()
      }
      func label(
        _ raw: String, _ x: CGFloat, _ y: CGFloat, _ pt: CGFloat, _ tint: UIColor,
        _ bold: Bool = false, _ width: CGFloat? = nil, _ right: Bool = false
      ) {
        let text = raw.components(separatedBy: .newlines).joined(separator: " ") as NSString
        let maxWidth = width ?? (w - 128)
        let style = NSMutableParagraphStyle()
        style.lineBreakMode = .byTruncatingTail
        style.alignment = right ? .right : .left
        var font = UIFont.systemFont(ofSize: pt, weight: bold ? .bold : .regular)
        let measured = text.size(withAttributes: [.font: font]).width
        if right && measured > maxWidth { font = font.withSize(pt * maxWidth / (measured + 1)) }
        text.draw(
          in: CGRect(
            x: right ? x - maxWidth : x, y: y - font.ascender, width: maxWidth,
            height: font.lineHeight + 3),
          withAttributes: [.font: font, .foregroundColor: tint, .paragraphStyle: style])
      }
      fill(0, 0, w, h, 0, paper)
      fill(26, 26, w - 52, h - 52, 34, .white)
      fill(26, 26, w - 52, 128, 34, brand)
      fill(26, 94, w - 52, 60, 0, brand)
      ctx.cgContext.saveGState()
      let logo = CGRect(x: 62, y: 52, width: 77, height: 77)
      UIBezierPath(roundedRect: logo, cornerRadius: 18).addClip()
      UIImage(named: "Logo")?.draw(in: logo)
      ctx.cgContext.restoreGState()
      label("Hisaab Kitaab", 159, 100, 33, .white, true)
      label("SPLIT BILL", w - 64, 99, 25, color(0xF7CDD1), true, 260, true)
      label(bill.title.isEmpty ? "Shared payment" : bill.title, 64, 226, 48, ink, true)
      label(bill.date.formatted(date: .abbreviated, time: .omitted), 64, 267, 27, soft)
      fill(64, 296, w - 128, 93, 19, paper)
      label("Total paid", 90, 354, 29, soft)
      label("Rs. " + digits(bill.value), w - 90, 356, 43, brand, true, w - 338, true)
      label("Share breakdown", 64, 447, 24, soft, true)
      let width = (w - 128) / CGFloat(columns)
      let amounts =
        [("Your share", bill.value - bill.shares.values.reduce(0, +))]
        + shares.map { ($0.key, $0.value) }
      for (i, row) in amounts.enumerated() {
        let x = 64 + width * CGFloat(i / perColumn)
        let y = CGFloat(491 + 68 * (i % perColumn))
        label(row.0, x, y, 31, ink, i == 0, width - 250)
        label("Rs. " + digits(row.1), x + width - 12, y, 31, accent, true, 225, true)
        fill(x, y + 17, width - 12, 2, 0, color(0xF0E0E6))
      }
      if shares.isEmpty { label("No other shares assigned yet", 64, 557, 25, soft) }
    }
  }
}
