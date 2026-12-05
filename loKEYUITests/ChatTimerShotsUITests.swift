import XCTest

/// Скриншоты для ролика про исчезающие сообщения: выбор срока, чип, кольцо отсчёта, «Удалить у всех».
final class ChatTimerShotsUITests: XCTestCase {
    private func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 0.7)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "/private/tmp/lokey-shots/timer-\(name).png"))
    }

    func testTimerShots() {
        try? FileManager.default.createDirectory(atPath: "/private/tmp/lokey-shots", withIntermediateDirectories: true)
        let app = XCUIApplication()
        app.launchArguments = ["-language", "ru", "-AppleLanguages", "(ru)", "-AppleLocale", "ru_RU", "-lokeyDemoLogin"]
        app.launch()
        let chatBtn = app.buttons["chatStripButton"].firstMatch
        XCTAssertTrue(chatBtn.waitForExistence(timeout: 40)); chatBtn.tap()
        let add = app.buttons["Добавить контакт"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 5)); add.tap()
        let demo = app.buttons["demoContactButton"].firstMatch
        for _ in 0..<3 where !demo.exists { app.swipeUp() }
        XCTAssertTrue(demo.waitForExistence(timeout: 5)); demo.tap()

        // 1. сообщение с таймером 30 секунд
        let field = app.textFields["Сообщение"]
        XCTAssertTrue(field.waitForExistence(timeout: 8)); field.tap(); field.typeText("Это сообщение исчезнет")
        let chip = app.buttons["Таймер исчезновения сообщения"]
        XCTAssertTrue(chip.waitForExistence(timeout: 5)); chip.tap()
        let thirty = app.buttons["30 сек"]
        XCTAssertTrue(thirty.waitForExistence(timeout: 5))
        shot("1-menu")
        thirty.tap()
        shot("2-chip")
        app.buttons["Отправить"].tap()
        let sent = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'исчезнет'")).firstMatch
        XCTAssertTrue(sent.waitForExistence(timeout: 10))
        shot("3-ring")

        // 2. обычное сообщение и «Удалить у всех»
        field.tap(); field.typeText("Отправил не тому")
        app.buttons["Отправить"].tap()
        let wrong = app.staticTexts["Отправил не тому"]
        XCTAssertTrue(wrong.waitForExistence(timeout: 10))
        wrong.press(forDuration: 0.8)
        let del = app.buttons["Удалить"]
        XCTAssertTrue(del.waitForExistence(timeout: 5))
        shot("4-menu")
        del.tap()
        let all = app.buttons["Удалить у всех"]
        XCTAssertTrue(all.waitForExistence(timeout: 5))
        shot("5-dialog")
        all.tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Сообщение удалено'")).firstMatch.waitForExistence(timeout: 8))
        shot("6-deleted")

        // 3. ждём конец срока первого сообщения
        Thread.sleep(forTimeInterval: 34)
        shot("7-expired")
    }
}
