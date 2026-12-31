import Foundation

enum SharedQueue {
  static func folder() throws -> URL {
    guard
      let container = FileManager.default.containerURL(
        forSecurityApplicationGroupIdentifier: "group.labs.ravyn.HisaabKitaab")
    else { throw CocoaError(.fileWriteNoPermission) }
    var folder = container.appending(path: "Review", directoryHint: .isDirectory)
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    var values = URLResourceValues()
    values.isExcludedFromBackup = true
    try folder.setResourceValues(values)
    return folder
  }
  static func queue(_ alert: AlertItem) throws {
    let file = try folder().appending(path: alert.id.uuidString + ".pending")
    try JSONEncoder().encode(alert).write(to: file, options: [.atomic, .completeFileProtection])
  }
}
