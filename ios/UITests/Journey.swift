import XCTest

final class Journey: XCTestCase {
  @MainActor func testCashExpensePersists() {
    let app = XCUIApplication()
    app.launchEnvironment["ROSE_UI_TEST"] = UUID().uuidString
    app.launch()
    continueAfterFailure = false
    XCTAssertTrue(app.buttons["Start with cash"].waitForExistence(timeout: 15))
    app.buttons["Start with cash"].tap()
    app.buttons["Add"].tap()
    app.buttons["Expense"].tap()
    let one = app.buttons["1"]
    XCTAssertTrue(one.waitForExistence(timeout: 6))
    for key in ["1", "2", "0", "0"] { app.buttons[key].tap() }
    XCTAssertTrue(app.staticTexts["Balance after saving"].exists)
    snapshot("Keypad", app)
    app.buttons["Add expense"].tap()
    XCTAssertTrue(app.staticTexts["Rs. −1,200"].waitForExistence(timeout: 8))
    app.terminate()
    app.launch()
    XCTAssertTrue(app.staticTexts["Rs. −1,200"].waitForExistence(timeout: 10))
  }
}

extension Journey {
  @MainActor func testMainScreens() {
    let app = XCUIApplication()
    app.launchEnvironment["ROSE_UI_TEST"] = UUID().uuidString
    app.launch()
    continueAfterFailure = false
    XCTAssertTrue(app.buttons["Start with cash"].waitForExistence(timeout: 15))
    app.buttons["Start with cash"].tap()
    for (tab, control) in [
      ("Activity", "Reversed transactions"), ("Wallets", "Add account"),
      ("Insights", "Download monthly report"), ("Home", "Review inbox"),
    ] {
      app.buttons[tab].tap()
      XCTAssertTrue(app.buttons[control].waitForExistence(timeout: 6), tab)
      let shot = XCTAttachment(screenshot: app.screenshot())
      shot.name = tab
      shot.lifetime = .keepAlways
      add(shot)
    }
    app.buttons["Review inbox"].tap()
    XCTAssertTrue(app.navigationBars["Review inbox"].waitForExistence(timeout: 6))
  }
}

extension Journey {
  @MainActor func snapshot(_ name: String, _ app: XCUIApplication) {
    let shot = XCTAttachment(screenshot: app.screenshot())
    shot.name = name
    shot.lifetime = .keepAlways
    add(shot)
  }
  @MainActor func testAccounts() {
    let app = XCUIApplication()
    app.launchEnvironment["ROSE_UI_TEST"] = UUID().uuidString
    app.launch()
    continueAfterFailure = false
    XCTAssertTrue(app.buttons["Set up accounts"].waitForExistence(timeout: 12))
    snapshot("Welcome", app)
    app.buttons["Set up accounts"].tap()
    app.buttons.matching(NSPredicate(format: "label CONTAINS 'Meezan Bank'")).firstMatch.tap()
    snapshot("Opening", app)
    app.buttons["Continue"].tap()
    XCTAssertTrue(app.buttons["Wallets"].waitForExistence(timeout: 8))
    app.buttons["Wallets"].tap()
    XCTAssertTrue(
      app.buttons.matching(NSPredicate(format: "label CONTAINS 'Meezan Bank'")).firstMatch
        .waitForExistence(timeout: 8))
  }
  @MainActor func testSplit() {
    let app = XCUIApplication()
    app.launchEnvironment["ROSE_UI_TEST"] = UUID().uuidString
    app.launch()
    continueAfterFailure = false
    XCTAssertTrue(app.buttons["Start with cash"].waitForExistence(timeout: 15))
    app.buttons["Start with cash"].tap()
    app.buttons["Add"].tap()
    let split = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Split bill'")).firstMatch
    XCTAssertTrue(split.waitForExistence(timeout: 6))
    split.tap()
    let price = app.textFields["Amount"]
    XCTAssertTrue(price.waitForExistence(timeout: 6))
    price.tap()
    price.typeText("1200")
    let name = app.textFields["Person’s name"]
    name.tap()
    name.typeText("Sara")
    app.buttons["Add person"].tap()
    snapshot("NewSplit", app)
    app.buttons["Save"].tap()
    XCTAssertTrue(app.staticTexts["Rs. −1,200"].waitForExistence(timeout: 8))
    app.buttons["Activity"].tap()
    let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Split bill'")).firstMatch
    XCTAssertTrue(row.waitForExistence(timeout: 6))
    row.tap()
    let make = app.buttons["Create split image"]
    XCTAssertTrue(make.waitForExistence(timeout: 6))
    make.tap()
    XCTAssertTrue(app.buttons["Save to Photos"].waitForExistence(timeout: 6))
    snapshot("SplitSummary", app)
  }
}

extension Journey {
  @MainActor func testIncomingBankSplit() {
    let app = XCUIApplication()
    app.launchEnvironment["ROSE_UI_TEST"] = UUID().uuidString
    app.launch()
    continueAfterFailure = false
    XCTAssertTrue(app.buttons["Start with cash"].waitForExistence(timeout: 15))
    app.buttons["Start with cash"].tap()
    app.buttons["Review inbox"].tap()
    let add = app.descendants(matching: .any).matching(
      NSPredicate(format: "label == 'Add a bank message'")
    ).firstMatch
    XCTAssertTrue(add.waitForExistence(timeout: 6))
    add.tap()
    let message = app.descendants(matching: .any)["review.message"].firstMatch
    XCTAssertTrue(message.waitForExistence(timeout: 6))
    message.tap()
    message.typeText("Mina sent you their Bill Split share of Rs. 425 for Lunch.")
    app.buttons["Add to Review"].tap()
    let received = app.buttons.matching(NSPredicate(format: "label CONTAINS '+Rs. 425'")).firstMatch
    XCTAssertTrue(received.waitForExistence(timeout: 6))
    received.tap()
    XCTAssertTrue(app.navigationBars["Review payment"].waitForExistence(timeout: 6))
    snapshot("BankReview", app)
    let save = app.buttons["Save"]
    XCTAssertTrue(save.isHittable)
    save.tap()
    XCTAssertTrue(app.staticTexts["All caught up"].waitForExistence(timeout: 6))
    app.terminate()
    app.launch()
    XCTAssertTrue(app.staticTexts["Rs. 425"].waitForExistence(timeout: 10))
  }
}
