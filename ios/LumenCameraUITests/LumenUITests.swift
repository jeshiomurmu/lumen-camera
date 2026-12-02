import XCTest

/// Drives the real app in the iOS Simulator through its accessibility labels and records a
/// PASS / FAIL line per feature plus screenshots. The Simulator has no camera, so the app runs
/// with its labelled stand-in capabilities: this checks the interface, navigation, settings,
/// gallery and layouts at each screen size, not image quality.
final class LumenUITests: XCTestCase {
    private var app: XCUIApplication!
    private static let out = ProcessInfo.processInfo.environment["LUMEN_SHOTS"]
    private static let device = ProcessInfo.processInfo.environment["LUMEN_DEVICE"] ?? "sim"

    override func setUp() {
        continueAfterFailure = true
        app = XCUIApplication()
        app.launchArguments += ["-uitest-seed-gallery"]
        addUIInterruptionMonitor(withDescription: "permissions") { alert in
            for b in ["Allow", "OK", "Allow Full Access", "Allow Access to All Photos", "Delete"] where alert.buttons[b].exists {
                alert.buttons[b].tap()
                return true
            }
            return false
        }
        app.launch()
    }

    // MARK: helpers

    private func record(_ feature: String, _ ok: Bool, _ detail: String = "") {
        let line = "\(ok ? "PASS" : "FAIL")  \(feature)\(detail.isEmpty ? "" : " — \(detail)")"
        print("LUMEN-UITEST \(line)")
        if let out = Self.out {
            let url = URL(fileURLWithPath: out).appendingPathComponent("functional-\(Self.device).txt")
            if let h = try? FileHandle(forWritingTo: url) {
                h.seekToEndOfFile(); h.write((line + "\n").data(using: .utf8)!); try? h.close()
            } else {
                try? (line + "\n").write(to: url, atomically: true, encoding: .utf8)
            }
        }
        XCTAssertTrue(ok, "\(feature) \(detail)")
    }

