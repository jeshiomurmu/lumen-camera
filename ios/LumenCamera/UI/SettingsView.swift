import AVFoundation
import SwiftUI

enum SettingsPage: Hashable {
    case photo, video, portrait, astro, viewfinder, feedback, lenses, hardware, about
}

/// Settings in the iOS idiom: inset grouped lists, one page per topic, values on the right,
/// choices on their own page with a checkmark.
struct SettingsView: View {
    @ObservedObject var vm: CameraViewModel
    let start: SettingsPage?
    let onClose: () -> Void
    @State private var path: [SettingsPage] = []

    var body: some View {
        NavigationStack(path: $path) {
            List {
                Section {
                    link(.photo, "Photo", "camera", photoSummary)
                    link(.video, "Video", "video", videoSummary)
                    link(.portrait, "Portrait", "person.crop.rectangle", String(format: "ƒ %.1f", vm.settings.portraitAperture))
                    link(.astro, "Night sky", "moon.stars", "\(vm.settings.astroFrames) frames")
                }
                Section {
                    link(.viewfinder, "Viewfinder", "viewfinder", nil)
                    link(.feedback, "Haptics", "hand.tap", vm.settings.haptics ? "On" : "Off")
                }
                Section {
                    link(.lenses, "Cameras & lenses", "camera.aperture", nil)
                    link(.hardware, "Hardware report", "cpu", nil)
                    link(.about, "About Lumen", "info.circle", nil)
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Settings")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { Haptics.tap(); onClose() }.fontWeight(.semibold)
                }
            }
            .navigationDestination(for: SettingsPage.self) { page in
                destination(page)
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) { Button("Done") { onClose() }.fontWeight(.semibold) }
                    }
            }
        }
        .tint(LumenColors.accent)
        .onAppear { if let start, path.isEmpty { path = [start] } }
        .accessibilityIdentifier("Settings screen")
    }

    private var photoSummary: String {
        switch vm.settings.photoEngine {
        case .lumen: return "Lumen"
        case .apple: return "Apple"
        case .proRAW: return "ProRAW"
        }
    }

    private var videoSummary: String {
        guard let v = vm.selectedVideo ?? vm.videoModes.first(where: { $0.id == vm.settings.videoModeKey }) else {
            return vm.settings.videoCodec.rawValue
        }
        return "\(Format.videoResolution(v.width, v.height)) · \(v.fps) · \(vm.settings.videoCodec.rawValue)"
    }

    private func link(_ page: SettingsPage, _ title: String, _ symbol: String, _ value: String?) -> some View {
        NavigationLink(value: page) {
            HStack {
                Label {
                    Text(title)
                } icon: {
                    Image(systemName: symbol)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(.black)
                        .frame(width: 29, height: 29)
                        .background(RoundedRectangle(cornerRadius: 7).fill(LumenColors.accent))
                }
                Spacer()
                if let value { Text(value).foregroundStyle(LumenColors.textDim).lineLimit(1) }
            }
        }
        .accessibilityLabel(title)
    }

    @ViewBuilder
    private func destination(_ page: SettingsPage) -> some View {
        switch page {
        case .photo: PhotoSettings(vm: vm)
        case .video: VideoSettings(vm: vm)
        case .portrait: PortraitSettings(vm: vm)
        case .astro: AstroSettings(vm: vm)
        case .viewfinder: ViewfinderSettings(vm: vm)
        case .feedback: FeedbackSettings(vm: vm)
        case .lenses: LensesSettings(vm: vm, onClose: onClose)
        case .hardware: HardwareSettings(vm: vm)
        case .about: AboutSettings(vm: vm)
        }
    }
}

// MARK: - pages

