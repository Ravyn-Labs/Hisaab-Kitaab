import UIKit
import UniformTypeIdentifiers

final class ShareController: UIViewController {
  let label = UILabel()
  let save = UIButton(type: .system)
  var item: AlertItem?
  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .systemBackground
    let cancel = UIButton(type: .system)
    cancel.setTitle("Cancel", for: .normal)
    cancel.addTarget(self, action: #selector(closeShare), for: .touchUpInside)
    save.setTitle("Add to Review", for: .normal)
    save.addTarget(self, action: #selector(submit), for: .touchUpInside)
    save.isEnabled = false
    label.numberOfLines = 0
    label.textAlignment = .center
    label.font = .preferredFont(forTextStyle: .headline)
    label.text = "Checking payment…"
    let stack = UIStackView(arrangedSubviews: [label, save, cancel])
    stack.translatesAutoresizingMaskIntoConstraints = false
    stack.axis = .vertical
    stack.spacing = 20
    stack.tintColor = UIColor(red: 0.65, green: 0.15, blue: 0.34, alpha: 1)
    view.addSubview(stack)
    NSLayoutConstraint.activate([
      stack.centerYAnchor.constraint(equalTo: view.centerYAnchor),
      stack.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 24),
      stack.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -24),
    ])
    guard
      let provider = (extensionContext?.inputItems as? [NSExtensionItem])?.flatMap({
        $0.attachments ?? []
      }).first(where: { $0.canLoadObject(ofClass: NSString.self) })
    else {
      label.text = "Select a bank message to share."
      return
    }
    provider.loadObject(ofClass: NSString.self) { [weak self] object, _ in
      let alert = (object as? String).flatMap { AlertItem($0) }
      DispatchQueue.main.async {
        self?.item = alert
        self?.label.text =
          alert == nil
          ? "Couldn’t identify a payment." : "Send this payment to Hisaab Kitaab for review?"
        self?.save.isEnabled = alert != nil
      }
    }
  }
  @objc func submit() {
    guard let item else { return }
    do {
      try SharedQueue.queue(item)
      closeShare()
    } catch { label.text = "Can’t save this alert. Unlock your iPhone and try again." }
  }
  @objc func closeShare() { extensionContext?.completeRequest(returningItems: nil) }
}
