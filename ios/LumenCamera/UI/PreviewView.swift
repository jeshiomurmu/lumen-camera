import AVFoundation
import SwiftUI
import UIKit

/// UIKit view backed by AVCaptureVideoPreviewLayer with the camera gestures:
/// tap = focus, long press = AE/AF lock, vertical drag (after a tap) = exposure,
/// horizontal swipe = change mode, pinch = zoom.
final class PreviewUIView: UIView, UIGestureRecognizerDelegate {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
    var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }

    var onTap: ((CGPoint) -> Void)?
    var onLongPress: ((CGPoint) -> Void)?
    var onPinch: ((CGFloat) -> Void)?
    var onSwipe: ((Int) -> Void)?
    var onExposureDrag: ((CGFloat) -> Void)?
    var focusActive: (() -> Bool)?

    private var panAxis: Int = 0          // 0 undecided, 1 horizontal, 2 vertical
    private var lastPanY: CGFloat = 0

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        let tap = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        let long = UILongPressGestureRecognizer(target: self, action: #selector(longPressed(_:)))
        long.minimumPressDuration = 0.5
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(pinched(_:)))
        let pan = UIPanGestureRecognizer(target: self, action: #selector(panned(_:)))
        pan.maximumNumberOfTouches = 1
        pan.delegate = self
        tap.require(toFail: long)
        [tap, long, pinch, pan].forEach { addGestureRecognizer($0) }
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    @objc private func tapped(_ g: UITapGestureRecognizer) { onTap?(g.location(in: self)) }

    @objc private func longPressed(_ g: UILongPressGestureRecognizer) {
        if g.state == .began { onLongPress?(g.location(in: self)) }
    }

    @objc private func pinched(_ g: UIPinchGestureRecognizer) {
        guard g.state == .changed || g.state == .ended else { return }
        onPinch?(g.scale)
        g.scale = 1
    }

    @objc private func panned(_ g: UIPanGestureRecognizer) {
        let t = g.translation(in: self)
        switch g.state {
        case .began:
            panAxis = 0
            lastPanY = 0
        case .changed:
            if panAxis == 0 && hypot(t.x, t.y) > 10 {
                panAxis = abs(t.x) > abs(t.y) ? 1 : 2
                if panAxis == 2 && focusActive?() != true { panAxis = 3 }   // vertical with no focus: ignore
            }
            if panAxis == 2 {
                onExposureDrag?((t.y - lastPanY) / max(bounds.height, 1))
                lastPanY = t.y
            }
        case .ended:
            if panAxis == 1 {
                let v = g.velocity(in: self).x
                if abs(t.x) > 50 || abs(v) > 500 { onSwipe?(t.x < 0 ? 1 : -1) }
            }
            panAxis = 0
        default:
            panAxis = 0
        }
    }

    func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        false
    }
}

struct CameraPreview: UIViewRepresentable {
    let service: CameraService
    var onTap: (CGPoint) -> Void
    var onLongPress: (CGPoint) -> Void
    var onPinch: (CGFloat) -> Void
    var onSwipe: (Int) -> Void
    var onExposureDrag: (CGFloat) -> Void
    var focusActive: () -> Bool

    func makeUIView(context: Context) -> PreviewUIView {
        let v = PreviewUIView()
        service.attach(previewLayer: v.previewLayer)
        return v
    }

    func updateUIView(_ v: PreviewUIView, context: Context) {
        v.onTap = onTap
        v.onLongPress = onLongPress
        v.onPinch = onPinch
        v.onSwipe = onSwipe
        v.onExposureDrag = onExposureDrag
        v.focusActive = focusActive
    }
}

/// Shown instead of the live image where there is no camera (the iOS Simulator).
struct NoCameraPlaceholder: View {
    var body: some View {
        ZStack {
            LinearGradient(colors: [Color(red: 0.13, green: 0.16, blue: 0.22), Color(red: 0.05, green: 0.06, blue: 0.08)],
                           startPoint: .top, endPoint: .bottom)
            VStack(spacing: 8) {
                Image(systemName: "camera.metering.unknown").font(.system(size: 34, weight: .light))
                Text("No camera on this device").font(LumenType.subhead)
            }
            .foregroundStyle(.white.opacity(0.55))
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("No camera")
    }
}