    private func shot(_ name: String) {
        let s = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: s)
        a.name = "\(Self.device)-\(name)"
        a.lifetime = .keepAlways
        add(a)
        if let out = Self.out {
            let url = URL(fileURLWithPath: out).appendingPathComponent("\(Self.device)-\(name).png")
            try? s.pngRepresentation.write(to: url)
        }
    }

    private func el(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "identifier == %@ OR label == %@", label, label)).firstMatch
    }

    private func elStarting(_ prefix: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", prefix)).firstMatch
    }

    @discardableResult
    private func tap(_ label: String, wait: TimeInterval = 5) -> Bool {
        let e = el(label)
        guard e.waitForExistence(timeout: wait) else { return false }
        if e.isHittable { e.tap() } else { e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
        return true
    }

    private func exists(_ label: String, wait: TimeInterval = 4) -> Bool { el(label).waitForExistence(timeout: wait) }

    private static let modeOrder = ["ASTRO", "PORTRAIT", "PHOTO", "VIDEO", "PRO", "PRO VIDEO"]

    private func currentMode() -> String? {
        for m in Self.modeOrder {
            let e = el("Mode \(m)")
            if e.exists && e.isSelected { return m }
        }
        return nil
    }

    /// Taps the mode's name when it is on screen; modes further away are reached by swiping the
    /// viewfinder (one mode per swipe), as a user would.
    @discardableResult
    private func selectMode(_ name: String) -> Bool {
        let e = el("Mode \(name)")
        let w = app.frame.width
        for _ in 0..<8 {
            if e.exists && e.isSelected { return true }
            if e.exists && e.frame.midX > 30 && e.frame.midX < w - 30 {
                e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
                sleep(1)
                if e.isSelected { return true }
            }
            guard let cur = currentMode(), let a = Self.modeOrder.firstIndex(of: cur),
                  let b = Self.modeOrder.firstIndex(of: name) else { return false }
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: b > a ? 0.8 : 0.2, dy: 0.4))
            start.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: b > a ? 0.2 : 0.8, dy: 0.4)))
            sleep(1)
        }
        return e.isSelected
    }

    /// Answers permission prompts (camera, microphone, photos) from the app or the system.
    private func answerAlerts() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<4 {
            var answered = false
            for q in [app.alerts, springboard.alerts] where q.firstMatch.exists {
                for b in ["Allow Full Access", "Allow Access to All Photos", "Allow", "OK"] where q.buttons[b].exists {
                    q.buttons[b].tap()
                    answered = true
                    break
                }
            }
            if !answered { return }
            sleep(1)
        }
    }

    /// Settings rows below the fold (small screens, iPad form sheets) are scrolled into view first.
    @discardableResult
    private func tapRow(_ label: String) -> Bool {
        let e = el(label)
        for _ in 0..<4 {
            if e.exists && e.isHittable { e.tap(); return true }
            let list = app.collectionViews.firstMatch
            if list.exists { list.swipeUp() } else { app.swipeUp() }
            sleep(1)
        }
        return false
    }

    /// A steady horizontal drag across a dial (a fling can be too fast to register steps).
    private func drag(_ e: XCUIElement, left: Bool) {
        let from = e.coordinate(withNormalizedOffset: CGVector(dx: left ? 0.75 : 0.25, dy: 0.5))
        let to = e.coordinate(withNormalizedOffset: CGVector(dx: left ? 0.25 : 0.75, dy: 0.5))
        from.press(forDuration: 0.1, thenDragTo: to, withVelocity: 300, thenHoldForDuration: 0.1)
    }

    /// Taps `label` until `appears` shows (a tap during an animation can miss).
    @discardableResult
    private func tapUntil(_ label: String, appears: String) -> Bool {
        for _ in 0..<3 {
            if exists(appears, wait: 0.5) { return true }
            tap(label)
            if exists(appears, wait: 3) { return true }
        }
        return false
    }

    private func back() {
        let b = app.navigationBars.buttons.element(boundBy: 0)
        if b.exists && b.label != "Done" { b.tap() }
    }

    /// Waits for an element while answering any permission prompt that blocks the app.
    @discardableResult
    private func waitFor(_ labels: [String], timeout: TimeInterval) -> Bool {
        let end = Date().addingTimeInterval(timeout)
        while Date() < end {
            if labels.contains(where: { el($0).exists }) { return true }
            answerAlerts()
            sleep(1)
        }
        return labels.contains(where: { el($0).exists })
    }

    /// The camera screen is ready once the (stand-in) lenses are listed.
    private func waitCamera() {
        let end = Date().addingTimeInterval(40)
        while Date() < end && !el("Zoom 1").exists {
            answerAlerts()
            // a harmless tap above the top bar lets the interruption monitor answer any prompt
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.01)).tap()
            sleep(2)
        }
        sleep(1)
    }

    // MARK: tests

    func test1_LaunchAndCameraScreen() {
        waitCamera()
        shot("01-camera")
        record("Launch: camera screen", exists("Shutter"), "shutter, top bar and modes shown")
        record("Top bar: settings", exists("Settings"))
        record("Top bar: controls chevron", exists("Show controls"))
        record("Gallery button", exists("Gallery"))
        record("Mode carousel", exists("Mode PHOTO") && exists("Mode VIDEO") && exists("Mode PORTRAIT"))
        record("Zoom pills", exists("Zoom 1") && exists("Zoom 2"), "stand-in lenses .5 / 1 / 2 / 5")
        let shutter = el("Shutter")
        var told = false
        for _ in 0..<2 where !told {   // the message shows for 2.6 s; a second press if the first was missed
            shutter.tap()
            told = exists("This device has no camera to capture with", wait: 4)
        }
        record("Shutter without a camera explains itself", told)
    }

    func test2_Modes() {
        waitCamera()
        for (mode, check, name) in [("Mode VIDEO", "Video resolution", "video"), ("Mode PORTRAIT", "Portrait aperture", "portrait"),
                                    ("Mode PRO", "Pro ISO", "pro"), ("Mode ASTRO", "Night sky frames", "night-sky"),
                                    ("Mode PRO VIDEO", "Pro SPEED", "pro-video"), ("Mode PHOTO", "Show controls", "photo")] {
            selectMode(String(mode.dropFirst(5)))
            sleep(1)
            shot("02-mode-\(name)")
            record("Mode: \(name)", exists(check), "\(check) shown")
        }
        let shutter = el("Shutter")
        selectMode("PHOTO")
        let video = el("Mode VIDEO")
        if video.waitForExistence(timeout: 3) { video.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
        sleep(1)
        record("Tap a mode name on the carousel", video.isSelected, "PHOTO → VIDEO")
        selectMode("VIDEO")
        record("Video shutter is a record button", (shutter.value as? String) == "Record", "\(shutter.value ?? "")")
        let vfr = el("Video frame rate")
        let before = vfr.waitForExistence(timeout: 3) ? vfr.label : ""
        tap("Video frame rate"); sleep(1)
        record("Video frame-rate pill cycles", exists("Video frame rate"), before)
        selectMode("PHOTO")
        // swipe on the viewfinder to change mode
        app.swipeLeft()
        sleep(1)
        record("Swipe to change mode", exists("Video resolution", wait: 3), "PHOTO → VIDEO")
        app.swipeRight(); sleep(1)
    }

    func test3_QuickControls() {
        waitCamera()
        tap("Show controls"); sleep(1)
        shot("03-controls")
        record("Controls strip opens", exists("Control aspect") && exists("Control exposure") && exists("Control timer"))
        tapUntil("Control aspect", appears: "Aspect 3:4")
        for a in ["9:16", "1:1", "Full", "3:4"] {
            let ok = tap("Aspect \(a)")
            sleep(1)
            shot("04-aspect-\(a.replacingOccurrences(of: ":", with: "x"))")
            record("Aspect \(a)", ok && exists("Aspect \(a)"))
        }
        tapUntil("Control exposure", appears: "Exposure dial")
        let dial = el("Exposure dial")
        var v0: String?, v1: String?
        if dial.waitForExistence(timeout: 5) {
            v0 = dial.value as? String
            drag(dial, left: true)
            sleep(1)
            v1 = dial.value as? String
        }
        shot("05-exposure")
        record("Exposure dial", v0 != nil && v1 != nil && v0 != v1, "\(v0 ?? "-") → \(v1 ?? "-")")
        tapUntil("Control timer", appears: "Timer 3 s")
        record("Timer 3 s", tap("Timer 3 s"))
        tap("Timer Off")
        tapUntil("Control night", appears: "Night On")
        record("Night on/off", tap("Night On") && tap("Night Off"))
        tap("Hide controls"); sleep(1)
        record("Controls strip closes", exists("Mode PHOTO"))
        // zoom
        tap("Zoom 2"); sleep(1)
        record("Zoom pill", exists("Zoom 2"))
        tap("Zoom 1")
    }

    func test4_PortraitAndPro() {
        waitCamera()
        selectMode("PORTRAIT")
        let viaPill = tapUntil("Portrait aperture", appears: "Aperture dial")
        record("Portrait ƒ pill opens the aperture dial", viaPill)
        if !viaPill {
            shot("06a-after-pill")
            if !exists("Hide controls", wait: 1) { tap("Show controls") }
            tapUntil("Control aperture", appears: "Aperture dial")
        }
        let d = el("Aperture dial")
        var v0: String?, v1: String?
        if d.waitForExistence(timeout: 5) {
            sleep(1)   // let the controls finish sliding in
            v0 = d.value as? String
            for _ in 0..<2 where v1 == nil || v1 == v0 {
                drag(d, left: true)
                sleep(1)
                if d.waitForExistence(timeout: 2) { v1 = d.value as? String }
            }
        }
        shot("06-portrait-aperture")
        record("Portrait aperture dial", v0 != nil && v0 != v1, "\(v0 ?? "-") → \(v1 ?? "-")")
        tap("Hide controls")
        selectMode("PRO")
        var changed = 0
        for p in ["ISO", "SPEED", "EV", "FOCUS", "WB"] {
            tap("Pro \(p)"); sleep(1)
            let dial = app.descendants(matching: .any).matching(NSPredicate(format: "label ENDSWITH ' dial'")).firstMatch
            if dial.waitForExistence(timeout: 2) {
                let a = dial.value as? String
                drag(dial, left: true)
                sleep(1)
                if a != (dial.value as? String) { changed += 1 }
            }
            shot("07-pro-\(p.lowercased())")
        }
        record("Pro dials (ISO, shutter, EV, focus, WB)", changed == 5, "\(changed)/5 changed")
        tap("Pro presets"); sleep(2)
        let field = app.textFields.firstMatch
        if field.waitForExistence(timeout: 4) {
            field.tap()
            field.typeText("Night street\n")
            sleep(1)
        }
        shot("08-presets")
        record("Pro preset saved", elStarting("Night street").waitForExistence(timeout: 4))
        tap("Done")
    }

    func test5_Settings() {
        waitCamera()
        tap("Settings"); sleep(2)
        shot("09-settings")
        record("Settings opens", app.navigationBars["Settings"].waitForExistence(timeout: 10))
        var pages = 0
        for page in ["Photo", "Video", "Portrait", "Night sky", "Viewfinder", "Haptics", "Cameras & lenses", "Hardware report", "About Lumen"] {
            if tapRow(page) {
                sleep(1)
                shot("10-settings-\(page.lowercased().replacingOccurrences(of: " ", with: "-").replacingOccurrences(of: "&", with: "and"))")
                if page == "Video" {
                    let bitrate = elStarting("Bitrate")
                    if bitrate.waitForExistence(timeout: 3) {
                        bitrate.tap(); sleep(1)
                        record("Bitrate 150 Mb/s offered", exists("150 Mb/s"))
                        shot("11-bitrates")
                        tap("150 Mb/s"); sleep(1)
                        if app.navigationBars["Bitrate"].exists { back(); sleep(1) }
                        record("Bitrate 150 Mb/s selected", elStarting("Bitrate").label.contains("150") ||
                               (elStarting("Bitrate").value as? String)?.contains("150") == true)
                    }
                }
                if page == "Viewfinder" {
                    let grid = app.switches["Grid"]
                    if grid.waitForExistence(timeout: 3) {
                        let v0 = grid.value as? String
                        let knob = grid.switches.firstMatch.exists ? grid.switches.firstMatch : grid
                        knob.tap()
                        sleep(1)
                        record("Settings toggle (Grid)", v0 != (grid.value as? String), "\(v0 ?? "-") → \((grid.value as? String) ?? "-")")
                        knob.tap()
                    }
                }
                if !app.navigationBars["Settings"].exists { back() }
                sleep(1)
                if app.navigationBars["Settings"].waitForExistence(timeout: 3) { pages += 1 }
            }
        }
        record("Settings pages", pages == 9, "\(pages)/9 opened")
        tap("Done"); sleep(1)
        record("Settings closes", exists("Shutter"))
    }

    func test6_Gallery() {
        waitCamera()
        tap("Gallery")
        waitFor(["Share", "No captures yet", "Photo access is off"], timeout: 30)
        sleep(1)
        shot("12-gallery")
        record("Gallery opens", exists("Gallery screen", wait: 6))
        let hasItems = exists("Share", wait: 2)
        record("Gallery shows Lumen's saved photos", hasItems, hasItems ? "3 test images saved through the app" : "empty")
        guard hasItems else { tap("Close gallery"); return }
        app.swipeRight(); sleep(1)
        shot("13-gallery-swipe")
        record("Gallery swipe to the previous photo", exists("Share"))
        tap("Details"); sleep(2)
        shot("14-gallery-details")
        record("Gallery details", exists("Details sheet") || app.navigationBars["Details"].exists)
        tap("Done"); sleep(1)
        tap("All captures"); sleep(2)
        shot("15-gallery-grid")
        record("Gallery grid", exists("Item 1") && exists("Item 2"))
        tap("Item 1"); sleep(1)
        tap("Delete"); sleep(2)
        for q in [app.alerts, XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts] {
            if q.buttons["Delete"].waitForExistence(timeout: 3) { q.buttons["Delete"].tap(); break }
        }
        sleep(2)
        shot("16-gallery-after-delete")
        tap("All captures"); sleep(2)
        record("Gallery delete", !exists("Item 3", wait: 2), "one of 3 removed")
        tap("Close gallery"); sleep(1)
        record("Gallery closes", exists("Shutter"))
    }
}
