import XCTest

final class ScreenshotCaptureTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = true
    }

    func testCaptureAllPagesPortraitAndLandscape() throws {
        let tabs = ["home", "library", "pulllist", "guides", "sources"]

        // Portrait
        XCUIDevice.shared.orientation = .portrait
        for slug in tabs {
            capture(tab: slug, theme: "dark", name: "ipad-\(slug)-portrait")
        }
        capture(tab: "home", theme: "light", name: "ipad-home-light-portrait")

        // Landscape
        XCUIDevice.shared.orientation = .landscapeLeft
        for slug in tabs {
            capture(tab: slug, theme: "dark", name: "ipad-\(slug)-landscape")
        }

        // Restore portrait
        XCUIDevice.shared.orientation = .portrait
    }

    private func capture(tab: String, theme: String, name: String) {
        let app = XCUIApplication()
        app.launchArguments = ["--tab", tab, "--theme", theme]
        app.launch()
        sleep(tab == "pulllist" || tab == "home" ? 4 : 2)
        let shot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: shot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
        app.terminate()
    }
}
