"""Measure isolated RME activity display using a disposable emulator with synthetic data."""
import argparse
import json
import re
import statistics
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument("serial")
parser.add_argument("--runs", type=int, default=5)
args = parser.parse_args()
if not re.fullmatch("emulator-[0-9]+", args.serial) or args.runs < 1:
    parser.error("Use a disposable emulator and a positive sample count")
package = "org.synapseworks.pageharbor.phase2test"


def shell(*parts):
    return subprocess.check_output(["adb", "-s", args.serial, "shell", *parts],
                                   text=True, timeout=60).strip()


if shell("getprop", "ro.kernel.qemu") != "1":
    parser.error("Only synthetic emulator runs are supported")
report = {key: shell("getprop", key) for key in
          ("ro.product.model", "ro.build.version.sdk", "ro.build.fingerprint")}
report["pageBytes"] = int(shell("getconf", "PAGE_SIZE"))
report["package"] = re.search(r"versionName=(\S+)", shell("dumpsys", "package", package))[1]
report["screen"] = [shell("wm", mode) for mode in ("size", "density")]
for state in ("cold", "return"):
    samples = []
    for _ in range(args.runs):
        if state == "cold":
            shell("am", "force-stop", package)
        else:
            shell("input", "keyevent", "HOME")
        time.sleep(1)
        result = shell("am", "start", "-W", "-n", package + "/org.synapseworks.pageharbor.MainActivity")
        if "Status: ok" not in result:
            raise RuntimeError("Activity launch failed")
        times = dict(re.findall(r"^(TotalTime|WaitTime|LaunchState): (\S+)", result, re.M))
        samples.append(times)
        time.sleep(2)
    report[state] = samples
    for field in ("WaitTime", "TotalTime"):
        values = [int(s[field]) for s in samples if field in s]
        if values:
            report[state + field + "MedianMs"] = statistics.median(values)
info = shell("dumpsys", "meminfo", package)
report["memoryKiB"] = dict(re.findall(r"^\s*(Java Heap|Native Heap|TOTAL PSS):\s+(\d+)", info, re.M))
print(json.dumps(report, indent=2))
