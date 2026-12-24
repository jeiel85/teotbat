"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The steps taken are read back from the app's own save, so a touch that only looks right does not pass.
Where the bed and the trays are, and how big each tray is, is read from what the game tells a screen reader.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.teotbat.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="bed" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
BULB = "하나 놓아 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="bed" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.teotbat.ui.MainActivity"); began = time.time()
    while "번째 텃밭" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()

def beds(xml=None):
    """How many cells the bed has across, where it is (left, top, width of a cell), and the trays that wait as slot -> (where to touch, wide, tall)."""
    xml = xml or screen()
    m = re.search(r'content-desc="텃밭, 가로세로 (\d+)칸"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m: check(False, "the bed tells a screen reader where it is")
    side = int(m[1]); l, t, r = int(m[2]), int(m[3]), int(m[4])
    trays = {int(k[1]) - 1: (((int(k[4]) + int(k[6])) / 2, (int(k[5]) + int(k[7])) / 2), int(k[2]), int(k[3]))
             for k in re.finditer(r'content-desc="(\d)번째 모종판, 가로 (\d)칸 세로 (\d)칸[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)}
    return side, (l, t, (r - l) / side), trays

shot("1-start")
side, (l, t, c), trays = beds()
check(side == 6 and len(trays) == 3 and c > 100, f"the first bed is {side} cells across, {c:.0f} wide each, and three trays wait")
# A tap on a tray chooses it; a tap on the bed then sets it down with its middle on that cell. Tried cell by cell from the bare top of the bed until it fits.
spot, wide, tall = trays[0]; tap(spot); check(lambda: "고름" in screen(), "a tap on a tray chose it")
def landed(slot, tried):
    """The cell the save says the tray was set down on, if it is one of those tried. On a busy emulator the save can come after the next try was made,
    so the cell is read from the save itself and only has to be one that was asked for."""
    now = steps()
    if len(now) != 1 or not now[0].startswith(f"{slot}@"): return None
    cell = int(now[0].split("@")[1])
    if cell != tried[-1]: print("the save came late: cell", cell, "of those tried", tried, flush=True)
    return cell if cell in tried else None
put = None; tried = []
for y in range(side):
    for x in range(side):
        ax, ay = x - (wide - 1) // 2, y - (tall - 1) // 2
        if put is not None or not (0 <= ax <= side - wide and 0 <= ay <= side - tall): continue
        tap((l + (x + .5) * c, t + (y + .5) * c)); tried.append(ay * side + ax)
        if wait(steps, 6): put = landed(0, tried)
check(put is not None, "the chosen tray was set down by a tap on the bed, its middle where a tap was")
check(lambda: steps() == [f"0@{put}"], f"it lies with its corner on cell {put}")
tap(again); check(lambda: steps() == [] and len(beds()[2]) == 3, "the button took it back")
# A tray dragged onto the bed lies down where it is let go: held a little above the finger, its corner on the nearest cell.
spot, wide, tall = trays[1]; put = None; tried = []
for ay in range(side - tall + 1):
    for ax in range(side - wide + 1):
        if put is not None: continue
        drag(spot, (l + (ax + wide / 2) * c, t + (ay + tall / 2) * c + 1.4 * c), 700); tried.append(ay * side + ax)
        if wait(steps, 6): put = landed(1, tried)
check(put is not None, "a tray was dragged onto the bed and lies where it was let go")
check(lambda: steps() == [f"1@{put}"], f"it lies with its corner on cell {put}")
drag(wait(lambda: beds()[2].get(0))[0], (W / 2, top + 20 * D), 500); time.sleep(1); check(steps() == [f"1@{put}"], "a tray let go beside the bed went back")
start(); check(lambda: steps() == [f"1@{put}"] and len(beds()[2]) == 2, "the bed is as it was after a restart"); shot("2-planted")
for _ in range(40):
    if "다음 텃밭으로" in screen(): break
    for _ in range(3): tap(bulb)   # help sets a tray down, or brings new trays when none fits
check(lambda: "다음 텃밭으로" in screen() and "꽃줄 3줄" in screen(), "help filled lines until three had bloomed")
time.sleep(3); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next bed came")

for n in (2, 7, 12, 16, 22, 26):
    start(n)
    for _ in range(9): tap(bulb)
    # Every press sets a tray down or, when none fits, brings new ones; a small bed may be done before the ninth.
    check(lambda: len(steps()) == 9 or "다음 텃밭으로" in screen(), f"nine presses of help were nine steps in bed {n} ({','.join(steps())})")
    shot(f"bed-{n:02d}")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Teotbat:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.teotbat/.ui.MainActivity")
check(lambda: "com.jeiel85.teotbat/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(3); shot("5-release")
