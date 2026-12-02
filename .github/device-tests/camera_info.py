"""Summarise `dumpsys media.camera` (stdin): hardware level, RAW and zoom per camera."""
import re
import sys

text = sys.stdin.read()
LEVELS = {"0": "LIMITED", "1": "FULL", "2": "LEGACY", "3": "LEVEL_3", "4": "EXTERNAL"}
FACING = {"0": "front", "1": "back", "2": "external"}
blocks = re.split(r"== Camera HAL device ", text)[1:]
seen = {}
for b in blocks:
    head = b.split("\n", 1)[0]
    cam = re.search(r"/(\d+) ", head)
    def val(key):
        m = re.search(re.escape(key) + r" \(\w+\): \w+\[\d+\]\s*\[([^\]]*)\]", b)
        return m.group(1).split() if m else []
    lvl = val("android.info.supportedHardwareLevel")
    caps = val("android.request.availableCapabilities")
    face = val("android.lens.facing")
    zoom = val("android.scaler.availableMaxDigitalZoom")
    ratio = val("android.control.zoomRatioRange")
    size = val("android.sensor.info.pixelArraySize")
    # dumpsys prints numbers on some versions and enum names on others
    level = LEVELS.get(lvl[0], lvl[0]) if lvl else "?"
    facing = FACING.get(face[0], face[0].lower()) if face else "?"
    raw = "3" in caps or any("RAW" in c for c in caps)
    manual = "1" in caps or any("MANUAL_SENSOR" in c for c in caps)
    parts = [f"camera {cam.group(1) if cam else '?'} ({facing})", level,
             "RAW" if raw else "no RAW", "manual ISO/shutter" if manual else "no manual ISO/shutter"]
    if size:
        parts.append("x".join(size[:2]) + " px")
    if ratio:
        parts.append("zoom {:.2g}-{:.3g}x".format(float(ratio[0]), float(ratio[1])))
    elif zoom:
        parts.append("max digital zoom " + zoom[0] + "x")
    key = cam.group(1) if cam else head
    line = " · ".join(parts)
    if key not in seen or len(line) > len(seen[key]):
        seen[key] = line
for line in seen.values():
    print(line)
