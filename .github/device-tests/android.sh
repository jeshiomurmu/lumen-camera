#!/usr/bin/env bash
# Feature-by-feature test of the real APK on an Android emulator. Every control is driven
# through the UI by its accessibility label; the app's own log (LumenPerf) confirms that the
# tap changed the camera state, and saved files are checked. Results: one line per feature,
# "PASS" / "FAIL" / "N/A" (not offered by the emulated camera), in functional.txt.
set -u
R=${LUMEN_RESULTS:-results/android}
T=.github/device-tests
mkdir -p "$R/screens"
F="$R/functional.txt"
: > "$F"
log() { echo "$*" | tee -a "$F"; }
PASS=0; FAILN=0; NA=0
check() {  # check "Feature" <0|1|2> "detail"   (0 pass, 1 fail, 2 n/a)
  case "$2" in
    0) PASS=$((PASS + 1)); log "PASS  $1 — $3" ;;
    2) NA=$((NA + 1)); log "N/A   $1 — $3" ;;
    *) FAILN=$((FAILN + 1)); log "FAIL  $1 — $3" ;;
  esac
}
adb wait-for-device
# phone profile (screen density) before anything is drawn
[ -n "${LUMEN_DENSITY:-}" ] && adb shell wm density "$LUMEN_DENSITY"
{
  [ -n "${LUMEN_PROFILE:-}" ] && echo "profile: $LUMEN_PROFILE"
  echo "device: $(adb shell getprop ro.product.model | tr -d '\r') · Android $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
  echo "screen: $(adb shell wm size | tr -d '\r' | awk '{print $NF}' | tail -1) · density $(adb shell wm density | tr -d '\r' | awk '{print $NF}' | tail -1) dpi"
  echo "abi: $(adb shell getprop ro.product.cpu.abi | tr -d '\r') · cpus: $(adb shell nproc | tr -d '\r') · RAM: $(adb shell cat /proc/meminfo | tr -d '\r' | awk '/MemTotal/ {printf "%.1f GB", $2/1048576}')"
  adb shell dumpsys media.camera 2>/dev/null | tr -d '\r' | python3 "$T/camera_info.py" || true
} > "$R/device.txt"
cat "$R/device.txt"
command -v ffprobe > /dev/null || (sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg > /dev/null) || true
pip install -q telemetry-parser > /dev/null 2>&1 || true

# ---- 1) imaging core tests, compiled with the NDK, on the device CPU -----------------------------
adb push build-android/lumen_tests /data/local/tmp/lumen_tests > /dev/null
adb shell chmod 755 /data/local/tmp/lumen_tests
adb shell "cd /data/local/tmp && rm -rf out && mkdir out && LUMEN_PERF=1 ./lumen_tests out" | tr -d '\r' | tee "$R/core-tests.txt"
CT=$(tail -1 "$R/core-tests.txt")
echo "$CT" | grep -q " 0 failed" && check "Imaging core tests" 0 "$CT" || check "Imaging core tests" 1 "$CT"

