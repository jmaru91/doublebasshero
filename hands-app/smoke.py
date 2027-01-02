"""Walks through Hand Hero on a connected device and fails on a crash or a missing step."""
import os, re, subprocess, sys, time

PKG = "com.handhero"
os.makedirs("screens", exist_ok=True)


def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=60)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def shot(name):
    open(f"screens/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))


def check():
    log = adb("logcat", "-d", "-b", "crash")
    if PKG in log:
        shot("crash")
        sys.exit("CRASH\n" + log[-6000:])


def nodes():
    """Text → centre. Empty when the screen never settles, as while playing."""
    adb("shell", "rm", "-f", "/sdcard/ui.xml")
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    out = []
    for n in re.findall(r"<node [^>]*>", adb("shell", "cat", "/sdcard/ui.xml")):
        t = re.search(r' text="([^"]*)"', n).group(1) or re.search(r'content-desc="([^"]*)"', n).group(1)
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        if t:
            out.append((t, (x1 + x2) // 2, (y1 + y2) // 2))
    return out


W, H = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])


def tap(x, y):
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(1.5)
    check()


def press(text, scroll=True):
    """Taps the element with exactly this text, scrolling down to find it."""
    for _ in range(8 if scroll else 2):
        hit = [n for n in nodes() if n[0].lower() == text.lower() and n[2] < H * 0.985]
        if hit:
            print("tap", text)
            return tap(hit[0][1], hit[0][2])
        if scroll:
            adb("shell", "input", "swipe", str(W // 2), str(int(H * .7)), str(W // 2), str(int(H * .35)), "300")
        time.sleep(1)
    shot("missing")
    sys.exit(f"Not found: {text}\nOn screen: {[n[0] for n in nodes()]}")


def see(text):
    all_ = [n[0] for n in nodes()]
    if not any(text.lower() in t.lower() for t in all_):
        shot("missing")
        sys.exit(f"Expected '{text}' on screen: {all_}")
    print("see", text)


def playing(what):
    if "SessionService" not in adb("shell", "dumpsys", "activity", "services", PKG):
        shot("missing")
        sys.exit(f"The session service is not running: {what}")


# While playing the screen never settles: the bottom buttons are tapped by position.
def skip(): tap(W * .84, H * .93)
def go(): tap(W * .3, H * .93)


adb("logcat", "-c")
print(adb("install", "-r", sys.argv[1]))
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.ui.MainActivity")
time.sleep(6)
check(); shot("01-setup")
press("Build my plan"); shot("02-today"); see("The test")
for i, t in enumerate(["Week", "Progress", "Extra", "Settings"]):
    press(t, scroll=False); shot(f"0{i + 3}-{t.lower()}")
press("Rebound pad", scroll=False); press("No-rebound pad", scroll=False); see("You need one pad"); shot("06b-last-pad"); press("No-rebound pad", scroll=False)
press("Week", scroll=False)
press("Read"); see("the wrist throws"); shot("07a-guide")
adb("shell", "input", "swipe", str(W // 2), str(int(H * .3)), str(W // 2), str(int(H * .9)), "300")
adb("shell", "input", "swipe", str(W // 2), str(int(H * .3)), str(W // 2), str(int(H * .9)), "300")
time.sleep(1)
press("Next week", scroll=False)
press("Move", scroll=False); shot("07-move"); press("Cancel", scroll=False)
press("Make it a light week"); see("Light week"); shot("07b-light-week"); press("Back to a normal week"); see("Make it a light week")

press("Today", scroll=False)
press("I know my results"); shot("07c-results"); press("Cancel")
for _ in range(3):
    adb("shell", "input", "swipe", str(W // 2), str(int(H * .3)), str(W // 2), str(int(H * .9)), "300")
press("Start the test"); shot("08-test-ready")
press("Start", scroll=False); time.sleep(4); shot("09-test-playing"); playing("test")
time.sleep(13); shot("10-test-question"); see("Clean and relaxed?")
press("Yes", scroll=False); time.sleep(3); skip(); see("Clean and relaxed?"); see("160 BPM")
press("Stop", scroll=False); press("Stop the test", scroll=False)

press("Do it now"); shot("11-session-ready")
press("Start", scroll=False); time.sleep(5); shot("12-warm-up"); skip(); shot("13-change")
time.sleep(28); shot("14-playing"); playing("mid tempo"); time.sleep(6); shot("14b-playing")

# Screen off: the session goes on.
adb("shell", "input", "keyevent", "KEYCODE_SLEEP"); time.sleep(20); check(); playing("screen off")
print(adb("shell", "dumpsys", "notification", "--noredact")[:0])
adb("shell", "input", "keyevent", "KEYCODE_WAKEUP"); adb("shell", "wm", "dismiss-keyguard"); time.sleep(2); shot("15-after-screen-off")

# The first tempo is the steady one, not rated: on to the easy playing, then to a rated one.
skip(); go(); time.sleep(4); skip(); go(); time.sleep(6); shot("15b-rated-tempo")
skip(); shot("16-rating"); see("I got tense"); press("Clean", scroll=False); shot("17-rated"); see("next")

# Killed in the middle: the session is still there.
adb("shell", "am", "force-stop", PKG); time.sleep(1)
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.ui.MainActivity"); time.sleep(4); shot("18-after-kill"); see("Unfinished session")
press("Go on"); see("Start"); press("Stop", scroll=False); press("Stop and save", scroll=False); shot("19-summary"); see("Saved")
press("Done"); press("Progress", scroll=False); shot("20-progress"); see("Partial")

# Installing over it keeps the data.
print(adb("install", "-r", sys.argv[1]))
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.ui.MainActivity"); time.sleep(4)
press("Progress", scroll=False); see("Partial")
check()
print("OK")
