#!/usr/bin/env python3
"""Retakes the store screenshots on a dedicated emulator. See docs/SCREENSHOTS.md.

    scripts/screenshots.py               fresh install, demo library, all shots
    scripts/screenshots.py --only 4 7    retake some shots on the library of the last full run
    scripts/screenshots.py --dump        print the labels on the current screen

Controls are found by their visible text or accessibility label, so a layout change does not
break the script; a renamed or removed control stops it with the labels that were on screen.
The full run ERASES the app's data on the emulator, so it only ever runs on the emulator named
below, never on a phone.
"""

import argparse
import os
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACKAGE = "io.github.bluewisp7.keepsake"
ACTIVITY = f"{PACKAGE}/app.keepsake.gallery.ui.MainActivity"
AVD = os.environ.get("SHOTS_AVD", "Keepsake_Shots")
MEDIA = Path(os.environ.get("SHOTS_MEDIA", ROOT / ".release-drafts/demo-media")) / "Cats"
OUT = ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots"
APK = ROOT / "app/build/outputs/apk/release/app-release.apk"
WORK = ROOT / "build/screenshots"
# at the top level, so the folder picker lists it without scrolling
DEVICE_MEDIA = "/sdcard/Cats"
DATABASE = f"/data/data/{PACKAGE}/databases/file_tree_database"
SDK = Path(os.environ.get("ANDROID_HOME", Path.home() / "Library/Android/sdk"))

# first day of May 2026 given to each folder's files, so the dates on screen never change
FOLDER_DAYS = {"Street": 1, "Garden": 10, "Windows": 16, "Home": 19}

# which slide of "In order" shot 5 shows
SLIDE = 4

# demo tags and the files that carry them, as "Folder/number"
TAGS = {
    "calico": ["Garden/0135", "Street/0135"],
    "favourite": ["Garden/0128", "Windows/0128", "Home/0135"],
    "garden": ["Garden/0114", "Garden/0121", "Garden/0149"],
    "ginger": ["Street/0107", "Street/0177", "Street/0198"],
    "kitten": ["Garden/0107", "Windows/0107"],
    "portrait": ["Windows/0128", "Home/0135"],
    "sleepy": ["Garden/0156", "Home/0107", "Windows/0135"],
    "street": ["Street/0142", "Street/0163", "Street/0170"],
    "sunbathing": ["Garden/0128", "Street/0114", "Street/0128"],
    "tabby": ["Garden/0114", "Home/0149", "Home/0163", "Windows/0128"],
    "tuxedo": ["Home/0107", "Home/0121", "Home/0142"],
    "window": ["Windows/0107", "Windows/0114", "Windows/0121"],
}


def adb(*args, binary=False, check=True):
    command = [str(SDK / "platform-tools/adb"), "-s", SERIAL, *args]
    result = subprocess.run(command, capture_output=True)
    if check and result.returncode != 0:
        sys.exit(f"adb {' '.join(args)} failed:\n{result.stderr.decode(errors='replace')}")
    return result.stdout if binary else result.stdout.decode(errors="replace")


def shell(command, check=True):
    return adb("shell", command, check=check)


# ---------------------------------------------------------------- emulator

def running_emulator():
    """Serial of the running emulator with the screenshot AVD, or None."""
    listing = subprocess.run([str(SDK / "platform-tools/adb"), "devices"], capture_output=True, text=True)
    for serial in re.findall(r"^(emulator-\d+)\tdevice", listing.stdout, re.M):
        name = subprocess.run(
            [str(SDK / "platform-tools/adb"), "-s", serial, "emu", "avd", "name"],
            capture_output=True, text=True,
        ).stdout.split()
        if name and name[0] == AVD:
            return serial
    return None


