#!/usr/bin/env python3
"""C2C player 0.1.0 smoke test on an API 34 emulator: install, library, packs (download the 4 engine/dict packs from
the live catalog), import the 12 real units + the sample unit through the debug import path, open every unit in the
reader (crash check), sentence panel (offline + online translation, pronunciation test), word panel, exercises
(check), sample HTML exam (submit), dark mode. Exits 1 on a crash."""
import json, os, re, subprocess, sys, time, glob, xml.etree.ElementTree as ET
OUT = "shots"; os.makedirs(OUT, exist_ok=True)
PKG = "com.sivr.c2c"
LOG = open(f"{OUT}/log.txt", "w")
def log(*a):
    s = " ".join(str(x) for x in a); print(s, flush=True); LOG.write(s + "\n"); LOG.flush()
def sh(cmd, timeout=180):
    try: r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired: log("TIMEOUT:", cmd); return ""
    return r.stdout + r.stderr
def adb(c, **k): return sh("adb " + c, **k)
def shot(name):
    subprocess.run(f"adb exec-out screencap -p > {OUT}/{name}.png", shell=True, timeout=60); log("shot", name)
def dump():
    for i in range(3):
        adb("shell rm -f /sdcard/ui.xml"); adb("shell uiautomator dump /sdcard/ui.xml", timeout=30)
        x = adb("exec-out cat /sdcard/ui.xml").strip()
        if x.startswith("<?xml"):
            try:
                root = ET.fromstring(x)
                w = [n for n in root.iter("node") if n.get("text") in ("Wait", "Close app") ]
                if any("isn't responding" in (n.get("text") or "") for n in root.iter("node")) and w:
                    b = list(map(int, re.findall(r"\d+", w[0].get("bounds")))); adb(f"shell input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(2); continue
                return root
            except Exception: pass
        time.sleep(2)
    return None
def find(root, text=None, contains=None):
    if root is None: return None
    for n in root.iter("node"):
        t = n.get("text") or ""; d = n.get("content-desc") or ""
        if text and t != text and d != text: continue
        if contains and contains not in t and contains not in d: continue
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        return ((x1 + x2) // 2, (y1 + y2) // 2)
    return None
def count(root, contains):
    return 0 if root is None else sum(1 for n in root.iter("node") if contains in (n.get("text") or ""))
def tap(p, label=""):
    if p is None: log("tap: not found", label); return False
    adb(f"shell input tap {p[0]} {p[1]}"); log("tap", label, p); return True
def swipe_up(): adb("shell input swipe 540 1700 540 500 400"); time.sleep(1.2)
def alive():
    return adb(f"shell pidof {PKG}").strip() != ""
crashes = []
def check_crash(where):
    c = adb("logcat -d -b crash", timeout=60)
    if PKG in c and "FATAL" in c:
        crashes.append(where); log("CRASH at", where); log(c[-4000:])
        adb("logcat -b crash -c")
        return True
    return False
def start(extras=""):
    adb(f"shell am start -W -n {PKG}/.MainActivity {extras}"); time.sleep(3)

adb("logcat -c"); adb("logcat -b crash -c")
log(adb("install -r -g ci/apk/c2c.apk", timeout=300))
adb(f"shell pm grant {PKG} android.permission.RECORD_AUDIO")
adb("shell settings put system screen_off_timeout 1800000")
start(); time.sleep(5)
shot("01_library_first_run"); check_crash("launch")
start("--es tab packs"); time.sleep(2); shot("02_packs")

# engines + dictionaries from the live catalog
start("--ez download_all true --es tab packs")
t0 = time.time()
while time.time() - t0 < 900:
    time.sleep(20)
    r = dump(); n = count(r, "نصب‌شده")
    log("installed engine/dict packs:", n, "after", int(time.time() - t0), "s")
    if n >= 4: break
    if int(time.time() - t0) % 120 < 20: shot(f"02b_packs_progress_{int(time.time()-t0)}")
shot("03_packs_installed"); check_crash("downloads")

# book packs (the private release's zips) + the sample unit through the debug import path
ext = f"/sdcard/Android/data/{PKG}/files/import"
adb(f"shell mkdir -p {ext}")
for z in sorted(glob.glob("ci/data/*.zip")): adb(f"push {z} {ext}/")
start("--ez import_ext true --es tab book"); time.sleep(8)
log(adb("logcat -d -s C2C:I C2C:E", timeout=60)[-2000:])
shot("04_library_units"); swipe_up(); shot("04b_library_units_scrolled")
check_crash("import")

# every unit: open, scroll through, back
units = sorted(json.load(open(f))["id"] for f in glob.glob("ci/data/unit-*.json"))
for u in units:
    start(f"--es open_unit {u}"); time.sleep(5)
    top = adb("shell dumpsys activity activities | grep -m1 topResumedActivity")
    ok = "ReaderActivity" in top
    if u in ("unit-01", "unit-07"): shot(f"05_reader_{u}")
    for i in range(6): adb("shell input swipe 540 1900 540 300 150"); time.sleep(0.4)
    if u == "unit-01": shot(f"05b_reader_{u}_scrolled")
    c = check_crash(f"reader {u}")
    log("reader", u, "open:", ok, "crash:", c)
    adb("shell input keyevent 4"); time.sleep(1)

# sentence panel (offline Bergamot, then online), pronunciation test
start("--es open_unit unit-01 --es auto sentence"); time.sleep(12)
shot("06_sentence_panel_offline"); check_crash("sentence panel")
r = dump(); tap(find(r, contains="آنلاین"), "online"); time.sleep(6); shot("06b_sentence_panel_online")
r = dump(); tap(find(r, text="آزمون تلفظ"), "pron test"); time.sleep(4); shot("06c_pron_listening")
time.sleep(18); shot("06d_pron_result"); check_crash("pronunciation")
adb("shell input keyevent 4"); time.sleep(1); adb("shell input keyevent 4"); time.sleep(1)

# word panel
start("--es open_unit unit-01 --es auto word"); time.sleep(8)
shot("07_word_panel"); swipe_up(); shot("07b_word_panel_senses"); check_crash("word panel")
adb("shell input keyevent 4"); time.sleep(1); adb("shell input keyevent 4"); time.sleep(1)

# exercises: first exercise of unit-01, answer nothing -> check; sample unit exercises
u1 = json.load(open("ci/data/unit-01.json"))
exs = [b["id"] for s in u1["sections"] for b in s["blocks"] if b["type"] == "exercise"]
start(f"--es open_unit unit-01 --es auto scroll:{exs[0]}"); time.sleep(6)
shot("08_exercise")
r = dump()
for n in (r.iter("node") if r is not None else []):
    if n.get("class", "").endswith("RadioButton"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); adb(f"shell input tap {(x1+x2)//2} {(y1+y2)//2}"); time.sleep(0.5); break
r = dump(); tap(find(r, text="بررسی"), "check"); time.sleep(2); shot("08b_exercise_checked")
r = dump(); tap(find(r, text="نمایش پاسخ"), "show answer"); time.sleep(2); shot("08c_exercise_answer")
check_crash("exercise"); adb("shell input keyevent 4"); time.sleep(1)
su = json.load(open("ci/data/unit-00.json"))
for exid in ("u00-p1-ex-c", "u00-p1-ex-d", "u00-p1-ex-f"):
    start(f"--es open_unit unit-00 --es auto scroll:{exid}"); time.sleep(5)
    r = dump(); tap(find(r, text="بررسی") or find(r, text="پاسخ نمونه"), "check"); time.sleep(2)
    shot(f"09_sample_{exid}"); check_crash(f"sample {exid}"); adb("shell input keyevent 4"); time.sleep(1)

# HTML exam
start("--ez sample_exam true --es tab exams"); time.sleep(4); shot("10_exams_list")
start("--ez open_exam true --es tab exams"); time.sleep(8); shot("10b_exam_running")
r = dump(); tap(find(r, contains="b. 12"), "q1"); time.sleep(0.5)
r = dump(); tap(find(r, text="Submit"), "submit"); time.sleep(3); shot("10c_exam_submitted")
check_crash("exam"); adb("shell input keyevent 4"); time.sleep(1); adb("shell input keyevent 4"); time.sleep(1)
start("--es tab exams"); time.sleep(2); shot("10d_exams_results")

# settings + dark mode
start("--es tab settings"); time.sleep(2); shot("11_settings")
adb("shell cmd uimode night yes"); time.sleep(3)
start("--es tab book"); time.sleep(3); shot("12_dark_library")
start("--es open_unit unit-02"); time.sleep(5); shot("12b_dark_reader")
start("--es open_unit unit-02 --es auto sentence"); time.sleep(10); shot("12c_dark_sentence")
adb("shell cmd uimode night no")
check_crash("dark")

lc = adb("logcat -d", timeout=120)
open(f"{OUT}/logcat.txt", "w").write(lc)
log("CRASHES:", crashes)
sys.exit(1 if crashes else 0)