private struct PhotoSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        let cfg = vm.config
        Form {
            Section {
                Picker("Engine", selection: $vm.settings.photoEngine) {
                    Text("Lumen RAW merge").tag(PhotoEngine.lumen)
                    Text("Apple (Deep Fusion, Smart HDR)").tag(PhotoEngine.apple)
                    if cfg?.proRAW ?? true { Text("Apple ProRAW").tag(PhotoEngine.proRAW) }
                }
                .pickerStyle(.navigationLink)
            } footer: {
                Text("Lumen merges a burst of Bayer RAW frames with the open-source core. Apple uses the Photonic Engine. ProRAW keeps a 48 MP DNG on Pro iPhones.")
            }
            Section {
                Picker("Colour", selection: $vm.settings.profile) {
                    Text("Natural").tag(Int32(0)); Text("Vivid").tag(Int32(1)); Text("Film").tag(Int32(2)); Text("Mono").tag(Int32(3))
                }
                .pickerStyle(.navigationLink)
                Picker("Burst frames", selection: $vm.settings.burstFrames) {
                    Text("Automatic").tag(0)
                    ForEach([4, 6, 8, 10, 12, 15], id: \.self) { Text("\($0)").tag($0) }
                }
                .pickerStyle(.navigationLink)
                Toggle("Save RAW (DNG)", isOn: $vm.settings.saveRaw).disabled(!(cfg?.bayerRaw ?? true))
                Toggle("Maximum resolution", isOn: $vm.settings.maxResolution)
            } header: {
                Text("Lumen engine")
            } footer: {
                Text("Apple processing can save \(cfg?.maxPhotoMP ?? 12) MP on this camera; Lumen bursts use the 12 MP Bayer RAW.")
            }
            Section("AI (open source, on device)") {
                Toggle(isOn: $vm.settings.aiDenoise) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("AI denoise")
                        Text(vm.ai.hasDenoiser ? "FFDNet, noise-level aware" : "Model not in this build").font(.footnote).foregroundStyle(LumenColors.textDim)
                    }
                }
                Toggle(isOn: $vm.settings.aiZoom) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("AI zoom")
                        Text(vm.ai.hasUpscaler ? "Real-ESRGAN ×4 past the optical lenses" : "Model not in this build").font(.footnote).foregroundStyle(LumenColors.textDim)
                    }
                }
            }
            Section("File") {
                Toggle("Display P3 colour", isOn: $vm.settings.displayP3)
                Picker("HEIC quality", selection: $vm.settings.heicQuality) {
                    ForEach([0.9, 0.92, 0.95, 0.98, 1.0], id: \.self) { Text("\(Int($0 * 100))").tag($0) }
                }
                .pickerStyle(.navigationLink)
                Picker("Aspect ratio", selection: $vm.settings.aspect) {
                    ForEach(PhotoAspect.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.navigationLink)
            }
        }
        .navigationTitle("Photo")
    }
}

private struct VideoSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        let cfg = vm.config
        Form {
            Section {
                if !vm.videoModes.isEmpty {
                    Picker("Format", selection: Binding(get: { vm.selectedVideo?.id ?? vm.settings.videoModeKey },
                                                        set: { vm.settings.videoModeKey = $0 })) {
                        ForEach(vm.videoModes) { m in
                            Text("\(Format.videoResolution(m.width, m.height)) · \(m.fps) fps  (\(m.width)×\(m.height))").tag(m.id)
                        }
                    }
                    .pickerStyle(.navigationLink)
                }
                Picker("Codec", selection: $vm.settings.videoCodec) {
                    ForEach(VideoCodecChoice.allCases, id: \.self) { c in
                        let ok = cfg.map { cfg in cfg.codecs.isEmpty || cfg.codecs.contains(AVVideoCodecType(rawValue: c.codecRawValue)) } ?? true
                        Text(c.rawValue + (ok ? "" : " (not on this camera)")).tag(c)
                    }
                }
                .pickerStyle(.navigationLink)
                Picker("Colour", selection: $vm.settings.videoColor) {
                    ForEach(VideoColor.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.navigationLink)
                Picker("Bitrate", selection: $vm.settings.bitrateMbps) {
                    Text("Automatic").tag(0)
                    ForEach([20, 50, 100, 150, 200, 300, 400, 600, 800], id: \.self) { Text("\($0) Mb/s").tag($0) }
                }
                .pickerStyle(.navigationLink)
            } footer: {
                Text(cfg?.bitrateControl == false && vm.mode.isVideo
                     ? "iOS sets the bitrate for this format." : "Up to 800 Mb/s where the encoder allows it. ProRes ignores the bitrate.")
            }
            Section {
                Toggle("Save gyro data (Gyroflow)", isOn: $vm.settings.gyroLog)
            } footer: {
                Text("Records the gyroscope with each clip as a Gyroflow .gcsv file (Files › On My iPhone › Lumen › Gyro). In-camera stabilization is turned off for those clips so Gyroflow can stabilise them properly.")
            }
            Section {
                Toggle("Stabilization", isOn: $vm.settings.stabilization).disabled(vm.settings.gyroLog)
                Toggle("Record audio", isOn: $vm.settings.recordAudio)
                Toggle("Uncompressed audio (PCM)", isOn: $vm.settings.pcmAudio)
            } footer: {
                Text("External USB-C and Bluetooth microphones are used when connected.")
            }
        }
        .navigationTitle("Video")
    }
}

