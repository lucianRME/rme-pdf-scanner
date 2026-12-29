"""Regression for the first Android immersive-mode prompt. English disposable emulator only.

Start with a synthetic PDF open in the isolated external viewer. Use a fresh AVD
where the Android fullscreen explanation has never been accepted. Do not disable
system prompts to make this test pass.
"""
import argparse
import re
import subprocess
import time
from xml.etree import ElementTree

parser = argparse.ArgumentParser()
parser.add_argument("serial")
args = parser.parse_args()
if not re.fullmatch(r"emulator-\d+", args.serial):
    parser.error("Use a disposable emulator")
package = "org.synapseworks.pageharbor.phase2test"


def shell(*parts):
    return subprocess.check_output(["adb", "-s", args.serial, "shell", *parts],
                                   text=True, timeout=30).strip()


def focus():
    return next(line for line in shell("dumpsys", "window").splitlines() if "mCurrentFocus=" in line)


def controls(packages):
    # The adb shell transport need not have a controlling terminal.
    raw = subprocess.check_output(
        ["adb", "-s", args.serial, "exec-out", "uiautomator", "dump", "/dev/tty"],
        text=True, timeout=30,
    )
    if "</hierarchy>" not in raw:
        raise RuntimeError("No current hierarchy. Check for repeated system focus changes.")
    tree = ElementTree.fromstring(raw[raw.index("<?xml"):raw.index("</hierarchy>") + 12])
    return {(node.get("text") or node.get("content-desc")).lower(): node.get("bounds")
            for node in tree.iter("node") if node.get("package") in packages}


def tap(bounds):
    x, y, right, bottom = map(int, re.findall(r"\d+", bounds))
    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))


if shell("getprop", "ro.kernel.qemu") != "1" or package + "/" not in focus():
    parser.error("Open a synthetic PDF in the isolated review app first")
tap(controls({package})["full screen"])
time.sleep(3)
for _ in range(5):
    if "ImmersiveModeConfirmation" not in focus():
        raise RuntimeError("Expected stable first-use confirmation on a fresh emulator")
    time.sleep(.4)
prompt = controls({"android", "com.android.systemui"})
button = next(prompt[k] for k in ("got it", "got it!", "ok") if k in prompt)
if "ImmersiveModeConfirmation" not in focus():
    raise RuntimeError("System confirmation lost focus")
tap(button)
time.sleep(2)
full = controls({package})
if "save to rme" in full or "exit full screen" not in full:
    raise RuntimeError("Viewer failed to enter fullscreen")
tap(full["exit full screen"])
time.sleep(1)
if "save to rme" not in controls({package}):
    raise RuntimeError("Viewer actions did not return")
print("PASS: immersive confirmation, fullscreen, return")
