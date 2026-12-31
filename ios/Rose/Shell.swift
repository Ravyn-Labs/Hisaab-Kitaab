import SwiftUI

struct RoseShell: View {
  @EnvironmentObject var s: Store
  @State private var tab = 0
  @State private var menu = false
  @State private var quick: Entry?
  @State private var padTop: CGFloat = 0
  @State private var undo: Entry?
  @State private var advanced: Entry?
  @Namespace private var slide
  @Environment(\.accessibilityReduceMotion) var reduce
  var body: some View {
    NavigationStack {
      ZStack(alignment: .bottom) {
        Color.paper.ignoresSafeArea()
        Group {
          switch tab {
          case 0: Home(draft: quick, padTop: padTop)
          case 1: Activity()
          case 3: Wallets()
          default: Insights()
          }
        }.id(tab).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
          .safeAreaPadding(.bottom, tab == 0 ? 0 : 82)
          .allowsHitTesting(quick == nil)
        VStack(spacing: 8) {
          if let entry = undo {
            HStack {
              Text("Saved · " + s.money(entry.value))
              Spacer()
              Button("Undo") {
                if s.save({ try $0.reverse(entry) }) { undo = nil }
              }.bold()
            }.font(.anek(16)).padding(12).foregroundStyle(Color.card).background(
              Color.ink, in: RoundedRectangle(cornerRadius: 16)
            )
            .task(id: entry.id) {
              do {
                try await Task.sleep(for: .seconds(5))
                undo = nil
              } catch {}
            }
          }
          if let draft = quick {
            Pad(
              draft: Binding(get: { quick ?? draft }, set: { quick = $0 }), close: { quick = nil },
              details: { advanced = quick }
            ) { entry, again in
              if s.save({ try $0.post(entry) }) {
                undo = entry
                quick =
                  again
                  ? Entry(
                    kind: entry.kind, wallet: entry.wallet, value: 0, title: "",
                    category: entry.category) : nil
                if !again {
                  if !Calendar.current.isDate(
                    s.month, equalTo: s.periodMonth(entry.date), toGranularity: .month)
                  {
                    s.month = s.periodMonth(entry.date)
                  }
                }
                return true
              }
              return false
            }.onGeometryChange(for: CGFloat.self) {
              $0.frame(in: .global).minY
            } action: {
              padTop = $0
            }.transition(.move(edge: .bottom).combined(with: .opacity))
          } else {
            bar.transition(.scale(scale: 0.86, anchor: .bottom).combined(with: .opacity))
          }
        }.frame(maxWidth: 440).padding(.horizontal, quick == nil ? 16 : 10).padding(.bottom, 8)
      }.foregroundStyle(Color.ink)
        .animation(reduce ? nil : .spring(duration: 0.36, bounce: 0.14), value: quick != nil)
        .animation(reduce ? nil : .snappy, value: undo?.id)
        .sensoryFeedback(.selection, trigger: tab).sensoryFeedback(.success, trigger: undo?.id) {
          _, id in id != nil
        }
        .toolbar(.hidden, for: .navigationBar)
    }
    .sheet(isPresented: $menu) {
      AddMenu { kind in
        menu = false
        tab = 0
        undo = nil
        s.month = s.periodMonth(Date())
        guard
          let first = s.book.availableAccounts.first(where: { $0.kind != "Broker" })
            ?? s.book.wallets.first
        else { return }
        let last = s.book.active.first { $0.kind == kind }
        let w = s.book.availableAccounts.first { $0.id == last?.wallet } ?? first
        quick = Entry(kind: kind, wallet: w.id, value: 0, title: "")
      }.presentationDetents([.height(510), .large]).presentationDragIndicator(.visible)
    }
    .sheet(item: $advanced) { p in
      NavigationStack {
        Editor(
          kind: p.kind, preset: p,
          done: {
            quick = nil
            advanced = nil
          }
        ).toolbar { Button("Back") { advanced = nil } }
      }
    }
  }
  var bar: some View {
    HStack(spacing: 0) {
      ForEach(0..<5) { i in
        let name = ["Home", "Activity", "Add", "Wallets", "Insights"][i]
        Button {
          if i == 2 { menu = true } else { tab = i }
        } label: {
          if i == 2 {
            Image(systemName: "plus").font(.system(size: 25, weight: .semibold)).foregroundStyle(
              Color.sign
            ).frame(width: 58, height: 58).background(.white, in: Circle()).frame(
              maxWidth: .infinity)
          } else {
            VStack(spacing: 3) {
              Image(
                systemName: [
                  "house", "list.bullet.rectangle", "plus", "wallet.bifold", "chart.pie",
                ][i] + (tab == i ? ".fill" : "")
              ).font(.system(size: 21, weight: .medium)).foregroundStyle(
                tab == i ? Color.sign : .white
              ).frame(width: 50, height: 32)
                .background {
                  if tab == i {
                    RoundedRectangle(cornerRadius: 13).fill(.white).matchedGeometryEffect(
                      id: "tab", in: slide)
                  }
                }
              Text(name).font(.anek(13, "Medium")).lineLimit(1).minimumScaleFactor(0.75)
                .foregroundStyle(.white)
            }.frame(maxWidth: .infinity)
          }
        }.buttonStyle(.plain).accessibilityLabel(name).accessibilityAddTraits(
          tab == i ? .isSelected : [])
      }
    }.padding(.horizontal, 6).frame(height: 68).background(
      Color.wine, in: RoundedRectangle(cornerRadius: 24)
    ).shadow(color: Color.wine.opacity(0.26), radius: 7, y: 4).animation(
      reduce ? nil : .snappy(duration: 0.28), value: tab)
  }
}
struct AddMenu: View {
  @EnvironmentObject var s: Store
  @Environment(\.dismiss) var dismiss
  var quick: (Kind) -> Void
  @State var lending = false
  @State var selected: Kind?
  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(spacing: 6) {
          HStack {
            if lending {
              Button {
                lending = false
              } label: {
                Image(systemName: "chevron.left").frame(width: 36, height: 48)
              }
            }
            Text(lending ? "Lend or borrow" : "Add").font(.anek(24, "SemiBold"))
            Spacer()
            Button {
              dismiss()
            } label: {
              Image(systemName: "xmark").frame(width: 44, height: 44).background(
                Color.tile, in: Circle())
            }.accessibilityLabel("Close")
          }
          if lending {
            line("I lent money", "Someone owes me", "arrow.up.right") { selected = .lend }
            line("I borrowed money", "I owe someone", "arrow.down.left") { selected = .borrow }
            line("Someone paid for me", "Record an expense and what you owe", "person.2") {
              selected = .otherPaid
            }
          } else {
            HStack(spacing: 10) {
              ForEach([Kind.expense, .income]) { k in
                Button {
                  quick(k)
                } label: {
                  VStack(alignment: .leading, spacing: 28) {
                    Image(systemName: k.symbol).font(.system(size: 26, weight: .semibold))
                    Text(k.rawValue).font(.anek(23, "SemiBold"))
                  }.padding(16).frame(maxWidth: .infinity, minHeight: 120, alignment: .leading)
                    .foregroundStyle(k.incoming ? Color.jade : .berry).background(
                      k.incoming ? Color.mintTile : .pinkTile,
                      in: RoundedRectangle(cornerRadius: 16))
                }
              }
            }.padding(.vertical, 6)
            line("Transfer", "Move money or pay a card", "arrow.left.arrow.right") {
              selected = .transfer
            }
            line("Split bill", "Share an expense", "person.2") { selected = .split }
            line("Lend or borrow", "Track money you lend or borrow", "person.2.circle") {
              lending = true
            }
            line("Refund", "Get money back for a purchase", "arrow.uturn.left") {
              selected = .refund
            }
          }
        }.padding(20)
      }.background(Color.paper).buttonStyle(.plain).foregroundStyle(Color.ink)
        .animation(.snappy, value: lending)
        .navigationDestination(item: $selected) { k in
          if k == .refund {
            List {
              ForEach(s.book.active.filter { $0.kind == .expense && s.book.refundable($0) > 0 }) {
                e in
                NavigationLink {
                  Editor(kind: .refund, origin: e, done: { dismiss() })
                } label: {
                  LabeledContent(e.title, value: s.money(s.book.refundable(e)))
                }
              }
              if !s.book.active.contains(where: { $0.kind == .expense && s.book.refundable($0) > 0 }
              ) {
                Text("No refundable expenses yet.")
              }
            }.navigationTitle("Which expense?")
          } else {
            Editor(kind: k, done: { dismiss() })
          }
        }
    }.presentationDetents(selected == nil ? [.height(lending ? 342 : 510), .large] : [.large])
  }
  func line(_ title: String, _ hint: String, _ icon: String, _ action: @escaping () -> Void)
    -> some View
  {
    Button(action: action) {
      HStack(spacing: 14) {
        Image(systemName: icon).font(.title3).frame(width: 28)
        VStack(alignment: .leading, spacing: 2) {
          Text(title).font(.anek(17, "SemiBold"))
          Text(hint).font(.anek(14)).foregroundStyle(Color.soft)
        }
        Spacer()
        Image(systemName: "chevron.right").font(.footnote)
      }.frame(minHeight: 58).contentShape(Rectangle())
    }
    .overlay(alignment: .bottom) { Divider() }
  }
}
