import XCTest

/// Settings › Assistant, and the panel it configures. The model list is scripted by `-fakeModels`, the same way the
/// recorder stands in for the recogniser: what is chosen must be kept, kept per provider, and survive a relaunch.
@MainActor
final class AssistantUITests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    /// The panel only sits beside a page that has room for it; an iPhone has none.
    private var runsOnPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    private func attach(_ app: XCUIApplication, _ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func launch(_ app: XCUIApplication, reset: Bool) {
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["-storageRoot", "assistant", "-fakeModels", "-appearance", "light"] + (reset ? ["-resetStorage", "-seedLibrary", "3"] : [])
        app.launch()
        XCTAssertTrue(app.buttons["notebook.Physics II 3"].waitForExistence(timeout: 30))
    }

    /// Opens Settings and scrolls until the assistant's model row is on screen.
    private func openAssistantSettings(_ app: XCUIApplication) -> XCUIElement {
        let settings = app.buttons["Settings"].firstMatch
        if !settings.waitForExistence(timeout: 10) || !settings.isHittable { app.buttons["ToggleSidebar"].firstMatch.tap() }
        settings.tap()
        let model = app.element("settings.assistant.model")
        XCTAssertTrue(app.navigationBars["Settings"].waitForExistence(timeout: 10), "Settings opens")
        for _ in 0..<8 where !model.isHittable { app.scrollSettings() }
        XCTAssertTrue(model.isHittable, "the assistant's model row is on screen")
        return model
    }

    /// Picks `name` from a choice row's menu, whichever way its options are reached: a menu's buttons, or a picker's wheel.
    private func pick(_ name: String, from row: XCUIElement, in app: XCUIApplication) {
        row.tap()
        let option = app.buttons[name].firstMatch
        if option.waitForExistence(timeout: 5) {
            option.tap()
        } else if app.pickerWheels.firstMatch.waitForExistence(timeout: 5) {
            app.pickerWheels.firstMatch.adjust(toPickerWheelValue: name)
            app.buttons["Done"].firstMatch.tap()
        }
    }

    /// Picks a model and checks the row now reads it: the model in force is the one shown.
    private func choose(_ model: String, from row: XCUIElement, in app: XCUIApplication) {
        pick(model, from: row, in: app)
        XCTAssertTrue(row.staticTexts[model].waitForExistence(timeout: 5), "\(model) is the model in force")
    }

    func testTheKeySModelListIsOfferedAndTheChoiceIsKept() throws {
        let app = XCUIApplication()
        launch(app, reset: true)
        var model = openAssistantSettings(app)

        // The choices are the key's own list, read plainly, newest first.
        model.tap()
        XCTAssertTrue(app.buttons["GPT-4o mini"].waitForExistence(timeout: 5), "the list is offered")
        XCTAssertTrue(app.buttons["GPT-5"].exists)
        app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.15)).tap()

        choose("GPT-5", from: model, in: app)
        attach(app, "model-gpt-5")

        // Each provider keeps its own choice.
        let provider = app.element("settings.assistant.cloud-model")
        for _ in 0..<3 where !provider.isHittable { app.scrollSettings() }
        pick("Anthropic", from: provider, in: app)
        XCTAssertTrue(provider.staticTexts["Anthropic"].waitForExistence(timeout: 5), "Anthropic is chosen")
        model = app.element("settings.assistant.model")
        for _ in 0..<3 where !model.isHittable { app.scrollSettings() }
        XCTAssertTrue(model.staticTexts["Claude Sonnet 4"].waitForExistence(timeout: 10), "Anthropic's list is its own")
        choose("Claude Haiku latest", from: model, in: app)
        attach(app, "model-claude-haiku")

        // A relaunch keeps the provider and Anthropic's own pick; OpenAI's pick is still there when it comes back.
        app.terminate()
        launch(app, reset: false)
        model = openAssistantSettings(app)
        XCTAssertTrue(model.staticTexts["Claude Haiku latest"].waitForExistence(timeout: 10), "the pick is kept")
        let backToOpenAI = app.element("settings.assistant.cloud-model")
        for _ in 0..<3 where !backToOpenAI.isHittable { app.scrollSettings() }
        pick("OpenAI", from: backToOpenAI, in: app)
        model = app.element("settings.assistant.model")
        for _ in 0..<3 where !model.isHittable { app.scrollSettings() }
        XCTAssertTrue(model.staticTexts["GPT-5"].waitForExistence(timeout: 10), "OpenAI's pick is its own")
        attach(app, "kept-across-providers")
    }

    func testThePanelSitsBesideThePageAndSaysWhatItReads() throws {
        try XCTSkipUnless(runsOnPad, "the editor's assistant panel is for a page with room beside it")
        let app = XCUIApplication()
        launch(app, reset: true)
        app.buttons["notebook.Physics II 3"].tap()
        XCTAssertTrue(app.buttons["editor.ribbon"].waitForExistence(timeout: 20))

        let panel = app.element("assistant.panel")
        XCTAssertFalse(panel.exists, "the panel is closed until asked for")
        app.chooseFromMore("Assistant", in: "Study")
        XCTAssertTrue(panel.waitForExistence(timeout: 5), "the panel opens beside the page")
        XCTAssertTrue(app.buttons["Ask about this page"].waitForExistence(timeout: 5))
        attach(app, "panel-open")

        app.chooseFromMore("Hide Assistant", in: "Study")
        XCTAssertTrue(panel.waitForNonExistence(timeout: 5), "and closes again")
    }
}
