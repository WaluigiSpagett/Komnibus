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

    func testCaptureLiveMihonScreens() throws {
        guard ProcessInfo.processInfo.environment["KOMNIBUS_LIVE_SUWAYOMI"] == "1" else {
            throw XCTSkip("Live Mihon screenshot test skipped (set KOMNIBUS_LIVE_SUWAYOMI=1 to run).")
        }
        XCUIDevice.shared.orientation = .landscapeLeft

        // 1. Sources tab showing Keiyoushi repo + installed Mihon sources
        let app1 = XCUIApplication()
        app1.launchArguments = ["--tab", "sources", "--theme", "dark"]
        app1.launch()
        sleep(6)
        let shot1 = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot1.name = "ipad-mihon-sources-live"
        shot1.lifetime = .keepAlways
        add(shot1)
        app1.terminate()

        // 2. Live installed Mihon extension catalog (BatCave / ReadAllComics / XKCD)
        let app2 = XCUIApplication()
        app2.launchArguments = ["--tab", "sources", "--theme", "dark", "--mihon-browse-first"]
        app2.launch()
        sleep(10)
        let shot2 = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot2.name = "ipad-mihon-catalog-live"
        shot2.lifetime = .keepAlways
        add(shot2)
        app2.terminate()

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