# ---- helpers ------------------------------------------------------------------------------------
dismiss() { adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1; }
shot() { adb exec-out screencap -p > "$R/screens/$1.png"; }
now_ms() { date +%s%3N; }
SIZE=$(adb shell wm size | tr -d '\r' | awk '{print $NF}')
W=${SIZE%x*}; H=${SIZE#*x}
dump() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml > /dev/null 2>&1; }
# centre of the element whose content-desc (or text) is $1 (exact match preferred, else prefix)
find_xy() {
  python3 - "$@" <<'PY'
import html, re, sys
want = sys.argv[1]
exact = len(sys.argv) > 2
try: xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except Exception: print(""); sys.exit()
best = None
for m in re.finditer(r'<node[^>]*>', xml):
    n = m.group(0)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not b: continue
    for attr in ('content-desc', 'text'):
        d = re.search(attr + r'="([^"]*)"', n)
        if not d or not d.group(1): continue
        desc = html.unescape(d.group(1))
        x1, y1, x2, y2 = map(int, b.groups())
        if desc == want:
            print(f"{(x1 + x2) // 2} {(y1 + y2) // 2}"); sys.exit()
        if not exact and best is None and desc.startswith(want):
            best = ((x1 + x2) // 2, (y1 + y2) // 2)
print(f"{best[0]} {best[1]}" if best else "")
PY
}
tapd() {
  for attempt in 1 2 3; do
    dump; XY=$(find_xy "$1")
    if [ -n "$XY" ]; then adb shell input tap $XY; sleep 0.4; return 0; fi
    sleep 0.8
  done
  echo "  (label not found: $1)" >> "$F"
  return 1
}
present() { dump; [ -n "$(find_xy "$1")" ]; }
tapd_scroll() {  # like tapd, scrolling the list up to 3 times for rows below the fold
  for k in 0 1 2 3 4 5 6; do
    dump; XY=$(find_xy "$1")
    if [ -n "$XY" ]; then adb shell input tap $XY; sleep 0.4; return 0; fi
    if [ $k -lt 3 ]; then adb shell input swipe $((W / 2)) $((H * 75 / 100)) $((W / 2)) $((H * 35 / 100)) 300
    else adb shell input swipe $((W / 2)) $((H * 35 / 100)) $((W / 2)) $((H * 75 / 100)) 300; fi
    sleep 0.8
  done
  echo "  (label not found: $1)" >> "$F"; return 1
}
swipe_on() {  # swipe_on "label" dx dy
  dump; XY=$(find_xy "$1"); [ -z "$XY" ] && return 1
  set -- $XY "$2" "$3"
  adb shell input swipe "$1" "$2" $(($1 + $3)) $(($2 + $4)) 350; sleep 0.5
}
perf_lines() { adb logcat -d -s LumenPerf:I | sed 's/.*LumenPerf: //'; }
perf_count() { perf_lines | grep -c "$1" || true; }
perf_wait() {   # perf_wait PATTERN N_BEFORE [timeout_s] -> prints the new line
  for i in $(seq 1 $(( ${3:-90} * 4 ))); do
    L=$(perf_lines | grep "$1" | sed -n "$(( $2 + 1 ))p")
    [ -n "$L" ] && { echo "$L"; return 0; }
    sleep 0.25
  done
  echo ""; return 1
}
state_after() {  # state_after PATTERN COMMAND... : runs the command, waits for a new state line
  local p="$1"; shift
  local n; n=$(perf_count "$p")
  "$@"
  perf_wait "$p" "$n" 6
}
count() { adb shell "ls /sdcard/DCIM/Lumen 2>/dev/null" | tr -d '\r' | grep -ciE "$1" || true; }
newest() { adb shell "ls -t /sdcard/DCIM/Lumen 2>/dev/null" | tr -d '\r' | grep -iE "$1" | head -1; }
shutter() { tapd "Shutter" || adb shell input tap $((W / 2)) $((H - H * 9 / 100)); }
take() {  # take KIND_PATTERN TIMEOUT -> perf line of the shot
  local n; n=$(perf_count "shot kind")
  shutter
  perf_wait "shot kind" "$n" "${2:-90}"
}
fg_app() { adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q app.lumen.camera; }
ensure_app() {  # brings the camera back if a step left the app (counted as a failure by that step)
  if ! fg_app; then
    log "      (app was not in front after: $1 — relaunching)"
    adb shell am start -n app.lumen.camera/.MainActivity > /dev/null; sleep 5; dismiss
  fi
}
MODE_ORDER="ASTRO PORTRAIT PHOTO VIDEO PRO PRO_VIDEO"
cur_mode() { perf_lines | grep -o "state mode=[A-Z_]*" | tail -1 | sed 's/state mode=//'; }
mode_idx() { local i=0; for m in $MODE_ORDER; do [ "$m" = "$1" ] && { echo $i; return; }; i=$((i + 1)); done; echo 2; }
mode_to() {  # mode_to PRO_VIDEO : tap the mode if it is on screen, else swipe the viewfinder towards it
  local want="$1" label="${1/_/ }"
  for t in 1 2 3 4 5 6; do
    local c; c=$(cur_mode); [ -z "$c" ] && c=PHOTO
    [ "$c" = "$want" ] && return 0
    dump; XY=$(find_xy "Mode $label" exact)
    if [ -n "$XY" ]; then adb shell input tap $XY
    else
      local d=$(( $(mode_idx "$want") - $(mode_idx "$c") ))
      if [ $d -gt 0 ]; then adb shell input swipe $((W * 3 / 4)) $((H * 40 / 100)) $((W / 4)) $((H * 40 / 100)) 200
      else adb shell input swipe $((W / 4)) $((H * 40 / 100)) $((W * 3 / 4)) $((H * 40 / 100)) 200; fi
    fi
    sleep 2.5
  done
  [ "$(cur_mode)" = "$want" ]
}
open_controls() { present "Hide controls" || tapd "Show controls"; sleep 0.5; }
close_controls() { present "Hide controls" && tapd "Hide controls"; sleep 0.4; }
settings_pick() {  # settings_pick "Section" "Row" "Option"
  tapd "Settings" && sleep 1.2 && tapd "Setting $1" && sleep 1 && tapd "Setting $2" && sleep 0.8 && tapd "Option $3"
  local r=$?
  sleep 0.6; tapd "Done"; sleep 1.5; dismiss
  return $r
}
settings_toggle() {  # settings_toggle "Section" "Row"
  tapd "Settings" && sleep 1.2 && tapd "Setting $1" && sleep 1 && tapd "Setting $2"
  local r=$?
  sleep 0.6; tapd "Done"; sleep 1.5
  return $r
}

fg_app() { adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q app.lumen.camera; }
# ---- 2) install, launch, resume -------------------------------------------------------------------
adb install -r -g app.apk 2>&1 | tail -1 | tee "$R/install.txt"
adb logcat -G 16M > /dev/null 2>&1 || true
adb logcat -c
LT=$(adb shell am start -W -n app.lumen.camera/.MainActivity | tr -d '\r' | grep TotalTime | awk '{print $2}')
sleep 8; dismiss
shot 01-launch
fg_app && check "Launch" 0 "cold start ${LT} ms" || check "Launch" 1 "not in front after launch"
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell am start -n app.lumen.camera/.MainActivity > /dev/null; sleep 6; dismiss
N=$(perf_count "session mode")
[ "$N" -ge 2 ] && check "Resume" 0 "camera session reopened ($N sessions)" || check "Resume" 1 "no new session after resume"
adb shell dumpsys gfxinfo app.lumen.camera reset > /dev/null

# ---- 3) photo (phone processing) ------------------------------------------------------------------
settings_pick "Photo" "Engine" "Phone processing (fastest)" && check "Settings: pick a value" 0 "Photo > Engine > Phone processing" \
  || check "Settings: pick a value" 1 "could not change engine"
for k in 1 2 3; do L=$(take shot 30); log "      photo $k: $L"; sleep 1; done
echo "$L" | grep -q "kind=isp" && check "Photo (instant)" 0 "$(echo "$L" | grep -oE 'shutter_free=[0-9]+ms saved=[0-9]+ms')" || check "Photo (instant)" 1 "$L"
N0=$(count jpg); t0=$(now_ms)
for i in 1 2 3 4 5; do adb shell input tap $((W / 2)) $((H - H * 9 / 100)); sleep 0.3; done
for i in $(seq 1 80); do [ "$(count jpg)" -ge $((N0 + 5)) ] && break; sleep 0.25; done
G=$(( $(count jpg) - N0 ))
[ "$G" -ge 5 ] && check "Rapid shots" 0 "5/5 saved within $(( $(now_ms) - t0 )) ms" || check "Rapid shots" 1 "$G/5 saved"
shot 02-photo
# what the camera actually delivered: keep a small copy of a saved photo, measure its detail
f=$(newest jpg); adb pull "/sdcard/DCIM/Lumen/$f" /tmp/sample.jpg > /dev/null 2>&1
CS=$(python3 - /tmp/sample.jpg "$R/camera-sample.jpg" <<'PY'
import sys
try:
    from PIL import Image, ImageOps, ImageStat
except ImportError:
    print("no PIL"); sys.exit()
raw = Image.open(sys.argv[1]); w, h = raw.size
orient = raw.getexif().get(0x0112, 1)
im = ImageOps.exif_transpose(raw)          # as a gallery shows it
g = im.convert("L"); st = ImageStat.Stat(g)
im.thumbnail((720, 720)); im.save(sys.argv[2], quality=85)
upright = "portrait" if im.height > im.width else "landscape"
print(f"{w}x{h} stored, EXIF orientation {orient}, shown {upright} · mean {st.mean[0]:.0f} · contrast (std) {st.stddev[0]:.1f}")
PY
)
echo "$CS" | grep -q "contrast" && check "Camera picture saved" 0 "$CS (copy: camera-sample.jpg)" || check "Camera picture saved" 1 "$CS"
# the phone is held upright, so the photo must open upright (portrait) in any gallery
echo "$CS" | grep -q "shown portrait" && check "Photo orientation (phone upright → portrait photo)" 0 "$(echo "$CS" | grep -o 'EXIF orientation [0-9]')" \
  || check "Photo orientation (phone upright → portrait photo)" 1 "$CS"

# ---- 4) control strip: aspect, exposure, timer, look, flash, night ------------------------------------
open_controls; shot 03-controls
for A in "3:4" "9:16" "1:1" "Full"; do
  present "Aspect $A" || tapd "Control aspect"
  tapd "Aspect $A"; sleep 2.5
  shot "04-aspect-${A/:/x}"
  L=$(take shot 30); sleep 0.6
  f=$(newest jpg); adb pull "/sdcard/DCIM/Lumen/$f" /tmp/a.jpg > /dev/null 2>&1
  read iw ih io < <(python3 $T/jpeginfo.py /tmp/a.jpg)
  ratio=$(python3 -c "print(f'{max($iw,$ih)/min($iw,$ih):.3f}')")
  want=$(python3 -c "print({'3:4':1.333,'9:16':1.778,'1:1':1.0}.get('$A', 0))")
  if [ "$A" = "Full" ]; then ok=$(python3 -c "print(1 if $ratio > 1.9 else 0)"); else ok=$(python3 -c "print(1 if abs($ratio - $want) < 0.02 else 0)"); fi
  [ "$ok" = 1 ] && check "Aspect $A" 0 "saved ${iw}x${ih} (long/short $ratio)" || check "Aspect $A" 1 "saved ${iw}x${ih} (long/short $ratio)"
done
tapd "Aspect 3:4"; sleep 2
tapd "Control exposure"; sleep 0.8
S=$(state_after "state ev=" swipe_on "Exposure dial" -160 0)
[ -n "$S" ] && check "Exposure dial" 0 "$S" || check "Exposure dial" 1 "no EV change"
shot 05-exposure
tapd "Control timer"; sleep 0.6; tapd "Timer 3 s"; sleep 0.5
dump; SXY=$(find_xy "Shutter")
n=$(perf_count "shot kind"); t0=$(now_ms); adb shell input tap $SXY; sleep 1.2; shot 06-timer-countdown
L=$(perf_wait "shot kind" "$n" 30); dt=$(( $(now_ms) - t0 ))
[ -n "$L" ] && [ "$dt" -ge 2900 ] && check "Self-timer 3 s" 0 "photo taken after $dt ms" || check "Self-timer 3 s" 1 "after $dt ms: $L"
tapd "Timer Off"; sleep 0.4
tapd "Control look"; sleep 0.6
if present "Look Mono"; then
  S=$(state_after "state look=" tapd "Look Mono"); sleep 1.5; shot 07-look-mono
  [ -n "$S" ] && check "Look (live colour effect)" 0 "$S" || check "Look (live colour effect)" 1 "no change"
  tapd "Look Natural"
else check "Look (live colour effect)" 2 "emulated camera offers no colour effects"; fi
if present "Control flash"; then
  tapd "Control flash"; sleep 0.5
  S=$(state_after "state flash=" tapd "Flash Torch"); [ -n "$S" ] && check "Flash / torch" 0 "$S" || check "Flash / torch" 1 "no change"
  tapd "Flash Off"
else check "Flash / torch" 2 "emulated camera has no flash"; fi
tapd "Control night"; sleep 0.5
S=$(state_after "state night=true" tapd "Night On"); sleep 3
L=$(take "shot kind" 90)
NL=$(perf_lines | grep "night captured" | tail -1)
echo "$L" | grep -qE "kind=(night-merge|raw-burst)" && check "Night (multi-frame)" 0 "$L · $NL" || check "Night (multi-frame)" 1 "$L $S $NL"
shot 08-night
tapd "Night Off"; sleep 2
close_controls

# ---- 5) focus, exposure lock, zoom -------------------------------------------------------------------
PX=$((W / 2)); PY=$((H * 40 / 100))
S=$(state_after "state focus=tap" adb shell input tap $PX $PY); sleep 0.6; shot 09-focus
[ -n "$S" ] && check "Tap to focus" 0 "$S" || check "Tap to focus" 1 "no focus"
S=$(state_after "state ev=" adb shell input swipe $PX $((PY + 200)) $PX $((PY - 100)) 500)
[ -n "$S" ] && check "Exposure slider (drag after tap)" 0 "$S" || check "Exposure slider (drag after tap)" 1 "no EV change"
S=$(state_after "state focus=lock" adb shell input swipe $PX $PY $PX $PY 900); sleep 1; shot 10-aeaf-lock
[ -n "$S" ] && check "AE/AF lock (long press)" 0 "$S" || check "AE/AF lock (long press)" 1 "no lock"
adb shell input tap $PX $PY; sleep 0.5
dump; Z=$(python3 -c "
import re;x=open('/tmp/ui.xml',errors='ignore').read();print(' '.join(sorted(set(re.findall(r'content-desc=\"Zoom ([^\"]+)\"',x)))))")
log "      zoom stops: $Z"
ZS=$(echo "$Z" | tr ' ' '\n' | grep -v '^1$' | grep -v wheel | head -1)
if [ -n "$ZS" ]; then
  S=$(state_after "state zoomStop=" tapd "Zoom $ZS"); [ -n "$S" ] && check "Zoom lens pills" 0 "$S" || check "Zoom lens pills" 1 "no change"
  tapd "Zoom 1"
else check "Zoom lens pills" 2 "single stop"; fi
ZR=$(perf_lines | grep -o "zoom=[0-9.]*-[0-9.]*" | tail -1)
if python3 -c "import sys; a,b='${ZR#zoom=}'.split('-'); sys.exit(0 if float(b) > float(a) + 0.05 else 1)" 2>/dev/null; then
  S=$(state_after "state zoom=" swipe_on "Zoom 1" -250 0); sleep 0.3; shot 11-zoom-wheel
  [ -n "$S" ] && check "Zoom wheel (drag)" 0 "$S (camera range ${ZR#zoom=}×)" || check "Zoom wheel (drag)" 1 "no zoom change (camera range ${ZR#zoom=}×)"
else
  shot 11-zoom-wheel
  check "Zoom wheel (drag)" 2 "this camera cannot zoom (range ${ZR#zoom=}×)"
fi
n=$(perf_count "state zoom")
adb shell input swipe $((PX - 60)) $PY $((PX + 60)) $PY 50 > /dev/null 2>&1   # (single finger: ignored)
check "Pinch zoom" 2 "adb cannot send two-finger gestures (pinch is wired to the same zoom call)"
tapd "Zoom 1"; sleep 1

# ---- 6) modes -----------------------------------------------------------------------------------------
S=$(state_after "state mode=" adb shell input swipe $((W * 3 / 4)) $PY $((W / 4)) $PY 250); sleep 2
[ -n "$S" ] && check "Swipe viewfinder to change mode" 0 "$S" || check "Swipe viewfinder to change mode" 1 "no change"
mode_to PORTRAIT; sleep 3; shot 12-portrait
open_controls; tapd "Control aperture" || true; sleep 0.5
S=$(state_after "state aperture=" swipe_on "Aperture dial" 120 0); shot 13-aperture
[ -n "$S" ] && check "Portrait aperture dial" 0 "$S" || check "Portrait aperture dial" 1 "no change"
close_controls
n=$(perf_count "portrait "); L=$(take "shot kind" 60); P=$(perf_wait "portrait " "$n" 60)
sleep 1; PF=$(newest PORTRAIT)
[ -n "$PF" ] && [ -n "$P" ] && check "Portrait (segmentation + background blur)" 0 "$P · $PF" || check "Portrait (segmentation + background blur)" 1 "$L | $P | file=$PF"
mode_to PRO; sleep 2; shot 14-pro
tapd "Pro EV"; sleep 0.5
S=$(state_after "state ev=" swipe_on "EV dial" -150 0); [ -n "$S" ] && check "Pro: EV" 0 "$S" || check "Pro: EV" 1 "no change"
tapd "Pro ISO"; sleep 0.5
if present "ISO dial"; then
  S=$(state_after "state pro" swipe_on "ISO dial" -150 0); [ -n "$S" ] && check "Pro: ISO" 0 "$S" || check "Pro: ISO" 1 "no change"
else check "Pro: ISO" 2 "camera does not allow manual ISO"; fi
tapd "Pro SPEED"; sleep 0.5
if present "Shutter dial"; then
  S=$(state_after "state pro" swipe_on "Shutter dial" -150 0); [ -n "$S" ] && check "Pro: shutter" 0 "$S" || check "Pro: shutter" 1 "no change"
else check "Pro: shutter" 2 "camera does not allow manual shutter"; fi
tapd "Pro FOCUS"; sleep 0.5
if present "Focus dial"; then
  S=$(state_after "state pro" swipe_on "Focus dial" -150 0); [ -n "$S" ] && check "Pro: manual focus" 0 "$S" || check "Pro: manual focus" 1 "no change"
else check "Pro: manual focus" 2 "fixed-focus camera"; fi
tapd "Pro WB"; sleep 0.5
S=$(state_after "state pro" swipe_on "White balance dial" -150 0); [ -n "$S" ] && check "Pro: white balance" 0 "$S" || check "Pro: white balance" 1 "no change"
shot 15-pro-dial
L=$(take "shot kind" 90); [ -n "$L" ] && check "Pro photo" 0 "$L" || check "Pro photo" 1 "no shot"
tapd "Pro presets"; sleep 1.2; shot 16-presets
if present "Presets sheet"; then check "Pro presets sheet" 0 "opens"; adb shell input keyevent KEYCODE_BACK; sleep 1
else check "Pro presets sheet" 1 "missing"; fi
ensure_app "presets"
settings_pick "Night sky" "Frames" "10" > /dev/null
mode_to ASTRO; sleep 4; shot 17-astro
L=$(take "shot kind" 240); sleep 1
echo "$L" | grep -q "kind=astro" && check "Night sky (astro stack)" 0 "$L" || check "Night sky (astro stack)" 1 "$L"

ensure_app "photo modes"
# ---- 7) video: 150 Mb/s, gyro log, recording, frame rates ----------------------------------------------
tapd "Settings" && sleep 1.2 && tapd "Setting Video" && sleep 1 && shot 18-settings-video
tapd "Setting Frame rate"; sleep 1; shot 19-frame-rates
dump; FR=$(python3 -c "
import re;x=open('/tmp/ui.xml',errors='ignore').read();print(', '.join(re.findall(r'content-desc=\"Option ([^\"]*fps[^\"]*)\"',x)))")
[ -n "$FR" ] && check "Frame-rate list (all camera rates)" 0 "$FR" || check "Frame-rate list (all camera rates)" 1 "empty"
tapd "Back"; sleep 0.8
tapd "Setting Bitrate"; sleep 1
tapd "Option 150 Mb/s" && check "Bitrate up to 150 Mb/s" 0 "selected" || check "Bitrate up to 150 Mb/s" 1 "option missing"
sleep 0.8
tapd "Setting Save gyro data (Gyroflow)" || { adb shell input swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 3 / 10)) 300; sleep 1; tapd "Setting Save gyro data (Gyroflow)"; }
sleep 0.6; tapd "Done"; sleep 1.5
mode_to VIDEO; sleep 4; shot 20-video
present "Video resolution" && check "Video quick format pills" 0 "resolution + fps pills shown" || check "Video quick format pills" 1 "missing"
M0=$(count mp4)
INJ="0.5:-0.25:1.0"
n=$(perf_count "^record ")
shutter; sleep 2; shot 21-recording
adb emu sensor set gyroscope $INJ > /dev/null 2>&1
sleep 2; adb emu sensor set gyroscope 0:0:0 > /dev/null 2>&1
sleep 2; shutter
REQ=$(perf_wait "^record " "$n" 10)
for i in $(seq 1 120); do [ "$(count mp4)" -gt "$M0" ] && break; sleep 0.25; done
v=$(newest mp4)
if [ -n "$v" ] && [ "$(count mp4)" -gt "$M0" ]; then
  adb pull "/sdcard/DCIM/Lumen/$v" "$R/video.mp4" > /dev/null
  P=$(ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,avg_frame_rate,bit_rate -of default=nw=1 "$R/video.mp4" 2>/dev/null | tr '\n' ' ')
  check "Video recording" 0 "$P · request: $REQ"
  sleep 2
  G=$(adb shell "ls -t /sdcard/Download/Lumen 2>/dev/null" | tr -d '\r' | grep '\.gcsv$' | head -1)
  if [ -n "$G" ]; then
    adb pull "/sdcard/Download/Lumen/$G" "$R/gyro.gcsv" > /dev/null
    DUR=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$R/video.mp4" 2>/dev/null || echo 0)
    GC=$(python3 $T/check_gcsv.py "$R/gyro.gcsv" "${DUR:-0}" "$INJ")
    echo "$GC" | sed 's/^/      /' >> "$F"
    echo "$GC" | grep -q "gyro samples read" && echo "$GC" | grep -qE "found in [1-9]" && check "Gyro data (Gyroflow .gcsv)" 0 "$(echo "$GC" | grep samples: | head -1)" \
      || check "Gyro data (Gyroflow .gcsv)" 1 "$(echo "$GC" | tr '\n' ' ')"
    head -c 600 "$R/gyro.gcsv" > "$R/gyro-head.txt"; rm -f "$R/gyro.gcsv"
  else check "Gyro data (Gyroflow .gcsv)" 1 "no .gcsv"; fi
else check "Video recording" 1 "no file"; fi
rm -f "$R/video.mp4"
S=$(state_after "Video" tapd "Video frame rate"); sleep 2
mode_to PRO_VIDEO; sleep 4; shot 22-pro-video
present "Pro SPEED" && check "Pro Video controls" 0 "shown" || check "Pro Video controls" 1 "missing"
mode_to PHOTO; sleep 3

ensure_app "video"
# ---- 8) switch camera ---------------------------------------------------------------------------------
if present "Switch camera"; then
  S=$(state_after "state flip" tapd "Switch camera"); sleep 3; shot 23-front
  n=$(perf_count "shot kind"); L=$(take "shot kind" 30)
  [ -n "$S" ] && [ -n "$L" ] && check "Switch camera (front)" 0 "front photo: $(echo "$L" | grep -oE 'kind=[a-z-]+')" || check "Switch camera (front)" 1 "$S $L"
  tapd "Switch camera"; sleep 3
else check "Switch camera (front)" 2 "no front camera"; fi

ensure_app "switch camera"
# ---- 9) gallery ---------------------------------------------------------------------------------------
tapd "Gallery"; sleep 2.5; shot 24-gallery
present "Gallery screen" && check "Gallery opens" 0 "in-app viewer" || check "Gallery opens" 1 "missing"
adb shell input swipe $((W / 4)) $((H / 2)) $((W * 3 / 4)) $((H / 2)) 250; sleep 1.5; shot 25-gallery-swipe
tapd "Details"; sleep 1.2; shot 26-gallery-details
present "Details sheet" && check "Gallery details (EXIF)" 0 "shown" || check "Gallery details (EXIF)" 1 "missing"
tapd "Done"; sleep 0.8
tapd "All captures"; sleep 2; shot 27-gallery-grid
dump; NG=$(grep -o 'content-desc="Item ' /tmp/ui.xml | wc -l)
[ "$NG" -gt 3 ] && check "Gallery grid" 0 "$NG thumbnails on screen" || check "Gallery grid" 1 "$NG items"
tapd "Item " ; sleep 1.5
B=$(adb shell "ls /sdcard/DCIM/Lumen | wc -l" | tr -d '\r')
tapd "Delete"; sleep 1; shot 28-delete-confirm; tapd "Delete"; sleep 2
A=$(adb shell "ls /sdcard/DCIM/Lumen | wc -l" | tr -d '\r')
[ "$A" -lt "$B" ] && check "Gallery delete" 0 "$B → $A files" || check "Gallery delete" 1 "$B → $A files"
tapd "Close gallery"; sleep 1.5
if present "Shutter"; then check "Gallery close" 0 "back to camera"
else present "Gallery screen" && adb shell input keyevent KEYCODE_BACK; check "Gallery close" 1 "close button did not return"; fi
ensure_app "gallery"

# ---- 10) settings pages ----------------------------------------------------------------------------------
tapd "Settings"; sleep 1.2; shot 30-settings
NP=0
for P in "Photo" "Video" "Portrait" "Cinema tools" "Viewfinder" "Night sky" "Shutter & feedback" "Cameras & lenses" "Hardware report" "About Lumen"; do
  if tapd_scroll "Setting $P"; then
    sleep 1; shot "31-settings-$(echo "$P" | tr ' &' '__')"
    tapd "Back" && NP=$((NP + 1)); sleep 0.8
  fi
done
tapd_scroll "Setting Viewfinder"; sleep 0.8
for O in "Grid" "Level" "Histogram"; do tapd "Setting $O"; sleep 0.3; done
tapd "Done"; sleep 2; shot 32-overlays
[ "$NP" = 10 ] && check "Settings pages" 0 "10/10 sections open and return" || check "Settings pages" 1 "$NP/10 sections"
ensure_app "settings"
settings_toggle "Viewfinder" "Grid" > /dev/null; settings_toggle "Viewfinder" "Level" > /dev/null; settings_toggle "Viewfinder" "Histogram" > /dev/null

# ---- 11) smoothness of everything above --------------------------------------------------------------------
adb shell dumpsys gfxinfo app.lumen.camera | tr -d '\r' > /tmp/gfx.txt
log "      frames: $(grep -m1 'Total frames rendered' /tmp/gfx.txt | awk -F': ' '{print $2}') rendered, janky $(grep -m1 'Janky frames:' /tmp/gfx.txt | awk -F': ' '{print $2}'), 50th $(grep -m1 '50th percentile' /tmp/gfx.txt | awk -F': ' '{print $2}'), 90th $(grep -m1 '90th percentile' /tmp/gfx.txt | awk -F': ' '{print $2}')"
BL=$(adb logcat -d | grep -c 'contention with owner main.*CameraDeviceImpl' || true)
[ "$BL" = 0 ] && check "UI thread never blocked by the camera" 0 "0 stalls" || check "UI thread never blocked by the camera" 1 "$BL stalls"

ensure_app "smoothness"
# ---- 12) screen sizes -------------------------------------------------------------------------------------
resize() { adb shell wm size "$1"; adb shell wm density "$2"; sleep 5; dismiss; }
resize 720x1280 320;  shot 40-small-phone-360x640dp
present "Shutter" && check "Layout: small phone (360×640 dp)" 0 "camera controls reachable" || check "Layout: small phone (360×640 dp)" 1 "shutter missing"
resize 1600x2560 320; shot 41-tablet-portrait-800x1280dp
present "Shutter" && check "Layout: tablet portrait (800×1280 dp)" 0 "ok" || check "Layout: tablet portrait (800×1280 dp)" 1 "shutter missing"
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 5; dismiss
shot 42-tablet-landscape
present "Shutter" && check "Layout: tablet landscape (side rail)" 0 "ok" || check "Layout: tablet landscape (side rail)" 1 "shutter missing"
tapd "Settings"; sleep 1.2; shot 43-tablet-settings; tapd "Done"; sleep 1
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset
[ -n "${LUMEN_DENSITY:-}" ] && adb shell wm density "$LUMEN_DENSITY"
sleep 4

# ---- wrap up ------------------------------------------------------------------------------------------------
perf_lines > "$R/perf.txt"
adb shell ls -la /sdcard/DCIM/Lumen 2>&1 | tr -d '\r' > "$R/saved-files.txt"
adb logcat -d | grep -iE "lumen|AndroidRuntime|FATAL" | grep -v AccessibilityNodeInfoDumper | tail -300 > "$R/logcat.txt"
CR=$(grep -c "FATAL EXCEPTION" "$R/logcat.txt" || true)
[ "$CR" = 0 ] && check "No crashes" 0 "0 fatal exceptions in the whole run" || check "No crashes" 1 "$CR fatal exceptions"
log ""
log "SUMMARY: $PASS passed, $FAILN failed, $NA not applicable on the emulator"
exit 0
