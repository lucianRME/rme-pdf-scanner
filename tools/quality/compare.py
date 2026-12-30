"""Offline RME measurement comparison. Input files are immutable JSON run records."""
import argparse
import json
import math
import statistics
from pathlib import Path

RULES = {
    # direction of harm, median threshold, tail threshold
    "latency_ms": (1, 5, 10), "startup_ms": (1, 5, 10), "camera_ms": (1, 5, 10),
    "pss_kib": (1, 5, 5), "peak_kib": (1, 5, 5), "pdf_bytes": (1, 5, 5),
    "package_bytes": (1, 5, 5), "jank_pct": (1, 0, 0), "cer": (1, 0, 0),
    "wer": (1, 0, 0), "incorrect_total": (1, 0, 0), "field_recall": (-1, 0, 0),
    "iou": (-1, 0, 0), "retention": (-1, 0, 0), "quality": (-1, 0, 0),
    "content_loss": (1, 0, 0), "integrity": (-1, 0, 0), "privacy": (-1, 0, 0),
    "functional": (-1, 0, 0),
}
ZERO_TOLERANCE = {"privacy", "integrity", "functional", "incorrect_total", "content_loss"}
MATCH = ("device", "android", "build", "runtime", "fixture", "sha256", "method")


def describe(values, *, signed=False):
    if not values or not all(type(x) in (float, int) and math.isfinite(x) and (signed or x >= 0) for x in values):
        raise ValueError("Expected finite nonnegative measurements")
    ordered = sorted(values)
    n = len(values)
    return dict(n=n, median=statistics.median(values), sd=statistics.pstdev(values),
                p90=ordered[math.ceil(.90*n)-1], p95=ordered[math.ceil(.95*n)-1], maximum=ordered[-1])


def compare(a, b):
    for run in (a, b):
        for key in MATCH + ("version", "revision"):
            if not run.get(key):
                raise ValueError("Missing " + key)
        if not run["measurements"]:
            raise ValueError("Empty run")
    mismatch = [key for key in MATCH if a[key] != b[key]]
    report = {"mismatch": mismatch, "baseline": a, "candidate": b, "changes": {}}
    for metric in sorted(set(a["measurements"]) | set(b["measurements"])):
        x, y = (run["measurements"].get(metric) for run in (a, b))
        if not x or not y or mismatch:
            report["changes"][metric] = {"status": "BLOCKED" if mismatch else "NOT TESTED"}
            continue
        kind = metric.split(":")[0]
        direction, threshold, tail = RULES[kind]
        old, new = describe(x), describe(y)
        small = min(len(x), len(y)) < 20
        row = dict(before=old, after=new, limited_sample=small, investigate=False)
        for key, limit in (("median", threshold), ("p95", tail)):
            delta = new[key] - old[key]
            pct = 100 * delta / old[key] if old[key] else None
            row[key] = {"absolute": delta, "percent": pct}
            if direction * delta > 0 and (pct is None or direction * pct > limit):
                row["investigate"] = True
        if kind == "peak_kib" and new["maximum"] > old["maximum"]*1.05:
            row["investigate"] = True
        if kind in ZERO_TOLERANCE:
            row["investigate"] |= any(v != (1 if direction < 0 else 0) for v in y)
        row["status"] = "FAIL" if row["investigate"] else "PASS"
        report["changes"][metric] = row
    report["interpretation"] = "Threshold screening only. Inspect tails, raw pairs and conditions before attributing cause."
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("candidate", type=Path)
    args = parser.parse_args()
    result = compare(*(json.loads(path.read_text()) for path in (args.baseline, args.candidate)))
    print(json.dumps(result, indent=2, allow_nan=False))
    raise SystemExit(int(any(r["status"] != "PASS" for r in result["changes"].values())))
