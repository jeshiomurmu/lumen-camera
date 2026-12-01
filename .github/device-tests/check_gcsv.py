#!/usr/bin/env python3
"""Checks a Lumen .gcsv gyro log: header, rate, timing vs the video, and that the motion injected
into the emulator's gyroscope shows up. Then parses it with Gyroflow's own parser
(telemetry-parser) to prove Gyroflow can read it."""
import sys

path, video_s, inj = sys.argv[1], float(sys.argv[2]), [float(v) for v in sys.argv[3].split(':')]
lines = open(path).read().splitlines()
hdr, rows, in_data = {}, [], False
for ln in lines[1:]:
    p = ln.split(',')
    if not in_data:
        if p[0] == 't':
            in_data = True
        elif len(p) == 2:
            hdr[p[0]] = p[1]
        continue
    rows.append([float(x) for x in p])
ts = float(hdr.get('tscale', '0.001'))
t = [r[0] * ts for r in rows]
print(f"header: orientation={hdr.get('orientation')} readout={hdr.get('frame_readout_time', '-')} ms "
      f"video={hdr.get('videofilename')} vendor={hdr.get('vendor')} id={hdr.get('id')}")
if len(rows) < 2:
    print("samples: NONE"); sys.exit(0)
rate = (len(rows) - 1) / (t[-1] - t[0])
print(f"samples: {len(rows)} over {t[-1] - t[0]:.2f} s = {rate:.0f} Hz; first sample at {t[0]:+.3f} s from the first video frame; video {video_s:.2f} s")
hit = [r for r in rows if all(abs(r[1 + k] - inj[k]) < 0.02 for k in range(3))]
print(f"injected rotation {inj} rad/s found in {len(hit)} samples "
      f"({(hit[0][0] * ts if hit else float('nan')):.2f} - {(hit[-1][0] * ts if hit else float('nan')):.2f} s)")
acc = rows[len(rows) // 2][4:7]
print(f"accelerometer mid-clip: {acc[0]:.2f}, {acc[1]:.2f}, {acc[2]:.2f} g (|a| = {sum(x * x for x in acc) ** 0.5:.2f} g)")
try:
    import telemetry_parser
    tp = telemetry_parser.Parser(path)
    imu = tp.normalized_imu()
    g = [s for s in imu if s.get('gyro')]
    print(f"Gyroflow parser (telemetry-parser): camera='{tp.camera}' model='{tp.model}' {len(g)} gyro samples read, "
          f"first {g[0]['timestamp_ms']:.1f} ms, last {g[-1]['timestamp_ms']:.1f} ms")
except Exception as e:
    print(f"Gyroflow parser (telemetry-parser): FAILED {e!r}")
