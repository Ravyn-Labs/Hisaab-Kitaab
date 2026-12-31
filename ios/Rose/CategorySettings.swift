import SwiftUI

struct CategorySettings: View {
  @EnvironmentObject var s: Store
  @AppStorage("favorites") private var favorites = ""
  @State private var income = false
  @State private var search = ""
  @State private var show = false
  @State private var name = ""
  @State private var old: String?
  var favoritesList: [String] { favorites.components(separatedBy: "|").filter { !$0.isEmpty } }
  var body: some View {
    List {
      Picker("Type", selection: $income) {
        Text("Expenses").tag(false)
        Text("Income").tag(true)
      }.pickerStyle(.segmented)
      TextField("Search categories", text: $search)
      Button("Add a category", systemImage: "plus") {
        name = search
        old = nil
        show = true
      }
      ForEach([false, true], id: \.self) { archived in
        let choices = s.book.categoryList(income: income, archived: archived).filter {
          search.isEmpty || $0.localizedCaseInsensitiveContains(search)
        }
        if !choices.isEmpty {
          Section(archived ? "Archived" : "Categories") {
            ForEach(choices, id: \.self) { item in
              HStack {
                Label(item, systemImage: iconFor(item))
                Spacer()
                if archived {
                  Button("Restore") {
                    s.save { $0.archiveCategory(item, income: income, hidden: false) }
                  }
                } else if item != "Other" {
                  let starred = favoritesList.contains(item)
                  Button {
                    favorites =
                      (starred ? favoritesList.filter { $0 != item } : favoritesList + [item])
                      .joined(separator: "|")
                  } label: {
                    Image(systemName: starred ? "star.fill" : "star")
                  }.accessibilityLabel("Favourite " + item)
                  Menu {
                    Button("Rename") {
                      old = item
                      name = item
                      show = true
                    }
                    Button("Archive") {
                      s.save { $0.archiveCategory(item, income: income, hidden: true) }
                    }
                  } label: {
                    Image(systemName: "ellipsis").frame(width: 42, height: 36)
                  }.accessibilityLabel("Edit " + item)
                }
              }.buttonStyle(.borderless)
            }
          }
        }
      }
      Text(
        "Archived categories stay on previous payments. Rename a category to update it on payments, rules and budgets."
      ).font(.footnote)
    }.rosePage("Categories")
      .alert(old == nil ? "New category" : "Rename category", isPresented: $show) {
        TextField("Category name", text: $name)
        Button("Cancel", role: .cancel) {}
        Button("Save") {
          if s.save({ try $0.saveCategory(name, old: old, income: income) }) {
            if let old {
              favorites = favoritesList.map {
                $0 == old ? name.trimmingCharacters(in: .whitespacesAndNewlines) : $0
              }.joined(separator: "|")
            }
            search = ""
          }
        }
      }
  }
}