def start_emulator():
    """Returns (serial, started_here)."""
    serial = running_emulator()
    if serial:
        return serial, False
    print(f"starting emulator {AVD}")
    WORK.mkdir(parents=True, exist_ok=True)
    with open(WORK / "emulator.log", "w") as log:
        subprocess.Popen(
            [str(SDK / "emulator/emulator"), "-avd", AVD, "-timezone", "UTC", "-no-boot-anim", "-no-snapshot"],
            stdout=log, stderr=log, start_new_session=True,
        )
    for _ in range(90):
        time.sleep(3)
        serial = running_emulator()
        if serial:
            booted = subprocess.run(
                [str(SDK / "platform-tools/adb"), "-s", serial, "shell", "getprop", "sys.boot_completed"],
                capture_output=True, text=True,
            ).stdout.strip()
            if booted == "1":
                time.sleep(8)
                return serial, True
    sys.exit(f"the emulator did not boot, see {WORK / 'emulator.log'}")


def clean_status_bar():
    shell("settings put global sysui_demo_allowed 1")
    for command in (
        "enter",
        "clock -e hhmm 1200",
        "battery -e level 100 -e plugged false",
        "network -e wifi show -e level 4 -e fully true -e mobile hide",
        "notifications -e visible false",
    ):
        shell(f"am broadcast -a com.android.systemui.demo -e command {command}")


# ---------------------------------------------------------------- screen

