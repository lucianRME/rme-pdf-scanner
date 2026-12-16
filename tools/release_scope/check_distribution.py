#!/usr/bin/env python3
"""Check RME's distribution boundary on built APKs, bundles or bundletool APK sets."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
LINKS = (
    "https://github.com/sponsors/lucianRME",
    "https://revolut.me/lirimie",
    "https://paypal.me/LucianIrimie",
    # The website prefix is constructed with an optional locale.
    "/donate/",
)
LEGACY = "/rme-pdf-scanner/donate/"
CODE = (
    LEGACY,
    "org/synapseworks/pageharbor/support/Donation",
    "org/synapseworks/pageharbor/support/openDonationLink",
    "org/synapseworks/pageharbor/donations/",
    "DonationChooser.kt",
    "DonationLinks.kt",
)
# These are specific to the chooser. A generic word such as "donation" in a
# spelling dictionary or a shared string like "Close" does not identify a prompt.
PROMPTS = (
    "Choose how to support development.",
    "Support RME PDF Scanner",
    "View donation page",
    "Alege cum vrei să susții dezvoltarea aplicației.",
    "Susține RME PDF Scanner",
    "Vezi pagina de donații",
)


def resource_keys():
    import xml.etree.ElementTree as ET

    base = ROOT / "donation-resources/src/main/res"
    return {s.attrib["name"] for xml in base.glob("values*/donations.xml")
            for s in ET.parse(xml).getroot().findall("string")}


def scan(archive, markers):
    """Inspect app components, including compiled strings in every locale."""
    counts = dict(dex=0, manifest=0, resources=0)
    found = set()
    for name in archive.namelist():
        leaf = name.rsplit("/", 1)[-1]
        if leaf.startswith("classes") and leaf.endswith(".dex"):
            part = "dex"
        elif leaf == "AndroidManifest.xml":
            part = "manifest"
        elif leaf in ("resources.arsc", "resources.pb"):
            part = "resources"
        elif leaf == "proguard.map":
            # R8 can rename every class. Look up original names in the bundle map.
            with archive.open(name) as mapping:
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
        data = archive.read(name)
        for marker, encodings in markers.items():
            if any(encoded in data for encoded in encodings):
                found.add(marker)
    return dict(counts, markers=sorted(found))


def check_artifact(path, github):
    keys = resource_keys()
    if not keys:
        raise ValueError("Missing donation resource contract")
    required = keys.union(LINKS, PROMPTS)
    markers = {s: (s.encode(), s.encode("utf-16le")) for s in required.union(CODE)}
    with ZipFile(path) as archive:
        if path.suffix == ".apks":
            parts = {}
            for name in archive.namelist():
                if name.endswith(".apk"):
                    with archive.open(name) as stream, ZipFile(stream) as apk:
                        parts[name] = scan(apk, markers)
        else:
            parts = {path.name: scan(archive, markers)}
    if not parts or not all(p["manifest"] for p in parts.values()):
        raise ValueError(f"{path.name} has an incomplete manifest set")
    if not any(p["dex"] and p["resources"] for p in parts.values()):
        raise ValueError(f"{path.name} has no compiled base application")
    found = {value for p in parts.values() for value in p["markers"]}
    if github and LEGACY in found:
        raise ValueError(f"{path.name} legacy donation URL")
    differences = required - found if github else found
    if differences:
        kind = "missing GitHub markers" if github else "unexpected Play markers"
        raise ValueError(f"{path.name} {kind} {sorted(differences)}")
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
