import Foundation

// Same units, timing and layer order as domain/scale/Tarazu.kt in Rose 0.7.7.
struct ScaleInput: Equatable {
  struct Weight: Equatable {
    var id: String
    var received: Money
    var spent: Money
    func value(_ side: Int) -> Money { side == 0 ? received : spent }
  }
  var month: Date
  var weights: [Weight]
  var draft: Weight?
  var hidden: Bool
  func total(_ side: Int) -> Money {
    weights.reduce(0) { $0 + ($1.id == draft?.id ? 0 : $1.value(side)) } + (draft?.value(side) ?? 0)
  }
}

struct Tarazu {
  struct Layer {
    var key: String
    var height = 0.0
    var target = 0.0
    var lift = 0.0
    var fall = 0.0
    var alpha = 1.0
    var ghost = false
    var leaving = false
  }
  var angle = 0.0
  var goal = 0.0
  var velocity = 0.0
  var swing = [0.0, 0.0]
  var swingSpeed = [0.0, 0.0]
  var piles = [[Layer](), [Layer]()]
  private var month: Date?
  private var seen = Set<String>()
  private var fresh = [String]()
  mutating func load(_ input: ScaleInput) {
    let first = month != input.month
    if first || input.hidden {
      piles = [[], []]
      fresh = []
      seen = []
      month = input.month
    }
    let all = input.weights
    let ids = Set(all.map(\.id))
    let arrived = first ? [] : all.filter { !seen.contains($0.id) }
    fresh.removeAll { !ids.contains($0) }
    fresh += arrived.map(\.id)
    seen = ids
    if input.hidden {
      goal = 0
      settle()
      return
    }
    let totals = [max(0, input.total(0)), max(0, input.total(1))]
    let heavier = max(totals[0], totals[1])
    goal = heavier == 0 ? 0 : 12.5 * tanh(1.7 * Double(totals[1] - totals[0]) / Double(heavier))
    var shown = all.filter { $0.id != input.draft?.id }
    if let d = input.draft { shown.append(d) }
    for i in 0...1 {
      let sign = i == 0 ? -1.0 : 1.0
      let mine = shown.filter { $0.value(i) > 0 }
      let sum = mine.reduce(0) { $0 + $1.value(i) }
      let unit =
        sum == 0 ? 0 : 66.0 / Double(max(heavier, 2_000_000)) * Double(totals[i]) / Double(sum)
      let ghost = input.draft?.id
      let new = arrived.filter { $0.value(i) > 0 }
      if new.count == 1 && ghost == nil,
        let j = piles[i].firstIndex(where: { $0.ghost && !$0.leaving })
      {
        piles[i][j] = Layer(key: new[0].id, height: piles[i][j].height)
        velocity += sign * min(40, 14 + Double(new[0].value(i)) * 0.000006)
      }
      let own = mine.filter { fresh.contains($0.id) || $0.id == ghost }
      let usual = mine.filter { !fresh.contains($0.id) && $0.id != ghost }.sorted {
        $0.value(i) > $1.value(i)
      }
      let tiny = usual.filter { Double($0.value(i)) * unit < 2.2 }
      var want: [(String, Double)] = usual.dropLast(tiny.count).map {
        ($0.id, Double($0.value(i)) * unit)
      }
      if !tiny.isEmpty {
        want.append(
          (
            tiny.count == 1 ? tiny[0].id : "rest",
            Double(tiny.reduce(0) { $0 + $1.value(i) }) * unit
          ))
      }
      func order(_ key: String) -> Int { key == ghost ? .max : fresh.firstIndex(of: key) ?? -1 }
      for w in own.sorted(by: { order($0.id) < order($1.id) }) {
        want.append((w.id, max(2, Double(w.value(i)) * unit)))
      }
      let old = piles[i]
      piles[i] = want.map { key, h in
        let drop = new.contains { $0.id == key }
        var layer =
          old.first { $0.key == key && !$0.leaving }
          ?? Layer(key: key, height: drop ? h : 0, lift: drop ? 74 : 0, alpha: drop ? 0 : 1)
        layer.target = h
        layer.ghost = key == ghost
        return layer
      }
      for var layer in old where layer.leaving || !want.contains(where: { $0.0 == layer.key }) {
        layer.leaving = true
        layer.target = layer.height
        piles[i].append(layer)
      }
    }
  }
  mutating func settle() {
    angle = goal
    velocity = 0
    swing = [0, 0]
    swingSpeed = [0, 0]
    for i in 0...1 {
      piles[i].removeAll { $0.leaving }
      for j in piles[i].indices {
        var l = piles[i][j]
        l.height = l.target
        l.lift = 0
        l.fall = 0
        l.alpha = 1
        piles[i][j] = l
      }
    }
  }
  mutating func step(_ seconds: Double) -> Bool {
    var time = min(0.05, seconds)
    var busy = false
    while time > 0 {
      let dt = min(time, 1.0 / 120)
      time -= dt
      let pull = -62 * (angle - goal) - 6.2 * velocity
      velocity += pull * dt
      angle += velocity * dt
      busy = abs(velocity) > 0.02 || abs(angle - goal) > 0.01
      for i in 0...1 {
        let sign = i == 0 ? -1.0 : 1.0
        swingSpeed[i] += (-78 * swing[i] - 5 * swingSpeed[i] - sign * pull * 0.16) * dt
        swing[i] += swingSpeed[i] * dt
        if abs(swingSpeed[i]) > 0.02 || abs(swing[i]) > 0.02 { busy = true }
        for j in piles[i].indices {
          var l = piles[i][j]
          if l.leaving {
            l.lift += 260 * dt
            l.alpha -= 5 * dt
            busy = true
          } else {
            if l.alpha < 1 {
              l.alpha = min(1, l.alpha + 7 * dt)
              busy = true
            }
            l.height += (l.target - l.height) * min(1, 14 * dt)
            if abs(l.target - l.height) > 0.05 { busy = true } else { l.height = l.target }
            if l.lift > 0 {
              l.fall += 1500 * dt
              l.lift -= l.fall * dt
              busy = true
              if l.lift <= 0 {
                l.lift = 0
                l.fall = 0
                velocity += sign * min(46, 16 + l.height * 1.1)
              }
            }
          }
          piles[i][j] = l
        }
        piles[i].removeAll { $0.leaving && $0.alpha <= 0 }
      }
    }
    return busy
  }
}
