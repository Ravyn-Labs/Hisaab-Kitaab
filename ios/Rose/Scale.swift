import SwiftUI

extension Store {
  func scaleInput(kind: Kind? = nil, amount: Money = 0, editing: UUID? = nil) -> ScaleInput {
    let draft = kind.map {
      ScaleInput.Weight(
        id: editing?.uuidString ?? "draft", received: $0 == .income ? amount : 0,
        spent: $0 == .expense ? amount : 0)
    }
    return ScaleInput(
      month: month,
      weights: current.map { .init(id: $0.id.uuidString, received: $0.received, spent: $0.spent) },
      draft: draft, hidden: hide)
  }
}
struct Scale: View {
  @EnvironmentObject private var s: Store
  @Environment(\.accessibilityReduceMotion) var reduce
  var input: ScaleInput
  var selected: Int?
  var choose: ((Int) -> Void)?
  @State private var model = Tarazu()
  @State private var width: CGFloat = 360
  @ScaledMetric var tagHeight: CGFloat = 65
  func pivot(_ side: Int) -> CGPoint {
    let arm = side == 0 ? -110.0 : 110.0
    let a = model.angle * .pi / 180
    return CGPoint(x: 180 + arm * cos(a), y: 58 + arm * sin(a))
  }
  func bottom(_ side: Int) -> CGPoint {
    let a = model.swing[side] * .pi / 180
    return CGPoint(x: pivot(side).x - 114 * sin(a), y: pivot(side).y + 114 * cos(a))
  }
  var body: some View {
    let k = width / 360
    ZStack(alignment: .topLeading) {
      Canvas { ctx, size in
        ctx.scaleBy(x: k, y: k)
        draw(&ctx, depth: size.height / k)
      }.accessibilityHidden(true)
      ForEach(0..<2, id: \.self) { i in
        let c = bottom(i)
        let amount = input.total(i)
        Button {
          choose?(i)
        } label: {
          VStack(alignment: .leading, spacing: 0) {
            HStack {
              Text(i == 0 ? "Received" : "Spent").font(.anek(14))
              Spacer()
              if choose != nil {
                Image(systemName: "chevron.down").font(.system(size: 12, weight: .semibold))
                  .rotationEffect(.degrees(selected == i ? 180 : 0)).animation(
                    .easeOut(duration: 0.22), value: selected)
              }
            }
            Text(s.money(amount)).font(.anek(20, "SemiBold")).lineLimit(1).minimumScaleFactor(0.35)
              .contentTransition(.numericText())
          }.padding(.leading, 12).padding(.trailing, 7).frame(
            width: 140 * k - 12, height: tagHeight - 11, alignment: .leading
          )
          .foregroundStyle(i == 0 ? Color.pair(0xFFFFFF, 0x06292B) : Color.pair(0xFFFFFF, 0x3B0A1B))
          .background(i == 0 ? Color.jade : .berry, in: RoundedRectangle(cornerRadius: 9))
          .padding(.top, 11).overlay(alignment: .top) {
            ZStack(alignment: .top) {
              Path { p in
                p.move(to: .init(x: 15, y: 0))
                p.addLine(to: CGPoint(x: 0, y: 12))
                p.addLine(to: CGPoint(x: 30, y: 12))
                p.closeSubpath()
              }.fill(i == 0 ? Color.jade : .berry).frame(width: 30, height: 12)
              Circle().fill(Color.air).frame(width: 7, height: 7).padding(.top, 7)
            }
          }
        }.buttonStyle(.plain).copyFigure(amount, hidden: s.hide)
          .position(x: c.x * k, y: (c.y + 6) * k + tagHeight / 2)
        if choose != nil {
          Color.clear.frame(width: 119 * k, height: 111 * k).contentShape(Rectangle()).position(
            x: pivot(i).x * k, y: (pivot(i).y + 60) * k
          ).onTapGesture { choose?(i) }.accessibilityHidden(true)
        }
      }
    }.frame(height: 202 * k + tagHeight + 10)
      .onGeometryChange(for: CGFloat.self) {
        $0.size.width
      } action: {
        width = $0
      }
      .frame(maxWidth: 440)
      .task(id: input) {
        model.load(input)
        if reduce || input.hidden {
          model.settle()
          return
        }
        var last = ProcessInfo.processInfo.systemUptime
        while !Task.isCancelled {
          do { try await Task.sleep(for: .milliseconds(16)) } catch { return }
          let now = ProcessInfo.processInfo.systemUptime
          if !model.step(now - last) {
            model.settle()
            break
          }
          last = now
        }
      }
  }
  func draw(_ g: inout GraphicsContext, depth: Double) {
    let ink = GraphicsContext.Shading.color(.iron)
    var arc = Path()
    arc.addArc(
      center: .init(x: 180, y: 58), radius: 44, startAngle: .degrees(227), endAngle: .degrees(313),
      clockwise: false)
    g.stroke(arc, with: .color(.thread), lineWidth: 2)
    g.fill(
      Path(roundedRect: CGRect(x: 178.5, y: 9, width: 3, height: 10), cornerRadius: 1.5), with: ink)
    var post = Path()
    post.addLines([
      .init(x: 176, y: 58), .init(x: 184, y: 58), .init(x: 188, y: depth - 8),
      .init(x: 172, y: depth - 8),
    ])
    post.closeSubpath()
    post.move(to: .init(x: 132, y: depth))
    post.addCurve(
      to: .init(x: 180, y: depth - 12), control1: .init(x: 132, y: depth - 8),
      control2: .init(x: 158, y: depth - 12))
    post.addCurve(
      to: .init(x: 228, y: depth), control1: .init(x: 202, y: depth - 12),
      control2: .init(x: 228, y: depth - 8))
    g.fill(post, with: ink)
    for i in 0...1 {
      let c = bottom(i)
      g.fill(Path(CGRect(x: c.x - 0.9, y: c.y - 4, width: 1.8, height: 13)), with: ink)
      var pan = g
      pan.translateBy(x: pivot(i).x, y: pivot(i).y)
      pan.rotate(by: .degrees(model.swing[i]))
      for x in [-51.0, 0, 51] {
        var line = Path()
        line.move(to: .zero)
        line.addLine(to: CGPoint(x: x, y: 97))
        pan.stroke(line, with: .color(.thread), lineWidth: 1.6)
      }
      var y = 96.0
      for (index, l) in model.piles[i].enumerated() {
        let gap = l.height > 5 ? 1.5 : 0.7
        let top = y - l.height - l.lift
        if !l.leaving { y -= l.height }
        let h = l.height - gap
        if h <= 0 || input.hidden { continue }
        let path = Path(
          roundedRect: CGRect(x: -41, y: top + gap, width: 82, height: h),
          cornerRadius: min(5, h / 2))
        let tint: Color =
          i == 0 ? (index % 2 == 0 ? .jade : .sea) : (index % 2 == 0 ? .berry : .cherry)
        if l.ghost {
          pan.fill(path, with: .color(.air))
          pan.stroke(path, with: .color(tint), style: StrokeStyle(lineWidth: 1.6, dash: [4, 3]))
        } else {
          pan.fill(
            path,
            with: .color(tint.opacity(l.alpha * (selected == nil || selected == i ? 1 : 0.38))))
        }
      }
      var bowl = Path()
      bowl.move(to: .init(x: -49, y: 99))
      bowl.addCurve(
        to: .init(x: 49, y: 99), control1: .init(x: -38, y: 119), control2: .init(x: 38, y: 119))
      pan.fill(bowl, with: ink)
      pan.fill(
        Path(roundedRect: CGRect(x: -56, y: 96, width: 112, height: 5), cornerRadius: 2.5),
        with: ink)
      pan.stroke(
        Path(ellipseIn: CGRect(x: -5, y: -5, width: 10, height: 10)), with: ink, lineWidth: 3)
    }
    g.translateBy(x: 180, y: 58)
    g.rotate(by: .degrees(model.angle))
    var beam = Path()
    beam.addLines([.init(x: -2.4, y: -6), .init(x: 0, y: -36), .init(x: 2.4, y: -6)])
    beam.closeSubpath()
    beam.move(to: .init(x: -113, y: -2.5))
    beam.addLine(to: .init(x: -14, y: -7))
    beam.addQuadCurve(to: .init(x: 14, y: -7), control: .init(x: 0, y: -13))
    beam.addLine(to: .init(x: 113, y: -2.5))
    beam.addLine(to: .init(x: 113, y: 2.5))
    beam.addLine(to: .init(x: 14, y: 6))
    beam.addQuadCurve(to: .init(x: -14, y: 6), control: .init(x: 0, y: 10))
    beam.addLine(to: .init(x: -113, y: 2.5))
    g.fill(beam, with: ink)
    for x in [-110.0, 110] {
      g.fill(Path(ellipseIn: .init(x: x - 5.5, y: -5.5, width: 11, height: 11)), with: ink)
    }
    g.fill(Path(ellipseIn: .init(x: -4.5, y: -4.5, width: 9, height: 9)), with: .color(.air))
  }
}
