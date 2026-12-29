import XCTest

final class ScreenshotCaptureTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    func testCaptureAllPagesPortraitAndLandscape() throws {
        let app = XCUIApplication()
        app.launchArguments = ["--tab", "home", "--theme", "dark"]
        app.launch()

        let tabs: [(slug: String, label: String)] = [
            ("home", "HOME"),
            ("library", "LIBRARY"),
            ("pulllist", "PULL LIST"),
            ("guides", "GUIDES"),
            ("sources", "SOURCES"),
        ]

        // Portrait
        XCUIDevice.shared.orientation = .portrait
        sleep(2)
        for tab in tabs {
            if tab.slug != "home" {
                let btn = app.buttons[tab.label].firstMatch
                if btn.waitForExistence(timeout: 3) {
                    btn.tap()
                }
            }
            sleep(tab.slug == "pulllist" || tab.slug == "home" ? 4 : 2)
            attachScreenshot(name: "ipad-\(tab.slug)-portrait")
        }

        // Landscape
        XCUIDevice.shared.orientation = .landscapeLeft
        sleep(2)
        for tab in tabs {
            let btn = app.buttons[tab.label].firstMatch
            if btn.waitForExistence(timeout: 3) {
                btn.tap()
            }
            sleep(tab.slug == "pulllist" || tab.slug == "home" ? 4 : 2)
            attachScreenshot(name: "ipad-\(tab.slug)-landscape")
        }

        // Restore portrait and capture Light Home
        XCUIDevice.shared.orientation = .portrait
        app.terminate()
        app.launchArguments = ["--tab", "home", "--theme", "light"]
        app.launch()
        sleep(3)
        attachScreenshot(name: "ipad-home-light-portrait")
    }

    private func attachScreenshot(name: String) {
        let shot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: shot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
