"""Summarise `dumpsys media.camera` (stdin): hardware level, RAW and zoom per camera."""
import re
import sys

text = sys.stdin.read()
LEVELS = {"0": "LIMITED", "1": "FULL", "2": "LEGACY", "3": "LEVEL_3", "4": "EXTERNAL"}
FACING = {"0": "front", "1": "back", "2": "external"}
blocks = re.split(r"== Camera HAL device ", text)[1:]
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
    parts = [
        f"camera {cam.group(1) if cam else '?'} ({FACING.get(face[0], '?') if face else '?'})",
        LEVELS.get(lvl[0], "?") if lvl else "?",
        "RAW" if "3" in caps else "no RAW",
        "manual sensor" if "1" in caps else "no manual ISO/shutter",
    ]
    if size:
        parts.append("x".join(size[:2]) + " px")
    if ratio:
        parts.append("zoom " + "-".join(ratio[:2]) + "x")
    elif zoom:
        parts.append("max digital zoom " + zoom[0] + "x")
    print(" · ".join(parts))