private struct PortraitSettings: View {
    @ObservedObject var vm: CameraViewModel
    private let stops: [Float] = [1.4, 1.8, 2, 2.2, 2.8, 3.5, 4, 4.5, 5.6, 6.3, 8, 11, 16]

    var body: some View {
        Form {
            Section {
                Picker("Aperture", selection: $vm.settings.portraitAperture) {
                    ForEach(stops, id: \.self) { Text(String(format: "ƒ %.1f", $0)).tag($0) }
                }
                .pickerStyle(.navigationLink)
            } footer: {
                Text("Smaller numbers blur the background more. Cameras with depth use Apple's depth map; others use Lumen's on-device subject model (people, cats and dogs).")
            }
            Section("Status") {
                LabeledContent("Depth camera", value: vm.config?.depth == true ? "Yes" : "No (or not in Portrait mode)")
                LabeledContent("Subject model", value: vm.ai.hasSegmenter ? "Installed" : "Not in this build")
            }
        }
        .navigationTitle("Portrait")
    }
}

private struct AstroSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        let maxExp = vm.config?.shutterRange.upperBound ?? 1
        Form {
            Section {
                Picker("Frames", selection: $vm.settings.astroFrames) {
                    ForEach([10, 20, 30, 60, 100, 200], id: \.self) { Text("\($0)").tag($0) }
                }
                .pickerStyle(.navigationLink)
                Picker("Exposure per frame", selection: $vm.settings.astroExposure) {
                    ForEach([0.25, 0.5, 1, 2, 4, 8, 15, 30].filter { $0 <= maxExp + 0.01 || $0 == vm.settings.astroExposure }, id: \.self) {
                        Text(Format.shutter($0)).tag($0)
                    }
                }
                .pickerStyle(.navigationLink)
                Picker("ISO", selection: $vm.settings.astroISO) {
                    ForEach([400, 800, 1600, 3200, 6400], id: \.self) { Text("\($0)").tag(Float($0)) }
                }
                .pickerStyle(.navigationLink)
            } footer: {
                Text(String(format: "Use a tripod. This camera allows up to %.1f s per frame.", maxExp))
            }
            Section {
                Picker("Stacking", selection: $vm.settings.astroStackMode) {
                    Text("Sigma clip").tag(Int32(0)); Text("Median").tag(Int32(1)); Text("Mean").tag(Int32(2)); Text("Star trails").tag(Int32(3))
                }
                .pickerStyle(.navigationLink)
                Toggle("Align stars", isOn: $vm.settings.astroAlign)
                Picker("Dark frames", selection: $vm.settings.astroDarkFrames) {
                    ForEach([0, 5, 10], id: \.self) { Text("\($0)").tag($0) }
                }
                .pickerStyle(.navigationLink)
            } footer: {
                Text("Align stars follows the sky's rotation. Dark frames remove hot pixels; you will be asked to cover the lens.")
            }
        }
        .navigationTitle("Night sky")
    }
}

private struct ViewfinderSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        Form {
            Section {
                Toggle("Grid", isOn: $vm.settings.grid)
                Toggle("Level", isOn: $vm.settings.level)
                Toggle("Histogram", isOn: $vm.settings.histogram)
            }
            Section {
                Toggle("Waveform", isOn: $vm.settings.waveform)
                Toggle("Focus peaking", isOn: $vm.settings.focusPeaking)
                Toggle("Zebras", isOn: $vm.settings.zebras)
            } header: {
                Text("Cinema tools")
            } footer: {
                Text("Zebras mark clipped highlights; peaking outlines what is in focus.")
            }
        }
        .navigationTitle("Viewfinder")
    }
}

private struct FeedbackSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        Form {
            Section {
                Toggle("Haptics", isOn: $vm.settings.haptics)
            } footer: {
                Text("Light taps for dials, zoom stops, mode changes and the shutter. The shutter sound follows iOS and your region's rules.")
            }
        }
        .navigationTitle("Haptics")
    }
}

private struct LensesSettings: View {
    @ObservedObject var vm: CameraViewModel
    let onClose: () -> Void

