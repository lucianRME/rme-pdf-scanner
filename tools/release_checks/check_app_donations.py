"""Reject Android app donation UI or payment destinations. Works on APK and AAB archives."""
import argparse
import sys
import zipfile
from pathlib import Path

LINKS = ('github.com/sponsors/', 'revolut.me/', 'paypal.me/', 'synapseworks.org/donate',
         '/donate/', '/rme-pdf-scanner/donate', 'paypal.com/donate', 'paypal.com/paypalme/')
UI = ('more_donate_title', 'more_donate_description', 'donation_title', 'donation_description',
      'donation_website', 'donate_no_browser', 'donation_copy', 'donation_close', 'donation_github',
      'donation_revolut', 'donation_paypal', 'org/synapseworks/pageharbor/support/donation',
      'org/synapseworks/pageharbor/donations/', 'support rme pdf scanner', 'view donation page',
      'susține rme pdf scanner', 'tip the developer',
      'choose how to support development.', 'alege cum vrei să susții dezvoltarea aplicației.',
      'vezi pagina de donații', 'org/synapseworks/pageharbor/support/opendonationlink',
      'donationchooser.kt', 'donationlinks.kt')
CHUNK = 512 * 1024

def scan_archive(archive):
    """Scan an open APK, AAB or individual split with the same streaming rules."""
    hits = set()
    compiled = 0
    for info in archive.infolist():
        name = info.filename
        is_code = name.endswith(('.dex','resources.pb','resources.arsc','AndroidManifest.xml'))
        if is_code:
            compiled += 1
        if not (is_code or '/assets/' in '/'+name or '/res/' in '/'+name):
            continue
        markers = LINKS + UI if is_code else LINKS
        patterns = [(m, m.encode(enc)) for m in markers for enc in ('utf-8','utf-16le')]
        carry = max(len(p) for m,p in patterns) - 1
        with archive.open(info) as stream:
            tail = b''
            while chunk := stream.read(CHUNK):
                data = tail + chunk.lower()
                for marker, pattern in patterns:
                    if pattern in data:
                        hits.add((name,marker))
                tail = data[-carry:]
    return compiled, hits


def scan(path):
    with zipfile.ZipFile(path) as archive:
        compiled, hits = scan_archive(archive)
    if not compiled:
        raise ValueError(f'{path}: archive has no Android manifest, code or compiled resources')
    return hits


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('artifacts',type=Path,nargs='+')
    bad = False
    for path in parser.parse_args().artifacts:
        hits = scan(path)
        bad |= bool(hits)
        print(f'{"FAIL" if hits else "PASS"} {path.name} ({len(hits)} matches)',flush=True)
        for name,marker in sorted(hits):
            print(f'  {name}: {marker}')
    return int(bad)

if __name__ == '__main__':
    sys.exit(main())
