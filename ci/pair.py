"""Two emulators run the real app: connect by typing the code, share over the internet, then over Bluetooth alone, then after being apart."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
P = "com.ab0x.qaema"; A, B = "emulator-5554", "emulator-5556"; D = [A, B]; NAME = {A: "sara", B: "omar"}; os.makedirs("shots", exist_ok=True)
out = open("shots/result.txt", "w"); failed = []
def say(*a): print(*a, flush=True); print(*a, file=out, flush=True)
def adb(d, *a, raw=False):
    try: r = subprocess.run(["adb", "-s", d, *a], capture_output=True, timeout=90).stdout
    except subprocess.TimeoutExpired: r = b""
    return r if raw else r.decode(errors="ignore")
def sh(d, c): return adb(d, "shell", c)
def pic(name, who=D):
    for d in who: open(f"shots/{name}_{NAME[d]}.png", "wb").write(adb(d, "exec-out", "screencap", "-p", raw=True))
def nodes(d):
    for _ in range(5):
        sh(d, "uiautomator dump /sdcard/u.xml"); x = sh(d, "cat /sdcard/u.xml")
        try: root = ET.fromstring(x[x.index("<?xml"):])
        except Exception: time.sleep(1); continue
        r = []
        for n in root.iter("node"):
            b = list(map(int, re.findall(r"-?\d+", n.get("bounds")))); r.append((n.get("text") or "", n.get("content-desc") or "", b, n.get("checked") == "true"))
        return r
    return []
def find(d, label, last=False):
    hit = [b for t, c, b, _ in nodes(d) if label in (t, c) or (label.endswith("*") and (t.startswith(label[:-1]) or c.startswith(label[:-1])))]
    return (hit[-1] if last else hit[0]) if hit else None
def tap(d, label, last=False, scroll=True):
    for k in range(6):
        wait = find(d, "Wait") or find(d, "Close app")
        if wait: sh(d, f"input tap {(wait[0]+wait[2])//2} {(wait[1]+wait[3])//2}"); time.sleep(3); continue
        b = find(d, label, last)
        if b: sh(d, f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1.2); return True
        if scroll and k > 1: sh(d, "input swipe 500 1500 500 900 200")
        time.sleep(1.5)
    say("   not found:", label, "on", NAME[d], [t or c for t, c, _, _ in nodes(d) if t or c][:30]); return False
def sees(d, label, secs):
    t = time.time()
    while time.time() - t < secs:
        if find(d, label): return round(time.time() - t, 1)
        time.sleep(.7)
    return None
def check(what, ok, must=True):
    """ok is a yes or no, or the seconds it took, where None means it never came."""
    good = ok is True or (isinstance(ok, (int, float)) and not isinstance(ok, bool))
    say(("PASS " if good else ("FAIL " if must else "MISS ")) + what + (f" ({ok} s)" if isinstance(ok, float) else ""))
    if must and not good: failed.append(what)
def add(d, *items):
    tap(d, "Add an item", scroll=False)
    for i in items: sh(d, f"input text '{i.replace(' ', '%s')}'"); sh(d, "input keyevent 66"); time.sleep(.6)
def log(d): return [l for l in adb(d, "logcat", "-d", "-s", "Qaema").splitlines() if "Qaema" in l]
def start(d, *x): sh(d, f"am start -W -n {P}/.MainActivity " + " ".join(x)); time.sleep(2)

for d in D:
    adb(d, "install", "-r", "app-release.apk"); sh(d, "cmd bluetooth_manager enable"); sh(d, "settings put global hide_error_dialogs 1"); sh(d, "cmd uimode night no"); sh(d, "settings put secure show_ime_with_hard_keyboard 0")
    for p in "CAMERA BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT POST_NOTIFICATIONS".split(): sh(d, f"pm grant {P} android.permission.{p}")
    adb(d, "logcat", "-c")
start(A); start(B); time.sleep(12); pic("01_first", [A])
tap(A, "Shopping"); pic("02_empty", [A]); add(A, "Milk", "Eggs", "Brown bread", "Rice"); time.sleep(1); pic("03_items", [A]); check("typing four items", find(A, "Rice") is not None)
sh(A, "input keyevent 4"); time.sleep(1)
if not find(A, "Share lists"): sh(A, "input keyevent 4"); time.sleep(1)
tap(A, "Share lists"); time.sleep(4); pic("04_code", [A]); code = next((t for t, _, _, _ in nodes(A) if re.fullmatch(r"[0-9A-Z]{4} [0-9A-Z]{4} [0-9A-Z]{4}", t)), ""); check("a code is shown", bool(code))
def named(d, n):
    for _ in range(4):
        if not tap(d, "Your name", True): return
        sh(d, "input keyevent 123 " + "67 " * 30); sh(d, f"input text {n}"); time.sleep(1)
        if find(d, n): sh(d, "input keyevent 66"); time.sleep(1); return
    say("   could not type the name", n)
named(A, "Sara")
tap(B, "Share lists"); tap(B, "Scan their code"); time.sleep(3); named(B, "Omar"); sh(B, "input swipe 500 900 500 1700 200"); time.sleep(1)
tap(B, "Their code", True); sh(B, "input text AAAABBBBCCCC"); sh(B, "input keyevent 66"); time.sleep(1); check("a wrong code is refused", find(B, "That code is not right*") is not None); pic("05_wrong", [B])
tap(B, "Their code", True); sh(B, "input keycombination 113 29"); sh(B, "input keyevent 67"); sh(B, f"input text {code.replace(' ', '').lower()}"); tap(B, "Connect", scroll=False)
check("B connects", sees(B, "Connected to Sara", 60)); check("A notices by itself", sees(A, "Connected to Omar", 40)); pic("06_connected")
for d in D: tap(d, "Open lists")
if not find(A, "Lists"): tap(A, "Back")
if not find(B, "Lists"): tap(B, "Back")
n = {d: sum(t == "Shopping" for t, _, _, _ in nodes(d)) for d in D}; check(f"one Shopping list on each, not two {list(n.values())}", all(v == 1 for v in n.values()))
for d in D: tap(d, "Shopping")
check("B sees A's items", sees(B, "Brown bread", 20)); pic("07_shared")
tap(B, "Milk"); check("A sees B's tick", sees(A, "Ticked (1)", 30)); add(B, "Olive oil"); check("A sees B's item", sees(A, "Olive oil", 30)); time.sleep(4); check("A knows B has everything", sees(A, "Omar has everything", 20)); sh(B, "input keyevent 111"); pic("08_both_ways")
used = {k: any(f"by {k}" in l for d in D for l in log(d)) for k in ("RELAY", "BLUETOOTH", "WIFI")}; say("paths used so far:", used); check("the internet path works", used["RELAY"])

def order(d): return [t for t, _, _, _ in nodes(d) if t in ("Eggs", "Brown bread", "Rice", "Olive oil")]
def pull(x, y, to, wait=0.0, hold=0.0, shot=None):
    """A finger: down, perhaps a pause, a move in steps, perhaps a hold, up."""
    sh(A, f"input motionevent DOWN {x} {y}"); time.sleep(wait)
    for k in range(1, 13): sh(A, f"input motionevent MOVE {x} {y + (to-y)*k//12}")
    time.sleep(hold); shot and pic(shot, [A]); sh(A, f"input motionevent UP {x} {to}")
def drag(what, to, dy, want):
    x, y = find(A, what), find(A, to); pull(x[0]+60, (x[1]+x[3])//2, (y[1]+y[3])//2+dy, 1.5); time.sleep(5); a, b = order(A), order(B); time.sleep(3); c = order(A); check(f"dragging {what}: {a}", a == b == c == want)
drag("Olive oil", "Eggs", -40, ["Olive oil", "Eggs", "Brown bread", "Rice"]); drag("Olive oil", "Brown bread", 40, ["Eggs", "Brown bread", "Olive oil", "Rice"]); drag("Rice", "Brown bread", -40, ["Eggs", "Rice", "Brown bread", "Olive oil"])
x, y = find(A, "Move Olive oil"), find(A, "Eggs"); cx = (x[0]+x[2])//2; sh(A, f"input swipe {cx} {(x[1]+x[3])//2} {cx} {(y[1]+y[3])//2-40} 1200"); time.sleep(6); a, b = order(A), order(B); check(f"the grip moves an item without holding first: {a}", a == b == ["Olive oil", "Eggs", "Rice", "Brown bread"])
def tall(): x, y = find(A, "Olive oil"), find(A, "Eggs"); return y[1] - x[1] if x and y else 0
def look(*acts):
    """Opens the panel, taps along the sliders (label, part of the way) or on a word, and closes it. The list can only be measured once it is closed."""
    tap(A, "More"); tap(A, "Text and spacing"); time.sleep(1)
    for w in acts:
        b = find(A, w[0], True)
        if b: sh(A, f"input tap {int(b[0]+(b[2]-b[0])*w[1])} {(b[1]+b[3])//2}"); time.sleep(1)
        else: say("   no", w[0])
    pic("08_look_" + "_".join(w[0].split()[-1].lower() for w in acts), [A]); sh(A, "input keyevent 4"); time.sleep(1.5); return tall()
h1 = tall(); pic("08_grip", [A]); h2 = look(("Spacing", .02)); say("   after a tap at the far left:", h2); h2 = look(("Spacing", .1)); say("   after a tap further in:", h2)
tap(A, "More"); tap(A, "Text and spacing"); time.sleep(1); b = find(A, "Spacing", True); w = b[2]-b[0]; sh(A, f"input swipe {b[0]+w*6//10} {(b[1]+b[3])//2} {b[0]+4} {(b[1]+b[3])//2} 900"); time.sleep(1); pic("08_look_slid", [A]); check("sliding to the edge does not close the panel", find(A, "Reset") is not None); sh(A, "input keyevent 4"); time.sleep(1.5); h2 = tall(); h3 = look(("Text size", .8), ("Green", .5)); check(f"spacing shrinks rows and text size grows them {h1, h2, h3}", 0 < h2 < h1 < h3)
h4 = look(("Text size", .32)); sh(A, f"am force-stop {P}"); start(A); time.sleep(3)
if not find(A, "Olive oil"): tap(A, "Shopping")
h5 = tall(); check(f"the look is remembered {h4, h5}", h4 == h5 != h1); pic("08_reopened", [A]); h6 = look(("Reset", .5)); check(f"reset brings the normal look back {h1, h6}", h6 == h1)
tap(A, "Edit item Rice"); tap(A, "Delete"); pic("08_deleted", [A]); u = find(A, "Undo"); check("deleting offers undo", u is not None and find(A, "Edit item Rice") is None); gone = find(B, "Rice") is None
if u: sh(A, f"input tap {(u[0]+u[2])//2} {(u[1]+u[3])//2}")
check("deleting reaches B", gone); check("undo reaches B", sees(B, "Rice", 15))

if "[quick]" in os.environ.get("NOTE", ""):
    start(A, "-a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT", "$'" + "\\n".join(f"n{i}" for i in range(1, 31)) + "'"); time.sleep(2); tap(A, "Shopping", True); time.sleep(3); [sh(A, "input swipe 500 900 500 1900 150") for _ in range(5)]; time.sleep(1); g = find(A, "Move Olive oil"); bar = find(A, "Add an item"); pull((g[0]+g[2])//2, (g[1]+g[3])//2, bar[1]-90, hold=7, shot="20_dragging_far"); time.sleep(4); pic("20_dragged_far", [A]); seen = [t for t, _, _, _ in nodes(A)]; check("dragging far scrolls to the end", "Olive oil" in seen and "n30" in seen)
    g = find(A, "Move Olive oil"); pull((g[0]+g[2])//2, (g[1]+g[3])//2, find(A, "Shopping")[3]+170, hold=8, shot="20_back_up"); time.sleep(4); seen = [t for t, _, _, _ in nodes(A)]; check("and back up to the start", "Olive oil" in seen and "Eggs" in seen)
    x = find(A, "n1"); sh(A, f"input motionevent DOWN {x[0]+30} {(x[1]+x[3])//2}"); time.sleep(1.5); sh(A, f"input motionevent UP {x[0]+30} {(x[1]+x[3])//2}"); time.sleep(2); check("holding without moving does not tick", find(A, "Move n1") is not None)
    sh(A, "input swipe 500 1600 500 900 200"); time.sleep(2); check("swiping still scrolls", find(A, "Eggs") is None)
    say("FAILED: " + "; ".join(failed) if failed else "ALL PASSED (quick)"); out.close(); sys.exit(1 if failed else 0)
say("-- no internet: Wi-Fi and mobile data off, Bluetooth only")
for d in D: sh(d, "svc wifi disable"); sh(d, "svc data disable")
time.sleep(12)
for d in D: adb(d, "logcat", "-c")
add(A, "Dates"); check("Bluetooth only: B sees A's item", sees(B, "Dates", 60)); add(B, "Coffee"); check("Bluetooth only: A sees B's item", sees(A, "Coffee", 60)); pic("09_bluetooth")
say("   ", [l[-60:] for l in log(B)][-4:])

say("-- apart: no connection of any kind")
for d in D: sh(d, "cmd bluetooth_manager disable")
time.sleep(10); add(A, "Honey", "Tea"); add(B, "Tea", "Soap"); tap(A, "Eggs"); time.sleep(1); check("nothing crosses while apart", find(A, "Soap") is None); pic("10_apart")
for d in D: sh(d, "svc wifi enable"); sh(d, "svc data enable")
check("back online: A gets Soap", sees(A, "Soap", 90)); check("back online: B gets Honey", sees(B, "Honey", 60)); time.sleep(3)
tea = {d: sum(t == "Tea" for t, _, _, _ in nodes(d)) for d in D}; check(f"Tea written on both is there once {list(tea.values())}", all(v == 1 for v in tea.values())); pic("11_together")

say("-- never open at the same time")
for d in D: sh(d, "cmd bluetooth_manager disable")
sh(B, f"am force-stop {P}"); add(A, "Lemons"); check("A says it is waiting online", sees(A, "Sent. Omar*", 30)); pic("12_sent", [A]); sh(A, f"am force-stop {P}"); time.sleep(3); start(B); check("B gets it with A closed", sees(B, "Lemons", 60)); pic("13_fetched", [B])

say("-- app closed, staying connected")
start(A); sees(B, "Sara has everything", 30); tap(B, "Sara*")
pic("14_sharing", [B]); tap(B, "Stay connected"); time.sleep(1); pic("15_stay", [B]); sh(B, "input keyevent 3"); time.sleep(20); add(A, "Apples", "Bananas"); time.sleep(8); sh(B, "cmd statusbar expand-notifications"); time.sleep(3)
check("B is told while the app is closed", sees(B, "Sara added to Shopping", 25)); pic("16_note", [B]); sh(B, "cmd statusbar collapse")

say("-- Arabic, dark, details")
for d in D: sh(d, f"cmd locale set-app-locales {P} --user 0 --locales ar"); 
time.sleep(3); sh(A, "cmd uimode night yes"); start(A); start(B); time.sleep(3)
ar = "$'حليب\\nخبز أسمر\\nطماطم ٢ كيلو\\nزيت زيتون'"
start(A, "-a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT", ar); time.sleep(2); pic("17_ar_add", [A]); tap(A, "Shopping", True); time.sleep(5); tap(B, "رجوع"); tap(B, "Shopping"); sh(B, "input swipe 500 1700 500 700 250"); time.sleep(1); check("Arabic items reach B", sees(B, "خبز أسمر", 40)); pic("18_ar_list")
tap(A, "تعديل الغرض خبز أسمر"); time.sleep(1); pic("19_ar_edit", [A]); sh(A, "input keyevent 4"); time.sleep(1)
if find(A, "تعديل الغرض"): sh(A, "input keyevent 4")
time.sleep(1); tap(A, "رجوع"); time.sleep(1); pic("20_ar_home", [A])
if "[long]" in os.environ.get("NOTE", ""):
    say("-- app closed, not staying connected: the periodic check"); sh(B, f"cmd locale set-app-locales {P} --user 0 --locales en"); time.sleep(2); start(B); tap(B, "Back"); tap(B, "Sara*"); tap(B, "Stay connected"); sh(B, "cmd statusbar expand-notifications"); time.sleep(1); tap(B, "Clear all", scroll=False); sh(B, "cmd statusbar collapse"); sh(B, "input keyevent 3"); time.sleep(25); say("   B connected after closing:", "remoteMessaging" in sh(B, f"dumpsys activity services {P}"))
    start(A); tap(A, "Shopping"); tap(A, "أضف غرضًا", scroll=False); sh(A, "input text Figs"); sh(A, "input keyevent 66"); t = time.time(); told = False
    while time.time() - t < 1250 and not told: time.sleep(20); told = "Figs" in sh(B, "dumpsys notification --noredact")
    check(f"B is told by the periodic check after {round((time.time()-t)/60, 1)} min", told); sh(B, "cmd statusbar expand-notifications"); time.sleep(2); pic("21_periodic", [B])
# In a list longer than the screen, ticking the row at the top must not make the page jump, on either phone.
start(A, "-a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT", "$'" + "\\n".join(f"n{i}" for i in range(1, 21)) + "'"); time.sleep(2); tap(A, "Shopping", True); time.sleep(4)
for d in D:
    if not find(d, "المزيد"): tap(d, "Shopping")
    for _ in range(5): sh(d, "input swipe 500 900 500 1900 150")
time.sleep(2)
def tops(d): return [t for t, _, b, _ in nodes(d) if t in ("Brown bread", "Olive oil", "Rice", "Dates", "Coffee", "Honey", "Tea")]
was = {d: tops(d) for d in D}; sh(B, "cmd statusbar collapse"); tap(A, was[A][0], scroll=False); time.sleep(5); now = {d: tops(d) for d in D}; pic("20_top_ticked"); say("   ", was, now)
check("ticking the top item leaves both pages where they were", all(len(was[d]) > 3 and now[d] == was[d][1:] for d in D))
first = now[A][0]; g = find(A, "نقل " + first); bar = find(A, "أضف غرضًا"); cx, cy = (g[0]+g[2])//2, (g[1]+g[3])//2; pull(cx, cy, bar[1]-90, hold=7, shot="20_dragging_far"); time.sleep(5); seen = [t for t, _, _, _ in nodes(A)]; pic("20_dragged_far", [A]); check(f"dragging to the edge scrolls on to the end of a long list ({first})", first in seen and "n20" in seen)
crash = {NAME[d]: adb(d, "logcat", "-d", "-b", "crash") for d in D}
for n, c in crash.items(): open(f"shots/crash_{n}.txt", "w").write(c)
check("no crashes", not any(P in c for c in crash.values()))
for d in D: open(f"shots/log_{NAME[d]}.txt", "w").write("\n".join(l for l in adb(d, "logcat", "-d").splitlines() if re.search(r"Qaema|ab0x|FATAL", l))[-30000:])
say("FAILED: " + "; ".join(failed) if failed else "ALL PASSED"); out.close(); sys.exit(1 if failed else 0)
