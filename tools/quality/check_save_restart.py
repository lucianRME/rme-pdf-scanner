"""Check private snapshots of an isolated one-page save across an abrupt emulator exit."""
import hashlib
from pathlib import Path
import re
import shutil
import sqlite3
import sys
import tempfile


def snapshot(root, stage):
    # SQLite can replay the WAL and change its files. Never open the evidence directly.
    with tempfile.TemporaryDirectory() as work:
        for name in ("rme-library.db", "rme-library.db-wal"):
            source = root / stage / name
            if source.is_file():
                shutil.copyfile(source, Path(work) / name)
        db = sqlite3.connect((Path(work) / "rme-library.db").as_uri() + "?mode=rw", uri=True)
        try:
            if db.execute("PRAGMA integrity_check").fetchall() != [("ok",)] or db.execute(
                "PRAGMA foreign_key_check"
            ).fetchone():
                raise ValueError(f"{stage} database integrity failure")
            documents = db.execute(
                "SELECT document_id, page_count, content_revision, thumbnail_path FROM library_documents"
            ).fetchall()
            pages = db.execute(
                "SELECT document_id, page_id, content_sha256, relative_path FROM library_pages"
            ).fetchall()
        finally:
            db.close()
    if len(documents) != 1 or len(pages) != 1 or documents[0][:2] != (pages[0][0], 1):
        raise ValueError(f"{stage} expected one saved document with one linked page")
    assets = sorted((root / f"{stage}.sha").read_text().splitlines())
    if (len(assets) != 2 or pages[0][2] not in assets or hashlib.sha256(b"").hexdigest() in assets
            or not all(re.fullmatch("[0-9a-f]{64}", digest) for digest in assets)):
        raise ValueError(f"{stage} incomplete page or thumbnail")
    return documents, pages, assets


def check(root):
    before = snapshot(root, "pre")
    for stage in ("restarted", "reopened"):
        if snapshot(root, stage) != before:
            raise ValueError(f"{stage} saved revision or asset mismatch")
    print("PASS one document, one page, stable ownership, revision and both asset hashes")


if __name__ == "__main__":
    check(Path(sys.argv[1]))
