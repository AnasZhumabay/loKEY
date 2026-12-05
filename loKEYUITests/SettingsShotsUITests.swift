import XCTest

/// Скриншоты новых настроек: главный список, поиск, вложенные экраны.
final class SettingsShotsUITests: XCTestCase {
    private func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 0.9)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "/private/tmp/lokey-shots/set-\(name).png"))
    }

    func testSettingsShots() {
        try? FileManager.default.createDirectory(atPath: "/private/tmp/lokey-shots", withIntermediateDirectories: true)
        let app = XCUIApplication()
        app.launchArguments = ["-language", "ru", "-AppleLanguages", "(ru)", "-AppleLocale", "ru_RU", "-lokeyDemoLogin"]
        app.launch()
        let tab = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Настройки'")).firstMatch
        if !tab.waitForExistence(timeout: 40) { shot("0-fail"); XCTFail("нет вкладки"); return }
        tab.tap()
        XCTAssertTrue(app.staticTexts["Настройки и действия"].waitForExistence(timeout: 5))
        shot("1-top")
        app.swipeUp(); shot("2-mid")
        app.swipeUp(); app.swipeUp(); shot("3-bottom")

        func open(_ title: String, _ name: String) {
            let row = app.buttons.containing(NSPredicate(format: "label BEGINSWITH %@", title)).firstMatch
            for _ in 0..<4 where !(row.exists && row.isHittable) { app.swipeDown() }
            for _ in 0..<6 where !(row.exists && row.isHittable) { app.swipeUp() }
            guard row.exists else { shot("missing-\(name)"); return }
            row.tap(); shot(name)
            app.buttons["Назад"].firstMatch.tap()
            Thread.sleep(forTimeInterval: 0.6)
        }
        open("Помощь", "4-help")
        open("Центр конфиденциальности", "5-privacy")
        open("О приложении", "6-about")
        open("Специальные возможности", "7-a11y")
        open("Заблокированные", "8-blocked")
        open("Архив", "9-archive")
        open("Центр аккаунта", "10-account")

        for _ in 0..<5 { app.swipeDown() }
        let search = app.textFields["Поиск"].firstMatch
        if search.waitForExistence(timeout: 3) { search.tap(); search.typeText("пароль"); shot("11-search") }
    }
}
