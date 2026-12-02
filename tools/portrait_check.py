#!/usr/bin/env python3
"""End-to-end Portrait check on real photos: the exported segmentation model (ONNX, exactly as
the Android app runs it) finds the subject, then the shared C++ core (lumen_portrait, exactly
as both apps call it) blurs the background. Prints numbers and writes before/after JPEGs.

usage: portrait_check.py MODEL.onnx LIBLUMEN.so OUTDIR
Test photos come from torchvision's documentation assets (downloaded, not redistributed).
"""
import ctypes, io, os, sys, urllib.request
import numpy as np
import onnxruntime as ort
from PIL import Image

model, lib_path, out = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(out, exist_ok=True)
PHOTOS = {
    "person": "https://raw.githubusercontent.com/pytorch/vision/main/gallery/assets/person1.jpg",
    "dog": "https://raw.githubusercontent.com/pytorch/vision/main/gallery/assets/dog1.jpg",
    "astronaut": "https://raw.githubusercontent.com/pytorch/vision/main/gallery/assets/astronaut.jpg",
}

class Stats(ctypes.Structure):
    _fields_ = [("subject_coverage", ctypes.c_float)]

lib = ctypes.CDLL(lib_path)
lib.lumen_portrait.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.c_int32, ctypes.c_int32,
                               ctypes.c_void_p, ctypes.c_int32, ctypes.c_int32, ctypes.c_float, ctypes.POINTER(Stats)]
lib.lumen_portrait.restype = ctypes.c_int32
sess = ort.InferenceSession(model, providers=["CPUExecutionProvider"])
S = sess.get_inputs()[0].shape[-1]

def detail(a, m):
    """mean |gradient| of luma where m is True"""
    y = a[..., :3].astype(np.float32) @ np.array([0.299, 0.587, 0.114], np.float32)
    g = np.abs(np.diff(y, axis=1))
    return float(g[m[:, :-1]].mean())

ok = True
for name, url in PHOTOS.items():
    img = Image.open(io.BytesIO(urllib.request.urlopen(url, timeout=60).read())).convert("RGB")
    x = np.asarray(img.resize((S, S), Image.BILINEAR), np.float32).transpose(2, 0, 1)[None] / 255.0
    prob = sess.run(None, {"image": x})[0][0, 0]
    mask = (np.clip(prob, 0, 1) * 255 + 0.5).astype(np.uint8)
    rgba = np.ascontiguousarray(np.dstack([np.asarray(img), np.full(img.size[::-1], 255, np.uint8)]))
    before = rgba.copy()
    h, w = rgba.shape[:2]
    st = Stats()
    radius = max(w, h) * 0.042 / 2.8   # same as the app at f/2.8
    rc = lib.lumen_portrait(rgba.ctypes.data, w, h, w * 4, np.ascontiguousarray(mask).ctypes.data, S, S, radius, ctypes.byref(st))
    big = np.asarray(Image.fromarray(mask).resize((w, h), Image.BILINEAR)) / 255.0
    bg, fg = big < 0.1, big > 0.9
    d_bg = detail(rgba, bg) / max(detail(before, bg), 1e-6)
    d_fg = detail(rgba, fg) / max(detail(before, fg), 1e-6)
    print(f"{name:10s} {w}x{h}: subject {100 * st.subject_coverage:.1f}% of frame, "
          f"background detail kept {100 * d_bg:.0f}%, subject detail kept {100 * d_fg:.0f}% (rc={rc})")
    Image.fromarray(before[..., :3]).save(os.path.join(out, f"{name}_before.jpg"), quality=90)
    Image.fromarray(rgba[..., :3]).save(os.path.join(out, f"{name}_portrait.jpg"), quality=90)
    Image.fromarray(mask).save(os.path.join(out, f"{name}_mask.png"))
    ok &= rc == 0 and 0.03 < st.subject_coverage < 0.9 and d_bg < 0.6 and d_fg > 0.85
print("PORTRAIT CHECK", "PASSED" if ok else "FAILED")
sys.exit(0 if ok else 1)
