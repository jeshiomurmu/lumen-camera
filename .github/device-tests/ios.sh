#!/usr/bin/env bash
# Runs on the macOS runner:
#  1) the imaging core test suite inside an iOS Simulator (Apple silicon);
#  2) the app's UI tests (XCUITest) on a small iPhone, a large iPhone and an iPad, with a
#     PASS / FAIL line per feature and screenshots of every screen.
# The Simulator has no camera: the app runs with labelled stand-in capabilities there, so this
# checks the interface, navigation, settings, gallery and layouts - not image quality.
set -u
R=results/ios
mkdir -p "$R/screens"
F="$R/functional.txt"
: > "$F"

# simulator types this iOS runtime supports (newest generation per pattern)
RUNTIME=$(xcrun simctl list runtimes -j | python3 -c '
import json, sys
r = [x for x in json.load(sys.stdin)["runtimes"] if x["isAvailable"] and x["platform"] == "iOS"]
print(r[-1]["identifier"])')
xcrun simctl list runtimes -j > /tmp/runtimes.json
pick() {  # pick "<regex>" -> newest supported device type identifier
  python3 - "$1" "$RUNTIME" <<'PY'
import json, re, sys
want, rt = re.compile(sys.argv[1]), sys.argv[2]
r = [x for x in json.load(open("/tmp/runtimes.json"))["runtimes"] if x["identifier"] == rt][0]
types = [d for d in r.get("supportedDeviceTypes", []) if want.search(d["name"])]
def gen(d):
    n = [int(x) for x in re.findall(r"\d+", d["name"])]
    return n[0] if n else 0
types.sort(key=gen)
print(types[-1]["identifier"] if types else "")
PY
}
SMALL=$(pick '^iPhone SE')
[ -z "$SMALL" ] && SMALL=$(pick '^iPhone 1[6-9]e$')
LARGE=$(pick '^iPhone \d+ Pro Max$')
IPAD=$(pick '^iPad Pro 13')
[ -z "$IPAD" ] && IPAD=$(pick '^iPad Air 13')
echo "runtime $RUNTIME · small $SMALL · large $LARGE · iPad $IPAD"

{
  echo "runtime: $RUNTIME"
  echo "host: $(sysctl -n machdep.cpu.brand_string) · cpus: $(sysctl -n hw.ncpu) · $(xcodebuild -version 2>/dev/null | sed -n 1p)"
} > "$R/device.txt"

APP=$(ls -d ios/build-sim/Build/Products/*-iphonesimulator/Lumen.app | head -1)
XCTESTRUN=$(ls ios/build-sim/Build/Products/*.xctestrun | head -1)
echo "app: $APP · xctestrun: $XCTESTRUN"

first=1
for spec in "small:$SMALL" "large:$LARGE" "ipad:$IPAD"; do
  tag=${spec%%:*}; type=${spec#*:}
  [ -z "$type" ] && { echo "SKIP  $tag: no simulator type" | tee -a "$F"; continue; }
  UDID=$(xcrun simctl create "Lumen-$tag" "$type" "$RUNTIME") || { echo "SKIP  $tag: cannot create $type" | tee -a "$F"; continue; }
  NAME=$(xcrun simctl list devices | grep "$UDID" | sed 's/ (.*//' | xargs)
  xcrun simctl boot "$UDID"
  xcrun simctl bootstatus "$UDID" -b > /dev/null
  label="$tag · $(echo "$type" | sed 's/.*SimDeviceType\.//')"
  echo "device ($tag): $label" >> "$R/device.txt"

  if [ $first = 1 ]; then
    first=0
    mkdir -p "$PWD/sim-out"
    SIMCTL_CHILD_LUMEN_PERF=1 xcrun simctl spawn "$UDID" "$PWD/build-ios/lumen_tests" "$PWD/sim-out" | tee "$R/core-tests.txt"
    CT=$(tail -1 "$R/core-tests.txt")
    echo "$CT" | grep -q " 0 failed" && echo "PASS  Imaging core tests — $CT" >> "$F" || echo "FAIL  Imaging core tests — $CT" >> "$F"
  fi

  xcrun simctl install "$UDID" "$APP"
  for p in camera microphone photos photos-add; do xcrun simctl privacy "$UDID" grant "$p" app.lumen.camera || true; done
  # launch time (cold start until the process is up and the first frame is drawn)
  t0=$(python3 -c 'import time;print(int(time.time()*1000))')
  xcrun simctl launch "$UDID" app.lumen.camera > /dev/null
  sleep 6
  xcrun simctl io "$UDID" screenshot "$R/screens/$tag-00-launch.png" > /dev/null 2>&1
  xcrun simctl terminate "$UDID" app.lumen.camera > /dev/null 2>&1 || true

  mkdir -p "$PWD/$R/screens"
  TEST_RUNNER_LUMEN_SHOTS="$PWD/$R/screens" TEST_RUNNER_LUMEN_DEVICE="$tag" \
    xcodebuild test-without-building -xctestrun "$XCTESTRUN" -destination "id=$UDID" \
    -retry-tests-on-failure -test-iterations 2 \
    -resultBundlePath "$PWD/uitest-$tag.xcresult" > "uitest-$tag.log" 2>&1
  echo "--- $tag ($NAME) ---" >> "$F"
  grep -o 'LUMEN-UITEST .*' "uitest-$tag.log" | sed 's/^LUMEN-UITEST //' | awk '!seen[$0]++' >> "$F"
  grep -E "Executed [0-9]+ tests?" "uitest-$tag.log" | tail -1 | sed "s/^/      $tag: /" >> "$F"
  # a test case that still failed after its retry (e.g. the Simulator could not start the app)
  # is listed too, so a missing check never looks like a pass
  python3 - "uitest-$tag.log" >> "$F" <<'PY'
import re, sys
last = {}
for m in re.finditer(r"Test Case '-\[LumenCameraUITests\.LumenUITests (\w+)\]' (passed|failed)", open(sys.argv[1], errors="ignore").read()):
    last[m.group(1)] = m.group(2)
log = open(sys.argv[1], errors="ignore").read()
for name, st in last.items():
    if st == "failed":
        why = "the Simulator could not start the app" if re.search(name + r"\] : (Failed to launch|Failed to get background assertion)", log) else "see uitest-errors"
        print(f"FAIL  UI test {name} did not complete — {why}")
PY
  grep -E "error: -\[|Failed to|not hittable" "uitest-$tag.log" | sed 's#.*/LumenUITests.swift:#line #' | awk '!seen[$0]++' | head -25 > "$R/uitest-errors-$tag.txt" || true
  # screenshots: written by the test runner, or exported from the result bundle
  if ! ls "$R/screens/$tag-"0[1-9]*.png > /dev/null 2>&1; then
    mkdir -p "att-$tag"
    xcrun xcresulttool export attachments --path "uitest-$tag.xcresult" --output-path "att-$tag" > /dev/null 2>&1 || true
    python3 - "att-$tag" "$R/screens" "$tag" <<'PY'
import json, os, shutil, sys
src, dst, tag = sys.argv[1:4]
try: man = json.load(open(os.path.join(src, "manifest.json")))
except Exception: sys.exit()
for test in man:
    for a in test.get("attachments", []):
        name = a.get("suggestedHumanReadableName", a["exportedFileName"])
        base = name.split("_")[0] if "_" in name else name
        if not base.endswith(".png"): base += ".png"
        shutil.copy(os.path.join(src, a["exportedFileName"]), os.path.join(dst, base))
PY
  fi
  xcrun simctl shutdown "$UDID" > /dev/null 2>&1 || true
done

# keep the repository small: screenshots at most 900 px on the long side
for f in "$R"/screens/*.png; do [ -f "$f" ] && sips -Z 900 "$f" > /dev/null 2>&1; done
du -sh "$R/screens" || true
P=$(grep -c '^PASS' "$F" || true); FL=$(grep -c '^FAIL' "$F" || true)
echo "" >> "$F"
echo "SUMMARY: $P passed, $FL failed (Simulator: no camera; capture and image quality are tested on Android hardware and on device)" >> "$F"
cat "$F"
ls ~/Library/Logs/DiagnosticReports 2>/dev/null | grep -i lumen > "$R/crashes.txt" || true
echo "crash reports: $(wc -l < "$R/crashes.txt" | xargs)"
exit 0
