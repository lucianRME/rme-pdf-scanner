#!/usr/bin/env python3
"""Check RME's distribution boundary on built APKs, bundles or bundletool APK sets."""
import argparse
import hashlib
import json
import sys
from pathlib import Path
from zipfile import ZipFile


# Support direct invocation from any working directory as well as unittest discovery.
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from release_checks.check_app_donations import scan_archive


def scan(archive):
    """Check packaging and R8 names in addition to the shared donation scan."""
    counts = dict(dex=0, manifest=0, resources=0)
    _, hits = scan_archive(archive)
    found = {marker for _, marker in hits}
    for entry in archive.infolist():
        name = entry.filename
        leaf = name.rsplit("/", 1)[-1]
        if leaf.startswith("classes") and leaf.endswith(".dex"):
            part = "dex"
        elif leaf == "AndroidManifest.xml":
            part = "manifest"
        elif leaf in ("resources.arsc", "resources.pb"):
            part = "resources"
        elif leaf == "proguard.map":
            # R8 can rename every class. Look up original names in the bundle map.
            with archive.open(entry) as mapping:
                for line in mapping:
                    if b"org.synapseworks.pageharbor." in line and (
                        b".support.Donation" in line or b".donations." in line
                    ):
                        found.add("R8 donation class")
                        break
            continue
        else:
            continue
        counts[part] += 1
    return dict(counts, markers=sorted(found))


def check_artifact(path, github):
    with ZipFile(path) as archive:
        if path.suffix == ".apks":
            parts = {}
            for entry in archive.infolist():
                name = entry.filename
                if name.endswith(".apk"):
                    if name in parts:
                        raise ValueError(f"{path.name} duplicate split name")
                    with archive.open(entry) as stream, ZipFile(stream) as apk:
                        parts[name] = scan(apk)
        else:
            parts = {path.name: scan(archive)}
    if not parts or not all(p["manifest"] for p in parts.values()):
        raise ValueError(f"{path.name} has an incomplete manifest set")
    if not any(p["dex"] and p["resources"] for p in parts.values()):
        raise ValueError(f"{path.name} has no compiled base application")
    found = {value for p in parts.values() for value in p["markers"]}
    if found:
        raise ValueError(f"{path.name} forbidden donation markers {sorted(found)}")
    with path.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    return dict(sha256=digest, bytes=path.stat().st_size, github=github, parts=parts)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--play", type=Path, action="append", required=True)
    parser.add_argument("--github", type=Path, required=True)
    args = parser.parse_args()
    reports = [check_artifact(p, False) for p in args.play]
    reports.append(check_artifact(args.github, True))
    print(json.dumps(reports, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
