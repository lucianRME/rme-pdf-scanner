"""Regression cases for check_distribution.py. Uses only synthetic ZIP entries."""
import io
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from check_distribution import LEGACY, LINKS, PROMPTS, check_artifact, resource_keys


def package(**entries):
    payload = io.BytesIO()
    with ZipFile(payload, "w") as archive:
        files = {"classes.dex": b"dex", "AndroidManifest.xml": b"manifest",
                 "resources.arsc": b"Rate RME", **entries}
        for name, value in files.items():
            archive.writestr(name, value)
    return payload.getvalue()


class DistributionTests(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.apk = Path(work.name) / "base.apk"

    def test_scanner_text_and_dictionaries_do_not_trigger_a_payment_match(self):
        self.apk.write_bytes(package(**{
            "assets/ocr/wordlist.txt": b"donation\nPayPal\nRevolut\nDonate",
            "resources.arsc": b"Rate RME\0About & support\0Close\0Copy link",
        }))
        check_artifact(self.apk, False)
        with self.assertRaisesRegex(ValueError, "missing GitHub"):
            check_artifact(self.apk, True)

    def test_every_destination_and_resource_is_excluded_from_play(self):
        for marker in (LEGACY, *LINKS, *resource_keys(), *PROMPTS):
            with self.subTest(marker=marker):
                self.apk.write_bytes(package(**{"classes.dex": marker.encode()}))
                with self.assertRaisesRegex(ValueError, "unexpected Play"):
                    check_artifact(self.apk, False)

    def test_legacy_path_cannot_satisfy_shorter_github_suffix(self):
        for suffix in ("/donate/", LEGACY, "/donate/\0" + LEGACY):
            with self.subTest(suffix=suffix):
                data = "\0".join((*LINKS[:-1], suffix, *resource_keys(), *PROMPTS))
                self.apk.write_bytes(package(**{"classes.dex": data.encode()}))
                if suffix == "/donate/":
                    check_artifact(self.apk, True)
                else:
                    with self.assertRaisesRegex(ValueError, "legacy donation URL"):
                        check_artifact(self.apk, True)

    def test_one_localized_split_is_enough_to_fail(self):
        path = self.apk.with_suffix(".apks")
        with ZipFile(path, "w") as archive:
            archive.writestr("splits/base-master.apk", package())
            archive.writestr("splits/base-ro.apk", package(**{
                "resources.arsc": "Vezi pagina de donații".encode("utf-16le")
            }))
        with self.assertRaisesRegex(ValueError, "unexpected Play"):
            check_artifact(path, False)

    def test_empty_archive_cannot_pass(self):
        with ZipFile(self.apk, "w"):
            pass
        with self.assertRaisesRegex(ValueError, "incomplete manifest"):
            check_artifact(self.apk, False)


if __name__ == "__main__":
    unittest.main()