def nodes():
    """(label, x, y) of everything on screen that has a text or an accessibility label."""
    for _ in range(5):
        shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
        xml = shell("cat /sdcard/ui.xml", check=False)
        if xml.startswith("<?xml"):
            break
        time.sleep(1)
    else:
        sys.exit("could not read the screen")
    found = []
    for node in ET.fromstring(xml).iter("node"):
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        for label in (node.get("text"), node.get("content-desc")):
            if label:
                found.append((label, (left + right) // 2, (top + bottom) // 2))
    return found


def find(pattern, timeout=15):
    """All elements whose whole label matches [pattern], waiting until there is one."""
    deadline = time.time() + timeout
    while True:
        seen = nodes()
        hits = [(x, y) for label, x, y in seen if re.fullmatch(pattern, label)]
        if hits:
            return hits
        if time.time() > deadline:
            labels = ", ".join(sorted({label for label, _, _ in seen}))
            sys.exit(f"nothing labelled '{pattern}' on screen. Labels there: {labels}")
        time.sleep(1)


def present(pattern):
    return any(re.fullmatch(pattern, label) for label, _, _ in nodes())


def tap_at(x, y, pause=1.0):
    shell(f"input tap {x} {y}")
    time.sleep(pause)


def tap(pattern, index=0, pause=1.0):
    hits = find(pattern)
    tap_at(*hits[index], pause=pause)


def set_switch(label, on):
    """Puts the switch in the row labelled [label] into the wanted state (the app remembers it)."""
    x, y = find(label)[0]
    shell("uiautomator dump /sdcard/ui.xml")
    switches = []
    for node in ET.fromstring(shell("cat /sdcard/ui.xml")).iter("node"):
        if node.get("checkable") == "true":
            left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
            sx, sy = (left + right) // 2, (top + bottom) // 2
            switches.append((abs(sy - y), abs(sx - x), sx, sy, node.get("checked") == "true"))
    if not switches:
        sys.exit(f"no switch found next to '{label}'")
    _, _, sx, sy, checked = min(switches)
    if checked != on:
        tap_at(sx, sy, pause=0.6)


def long_press(x, y):
    shell(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(1)


def scroll_to_end():
    for _ in range(3):
        shell("input swipe 540 1800 540 600 800")
        time.sleep(0.5)
    time.sleep(1)


def launch(pause=3):
    shell(f"am force-stop {PACKAGE}")
    shell(f"am start -W -n {ACTIVITY}")
    time.sleep(pause)
    # demo mode drops out now and then, so it is set again for every screen
    clean_status_bar()


def capture(number, settle=2.0):
    time.sleep(settle)
    png = WORK / f"{number}.png"
    png.write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    subprocess.run(["magick", str(png), "-strip", "-quality", "90", str(OUT / f"{number}.jpg")], check=True)
    print(f"  {number}.jpg")


# ---------------------------------------------------------------- setup

def build_apk():
    print("building the release apk")
    subprocess.run([str(ROOT / "gradlew"), "-q", "assembleRelease"], cwd=ROOT, check=True)


def prepare_device(build):
    if not MEDIA.is_dir():
        sys.exit(f"demo photos not found in {MEDIA} (set SHOTS_MEDIA, see docs/SCREENSHOTS.md)")
    if build:
        build_apk()
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
    shell("setprop persist.sys.timezone UTC")

    print("copying the demo photos")
    shell(f"rm -rf {DEVICE_MEDIA} && mkdir -p {DEVICE_MEDIA}")
    for folder, first_day in FOLDER_DAYS.items():
        adb("push", str(MEDIA / folder), f"{DEVICE_MEDIA}/")
        for offset, file in enumerate(sorted((MEDIA / folder).iterdir())):
            stamp = f"202605{first_day + offset:02d}1413"
            shell(f"touch -t {stamp} '{DEVICE_MEDIA}/{folder}/{file.name}'")

    print("installing the app with no data")
    adb("uninstall", PACKAGE, check=False)
    adb("install", str(APK))
    shell(f"appops set {PACKAGE} MANAGE_EXTERNAL_STORAGE allow")
    # without this the folder picker opens wherever it was left last time
    shell("pm clear com.android.documentsui", check=False)


def first_run_and_scan():
    """Takes shot 11 on the way: the first-run screen with the folder chosen and access given."""
    launch()
    tap("Choose folder", pause=3)
    if not present("USE THIS FOLDER|Use this folder"):
        sys.exit("the folder picker did not open as expected")
    tap("Cats", pause=2)
    tap("USE THIS FOLDER|Use this folder", pause=2)
    tap("ALLOW|Allow", pause=3)
    clean_status_bar()
    scroll_to_end()
    capture(11)
    print("scanning")
    tap("Start first scan", pause=5)
    find("Library", timeout=180)


def seed_tags():
    shell(f"am force-stop {PACKAGE}")
    statements = []
    for tag, files in TAGS.items():
        statements.append(f"INSERT INTO tags(tagName,isHidden,isCategory) VALUES('{tag}',0,0);")
        for entry in files:
            folder, number = entry.split("/")
            statements.append(
                "INSERT INTO file_tag_cross_ref(fileId,tagId) SELECT fileId,"
                f"(SELECT tagId FROM tags WHERE tagName='{tag}') FROM files "
                f"WHERE uri LIKE '%/{folder}/IMG_{number}.jpg';"
            )
    WORK.mkdir(parents=True, exist_ok=True)
    (WORK / "tags.sql").write_text("\n".join(statements) + "\n")
    adb("push", str(WORK / "tags.sql"), "/data/local/tmp/tags.sql")
    shell(f"sqlite3 {DATABASE} < /data/local/tmp/tags.sql")
    linked = shell(f"sqlite3 {DATABASE} 'SELECT COUNT(*) FROM file_tag_cross_ref'").strip()
    expected = sum(len(files) for files in TAGS.values())
    if linked != str(expected):
        sys.exit(f"{linked} of {expected} demo tag links were made: do the demo file names still match TAGS?")
    # sqlite3 ran as root: give the database files back to the app
    owner = shell(f"stat -c %U /data/data/{PACKAGE}").strip()
    shell(f"chown -R {owner}:{owner} $(dirname {DATABASE}) && restorecon -R /data/data/{PACKAGE}")
    shell("sync")


# ---------------------------------------------------------------- shots

def library():
    launch()
    capture(1)


def open_garden():
    launch()
    tap("Menu")
    tap("Folders")
    tap("Cats", pause=2)
    tap("Garden", pause=2)


def viewer():
    # opened from its folder, where the file name is unique
    open_garden()
    tap("Thumbnail of IMG_0128.jpg", pause=2.5)
    capture(2)


def folders():
    open_garden()
    capture(3, settle=3)


def tag_search():
    launch()
    tap("Search by tags|Tags", index=-1) if present("Search by tags|Tags") else tap_bottom_bar(1)
    tap("Available tags|Show available tags", pause=1.5)
    for tag in ("tabby", "sleepy", "ginger", "garden"):
        tap(tag)
    capture(4)


def slideshow():
    """Shots 6 (the setup dialog, as it first appears) and 5 (a paused photo)."""
    launch()
    tap("Menu")
    tap("Slideshow all", pause=2.5)
    find("Slideshow settings")
    # the dialog remembers its choices: show the defaults in shot 6, whatever ran before
    tap("Shuffle")
    set_switch("Rotate landscape media", True)
    capture(6)
    tap("In order")
    set_switch("Rotate landscape media", False)
    tap("Confirm", pause=1)
    # hold at once, before the first photo moves on; a held photo keeps the controls up
    long_press(540, 1200)
    if present("Got it"):
        tap("Got it", pause=0.5)
    if not present("Next"):
        tap_at(540, 1200, pause=0.5)
    for _ in range(40):
        if present(f"{SLIDE} / \\d+"):
            break
        tap("Next", pause=0.6)
    capture(5, settle=1.5)


def tag_manager():
    launch()
    tap("Menu")
    tap("Manage tags", pause=2)
    tap("More options", index=2)
    capture(7)


def selection():
    launch()
    thumbnails = find("Thumbnail of .*")
    long_press(*thumbnails[3])
    for index in (6, 8, 9, 15):
        tap_at(*thumbnails[index], pause=0.6)
    find("5 selected")
    capture(8, settle=3)


def menu():
    launch()
    tap("Menu")
    capture(9)


def settings():
    launch()
    tap("Settings")
    capture(10)


def tap_bottom_bar(position):
    """The bottom bar has icons only; this is the fallback when a tab has no label."""
    size = list(map(int, re.findall(r"\d+", shell("wm size"))))
    tap_at(int(size[0] * (position + 0.5) / 4), 2200)


# shot number -> the function that takes it (5 and 6 come from the same walk)
SHOTS = {
    1: library, 2: viewer, 3: folders, 4: tag_search, 5: slideshow, 6: slideshow,
    7: tag_manager, 8: selection, 9: menu, 10: settings,
}


def contact_sheet():
    files = [str(OUT / f"{n}.jpg") for n in range(1, 12)]
    rows = []
    for index, start in enumerate(range(0, len(files), 6)):
        row = WORK / f"row{index}.png"
        subprocess.run(
            ["magick", *files[start:start + 6], "-resize", "360x800", "-bordercolor", "white",
             "-border", "6", "+append", str(row)],
            check=True,
        )
        rows.append(str(row))
    sheet = WORK / "sheet.jpg"
    subprocess.run(["magick", *rows, "-background", "white", "-append", str(sheet)], check=True)
    return sheet


def main():
    global SERIAL
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--only", type=int, nargs="+", choices=range(1, 12), help="retake these shots only")
    parser.add_argument("--no-build", action="store_true", help="use the release apk already built")
    parser.add_argument("--keep-emulator", action="store_true", help="leave the emulator running")
    parser.add_argument("--dump", action="store_true", help="print the labels on the current screen")
    options = parser.parse_args()

    for tool in ("magick",):
        if not shutil.which(tool):
            sys.exit(f"{tool} is needed (brew install imagemagick)")

    SERIAL, started_here = start_emulator()
    if options.dump:
        for label, x, y in nodes():
            print(f"{x:5} {y:5}  {label}")
        return
    WORK.mkdir(parents=True, exist_ok=True)

    wanted = set(options.only or range(1, 12))
    # shot 11 is the first-run screen, so taking it means starting from nothing
    if not options.only or 11 in wanted:
        prepare_device(build=not options.no_build)
        clean_status_bar()
        first_run_and_scan()
        seed_tags()
        # the first start after a scan can show a one-time card or dialog
        launch()
        if present("Got it"):
            tap("Got it")
        # a fresh install lists the library; the shots use the grid (the choice is remembered)
        if present("Switch to grid view"):
            tap("Switch to grid view")
    else:
        # the current app over the old one, so the demo library stays
        if not options.no_build:
            build_apk()
        adb("install", "-r", str(APK))

    done = set()
    for number in sorted(wanted - {11}):
        shot = SHOTS[number]
        if shot not in done:
            shot()
            done.add(shot)

    shell("am broadcast -a com.android.systemui.demo -e command exit")
    shell("sync")
    if started_here and not options.keep_emulator:
        adb("emu", "kill", check=False)
    print(f"done. Look over {contact_sheet().relative_to(ROOT)}, then commit what changed.")


SERIAL = None

if __name__ == "__main__":
    main()
