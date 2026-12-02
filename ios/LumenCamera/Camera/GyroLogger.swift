import CoreMotion
import Foundation
import UIKit

/**
 Records gyroscope + accelerometer while a video is being recorded and writes a Gyroflow
 `.gcsv` sidecar (GCSV 1.3), so the clip can be stabilised afterwards in Gyroflow with the real
 camera motion. Same format and axis convention as the Android app.

 - Samples: CoreMotion raw gyro (rad/s) and accelerometer (g) at up to 200 Hz.
 - Times: µs relative to the moment the movie file started (same uptime clock as CoreMotion);
   Gyroflow's automatic sync refines the small remaining offset.
 - Files go to Lumen's Documents/Gyro folder (Files app → On My iPhone → Lumen), named after
   the clip's time, to keep with the video.
 */
final class GyroLogger {
    private let manager = CMMotionManager()
    private let queue = OperationQueue()
    private let lock = NSLock()
    private var t: [Double] = []
    private var g: [Double] = []
    private var a: [Double] = []
    private var lastAccel: (Double, Double, Double) = (0, 0, -1)

    var available: Bool { manager.isGyroAvailable }

    init() {
        queue.name = "LumenGyro"
        queue.maxConcurrentOperationCount = 1
        queue.qualityOfService = .userInteractive
    }

    func start() {
        guard manager.isGyroAvailable else { return }
        lock.lock(); t.removeAll(keepingCapacity: true); g.removeAll(keepingCapacity: true); a.removeAll(keepingCapacity: true); lock.unlock()
        manager.gyroUpdateInterval = 1.0 / 200
        manager.accelerometerUpdateInterval = 1.0 / 200
        if manager.isAccelerometerAvailable {
            manager.startAccelerometerUpdates(to: queue) { [weak self] d, _ in
                guard let self, let d else { return }
                self.lock.lock(); self.lastAccel = (d.acceleration.x, d.acceleration.y, d.acceleration.z); self.lock.unlock()
            }
        }
        manager.startGyroUpdates(to: queue) { [weak self] d, _ in
            guard let self, let d else { return }
            self.lock.lock()
            self.t.append(d.timestamp)
            self.g.append(contentsOf: [d.rotationRate.x, d.rotationRate.y, d.rotationRate.z])
            self.a.append(contentsOf: [self.lastAccel.0, self.lastAccel.1, self.lastAccel.2])
            self.lock.unlock()
        }
    }

    func stop() {
        manager.stopGyroUpdates()
        manager.stopAccelerometerUpdates()
    }

    var sampleCount: Int { lock.lock(); defer { lock.unlock() }; return t.count }

    struct Clip {
        let name: String            // base name, e.g. VID_20261202_101500
        let startUptime: TimeInterval
        let front: Bool
        let width: Int
        let height: Int
        let fps: Int
    }

    func gcsv(_ clip: Clip) -> String {
        var s = "GYROFLOW IMU LOG\nversion,1.3\n"
        s += "id,\(UIDevice.current.model.replacingOccurrences(of: ",", with: " "))\n"
        s += "orientation,\(Self.imuOrientation(sensorOrientation: clip.front ? 270 : 90, front: clip.front))\n"
        s += "tscale,0.000001\ngscale,1\nascale,1\nvendor,Apple\n"
        s += "videofilename,\(clip.name).mov\n"
        s += "timestamp,\(Int(Date().timeIntervalSince1970))\n"
        s += "note,Lumen Camera \(clip.width)x\(clip.height) \(clip.fps)fps\n"
        s += "t,gx,gy,gz,ax,ay,az\n"
        lock.lock()
        let tt = t, gg = g, aa = a
        lock.unlock()
        var lines: [String] = []
        lines.reserveCapacity(tt.count)
        for i in tt.indices {
            let us = Int(((tt[i] - clip.startUptime) * 1e6).rounded())
            if us < -500_000 { continue }
            lines.append(String(format: "%d,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f", us, gg[3 * i], gg[3 * i + 1], gg[3 * i + 2],
                                aa[3 * i], aa[3 * i + 1], aa[3 * i + 2]))
        }
        return s + lines.joined(separator: "\n") + "\n"
    }

    /// Writes Documents/Gyro/<name>.gcsv; returns the file URL.
    func save(_ clip: Clip) -> URL? {
        guard let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else { return nil }
        let dir = docs.appendingPathComponent("Gyro", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let url = dir.appendingPathComponent("\(clip.name).gcsv")
        do { try gcsv(clip).write(to: url, atomically: true, encoding: .utf8) } catch { return nil }
        return url
    }

    /// Gyroflow IMU orientation from the camera's sensor orientation (iPhone cameras are
    /// landscape sensors: back = 90°, front = 270°), same derivation as the Android app.
    static func imuOrientation(sensorOrientation: Int, front: Bool) -> String {
        func back(_ angle: Double) -> [[Double]] {
            let s = sin(angle * .pi / 180).rounded(), c = cos(angle * .pi / 180).rounded()
            return [[c, -s, 0], [-s, -c, 0], [0, 0, -1]]
        }
        let m: [[Double]]
        if front {
            let b = back(360 - Double(sensorOrientation))
            m = [b[0].map { -$0 }, b[1], b[2].map { -$0 }]
        } else {
            m = back(Double(sensorOrientation))
        }
        let rows = [m[1].map { -$0 }, m[0].map { -$0 }, m[2].map { -$0 }]
        var used = [false, false, false]
        var out = ""
        let names: [Character] = ["X", "Y", "Z"]
        for row in rows {
            var axis = 0
            for k in 1...2 where abs(row[k]) > abs(row[axis]) { axis = k }
            if used[axis] || abs(row[axis]) < 0.5 { return "XYZ" }
            used[axis] = true
            out.append(row[axis] < 0 ? Character(names[axis].lowercased()) : names[axis])
        }
        return out
    }
}
