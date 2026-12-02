import SwiftUI
import UIKit

/// Lumen design system (same tokens as the Android app): camera-black canvas, white type,
/// one warm accent, grouped surfaces for settings, spring motion and light haptics.
enum LumenColors {
    static let background = Color.black
    static let surface = Color(red: 0.110, green: 0.110, blue: 0.118)        // #1C1C1E
    static let surfaceHigh = Color(red: 0.173, green: 0.173, blue: 0.180)    // #2C2C2E
    static let surfacePressed = Color(red: 0.227, green: 0.227, blue: 0.235) // #3A3A3C
    static let separator = Color(red: 0.220, green: 0.220, blue: 0.227)      // #38383A
    static let textDim = Color(red: 0.596, green: 0.596, blue: 0.624)        // #98989F
    static let textFaint = Color(red: 0.388, green: 0.388, blue: 0.400)      // #636366
    static let accent = Color(red: 1.0, green: 0.784, blue: 0.239)           // #FFC83D
    static let record = Color(red: 1.0, green: 0.231, blue: 0.188)           // #FF3B30
    static let good = Color(red: 0.188, green: 0.820, blue: 0.345)           // #30D158
    static let destructive = Color(red: 1.0, green: 0.271, blue: 0.227)      // #FF453A
    static let chip = Color.black.opacity(0.32)
}

/// Type scale: the system font (SF Pro) at the iOS text-style sizes; camera labels are compact,
/// semibold and use tabular digits so values never jitter.
enum LumenType {
    static let largeTitle = Font.system(size: 34, weight: .bold)
    static let title = Font.system(size: 20, weight: .semibold)
    static let headline = Font.system(size: 17, weight: .semibold)
    static let body = Font.system(size: 17)
    static let subhead = Font.system(size: 15)
    static let footnote = Font.system(size: 13)
    static let caption = Font.system(size: 12, weight: .medium)
    static let control = Font.system(size: 13, weight: .semibold).monospacedDigit()
    static let controlSmall = Font.system(size: 11, weight: .semibold).monospacedDigit()
    static let mono = Font.system(size: 15, weight: .semibold).monospacedDigit()
}

/// Motion tokens: springs that feel physical and barely overshoot.
enum Motion {
    static let standard = Animation.spring(response: 0.36, dampingFraction: 0.86)
    static let snappy = Animation.spring(response: 0.22, dampingFraction: 0.9)
    static let bouncy = Animation.spring(response: 0.34, dampingFraction: 0.62)
    static let gentle = Animation.spring(response: 0.5, dampingFraction: 1)
    static let fade = Animation.easeOut(duration: 0.18)
    static let pressScale: CGFloat = 0.92
}

/// Haptic vocabulary, gated by the user's setting.
@MainActor
enum Haptics {
    static var enabled = true
    private static let selection = UISelectionFeedbackGenerator()
    private static let light = UIImpactFeedbackGenerator(style: .light)
    private static let medium = UIImpactFeedbackGenerator(style: .medium)
    private static let rigid = UIImpactFeedbackGenerator(style: .rigid)
    private static let note = UINotificationFeedbackGenerator()

    /// Dial detents, mode changes, zoom stops.
    static func tick() { if enabled { selection.selectionChanged() } }
    /// Buttons and toggles.
    static func tap() { if enabled { light.impactOccurred(intensity: 0.7) } }
    /// Shutter, record start/stop, AE/AF lock.
    static func confirm() { if enabled { rigid.impactOccurred() } }
    static func heavy() { if enabled { medium.impactOccurred() } }
    static func reject() { if enabled { note.notificationOccurred(.error) } }
}

/// Buttons shrink a little under the finger and spring back.
struct PressableStyle: ButtonStyle {
    var scale: CGFloat = Motion.pressScale
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(Motion.snappy, value: configuration.isPressed)
    }
}

extension View {
    /// Soft shadow that keeps white controls readable over any scene (no dark plates).
    func overlayShadow() -> some View {
        shadow(color: .black.opacity(0.55), radius: 2.5, x: 0, y: 0.5)
    }

    /// Rotates camera glyphs with the phone (the layout itself stays put).
    func turned(_ degrees: Double) -> some View {
        rotationEffect(.degrees(degrees)).animation(Motion.standard, value: degrees)
    }
}

enum Format {
    static func shutter(_ s: Double) -> String {
        if s <= 0 { return "--" }
        if s >= 0.3 { return String(format: s >= 1 && abs(s - s.rounded()) < 0.05 ? "%.0f\"" : "%.1f\"", s) }
        return "1/\(Int((1 / s).rounded()))"
    }

    static func ev(_ v: Float) -> String { String(format: "%+.1f", v) }

    static func zoom(_ f: CGFloat) -> String {
        if f < 0.95 { return String(format: "%.1f×", Double(f)).replacingOccurrences(of: "0.", with: ".") }
        if abs(f - f.rounded()) < 0.05 { return "\(Int(f.rounded()))×" }
        return String(format: "%.1f×", Double(f))
    }

    static func videoResolution(_ w: Int32, _ h: Int32) -> String {
        let l = max(w, h)
        if l >= 7680 { return "8K" }
        if l >= 3840 { return w >= 4096 ? "DCI 4K" : "4K" }
        if l >= 2560 { return "QHD" }
        if l >= 1920 { return "HD" }
        if l >= 1280 { return "720p" }
        return "\(min(w, h))p"
    }

    static func timecode(_ s: Int) -> String { String(format: "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) }
}