    var body: some View {
        Form {
            Section {
                ForEach(vm.lenses) { lens in
                    Button {
                        Haptics.tap()
                        vm.selectLens(lens)
                        onClose()
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(lens.device.localizedName).foregroundStyle(.white)
                                Text("\(ZoomStop.label(lens.factor))×").font(.footnote).foregroundStyle(LumenColors.textDim)
                            }
                            Spacer()
                            if lens.id == vm.currentLensID && !vm.front {
                                Image(systemName: "checkmark").foregroundStyle(LumenColors.accent).fontWeight(.semibold)
                            }
                        }
                    }
                }
                if vm.lenses.isEmpty { Text("No cameras found").foregroundStyle(LumenColors.textDim) }
            } footer: {
                Text("Photo modes use one physical lens at a time (Bayer RAW is per lens); video and Portrait use the multi-camera for seamless zoom and depth.")
            }
        }
        .navigationTitle("Cameras & lenses")
    }
}

private struct HardwareSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        List {
            Section {
                ForEach(vm.hardwareRows.indices, id: \.self) { i in
                    let row = vm.hardwareRows[i]
                    if !row.0.isEmpty || !row.1.isEmpty {
                        LabeledContent(row.0) {
                            Text(row.1).font(.footnote.monospacedDigit()).foregroundStyle(.white).multilineTextAlignment(.trailing)
                        }
                        .font(.footnote)
                    }
                }
            } footer: {
                Text("What this camera reports to apps. Lumen only uses public iOS APIs.")
            }
        }
        .navigationTitle("Hardware report")
        .onAppear { vm.loadHardwareReport() }
    }
}

private struct AboutSettings: View {
    @ObservedObject var vm: CameraViewModel

    var body: some View {
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
        Form {
            Section {
                VStack(spacing: 8) {
                    Image(systemName: "camera.aperture").font(.system(size: 44, weight: .light)).foregroundStyle(LumenColors.accent)
                    Text("Lumen").font(LumenType.title)
                    Text("Version \(version)").font(.footnote).foregroundStyle(LumenColors.textDim)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
            }
            Section("Open source") {
                LabeledContent("Imaging core", value: String(cString: lumen_core_version()))
                LabeledContent("Denoise", value: "FFDNet · MIT")
                LabeledContent("AI zoom", value: "Real-ESRGAN · BSD-3")
                LabeledContent("Portrait subject", value: "LR-ASPP MobileNetV3 · BSD-3")
            }
            Section {
                Link("Source code and test results", destination: URL(string: "https://github.com/jeshiomurmu/lumen-camera")!)
            } footer: {
                Text("Everything is processed on this device. Lumen collects nothing.")
            }
        }
        .navigationTitle("About")
    }
}

// MARK: - presets

struct PresetsView: View {
    @ObservedObject var vm: CameraViewModel
    @State private var name = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if vm.presets.isEmpty {
                        Text("No presets yet. Set ISO, shutter, focus or white balance, then save them here.")
                            .font(.subheadline).foregroundStyle(LumenColors.textDim)
                    }
                    ForEach(vm.presets) { p in
                        Button {
                            Haptics.tap()
                            vm.applyPreset(p)
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.name).foregroundStyle(.white)
                                Text(summary(p)).font(.footnote).foregroundStyle(LumenColors.textDim)
                            }
                        }
                    }
                    .onDelete { idx in idx.map { vm.presets[$0] }.forEach(vm.deletePreset) }
                }
                Section("Save current settings") {
                    HStack {
                        TextField("Preset name", text: $name).submitLabel(.done).onSubmit(save)
                        Button("Save", action: save)
                            .fontWeight(.semibold)
                            .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            .navigationTitle("Pro presets")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { vm.sheet = nil } } }
        }
        .tint(LumenColors.accent)
        .accessibilityIdentifier("Presets sheet")
    }

    private func save() {
        let n = name.trimmingCharacters(in: .whitespaces)
        guard !n.isEmpty else { return }
        Haptics.confirm()
        vm.savePreset(n)
        name = ""
    }

    private func summary(_ p: ProPreset) -> String {
        var parts: [String] = []
        if let iso = p.iso { parts.append("ISO \(Int(iso))") }
        if let s = p.shutter { parts.append(Format.shutter(s)) }
        if let k = p.kelvin { parts.append("\(Int(k))K") }
        if abs(p.ev) > 0.01 { parts.append("EV \(Format.ev(p.ev))") }
        if p.lens != nil { parts.append("MF") }
        return parts.isEmpty ? "Auto" : parts.joined(separator: " · ")
    }
}
