"""Distribution guard regressions using synthetic Android archives only."""
import io
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from check_distribution import check_artifact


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

    def reject_both(self, path, reason="forbidden donation"):
        for github in (False, True):
            with self.subTest(github=github):
                with self.assertRaisesRegex(ValueError, reason):
                    check_artifact(path, github)

    def test_scanner_text_and_dictionaries_are_allowed_everywhere(self):
        self.apk.write_bytes(package(**{
            "assets/ocr/wordlist.txt": b"donation\nPayPal\nRevolut\nDonate",
            "resources.arsc": b"Rate RME\0About & support\0Close\0Copy link",
        }))
        for github in (False, True):
            report = check_artifact(self.apk, github)
            self.assertEqual(github, report["github"])
            self.assertEqual([], report["parts"][self.apk.name]["markers"])

    def test_former_destinations_prompts_classes_and_keys_fail_on_both_channels(self):
        # Independent examples so deleting a detector cannot silently shrink the test.
        for marker in (
            "https://github.com/sponsors/lucianRME", "https://revolut.me/lirimie",
            "https://paypal.me/LucianIrimie", "/donate/", "/rme-pdf-scanner/donate/",
            "more_donate_title", "more_donate_description", "donation_title", "donation_description",
            "donation_website", "donate_no_browser", "donation_copy", "donation_close",
            "donation_github", "donation_revolut", "donation_paypal",
            "org/synapseworks/pageharbor/support/Donation",
            "org/synapseworks/pageharbor/support/openDonationLink",
            "org/synapseworks/pageharbor/donations/", "DonationChooser.kt", "DonationLinks.kt",
            "Choose how to support development.", "Support RME PDF Scanner", "View donation page",
            "Alege cum vrei să susții dezvoltarea aplicației.", "Susține RME PDF Scanner",
            "Vezi pagina de donații", "Tip the developer",
        ):
            with self.subTest(marker=marker):
                self.apk.write_bytes(package(**{"classes2.dex": marker.encode()}))
                self.reject_both(self.apk)

    def test_bundle_resources_assets_and_obfuscated_classes(self):
        bundle = self.apk.with_suffix(".aab")
        for entry, payload in (
            ("base/resources.pb", b"donation_website"),
            ("base/assets/page.html", b"https://PayPal.Me/example"),
            ("base/res/raw/page.htm", b"https://synapseworks.org/ro/donate/"),
            ("BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map",
             b"org.synapseworks.pageharbor.support.DonationChooser -> a:"),
        ):
            with self.subTest(entry=entry):
                bundle.write_bytes(package(**{entry: payload}))
                self.reject_both(bundle)

    def test_clean_base_and_configuration_split_pass_without_donation_resources(self):
        path = self.apk.with_suffix(".apks")
        language = io.BytesIO()
        with ZipFile(language, "w") as config:
            config.writestr("AndroidManifest.xml", b"manifest")
            config.writestr("resources.arsc", "Scanează pagini".encode("utf-16le"))
        with ZipFile(path, "w") as archive:
            archive.writestr("splits/base-master.apk", package())
            archive.writestr("splits/base-ro.apk", language.getvalue())
        parts = check_artifact(path, False)["parts"]
        self.assertEqual(0, parts["splits/base-ro.apk"]["dex"])
        self.assertEqual(1, parts["splits/base-master.apk"]["dex"])

    def test_duplicate_split_cannot_hide_a_forbidden_entry(self):
        path = self.apk.with_suffix(".apks")
        with ZipFile(path, "w") as archive:
            archive.writestr("base.apk", package(**{"classes.dex": b"donation_title"}))
            with self.assertWarns(UserWarning):
                archive.writestr("base.apk", package())
        self.reject_both(path, "duplicate split")

    def test_one_localized_split_is_enough_to_fail(self):
        path = self.apk.with_suffix(".apks")
        with ZipFile(path, "w") as archive:
            archive.writestr("splits/base-master.apk", package())
            archive.writestr("splits/base-ro.apk", package(**{
                "resources.arsc": "Vezi pagina de donații".encode("utf-16le")
            }))
        self.reject_both(path)

    def test_empty_archive_or_manifest_without_code_cannot_pass(self):
        with ZipFile(self.apk, "w"):
            pass
        self.reject_both(self.apk, "incomplete manifest")
        with ZipFile(self.apk, "w") as archive:
            archive.writestr("AndroidManifest.xml", b"manifest")
        self.reject_both(self.apk, "no compiled base")


if __name__ == "__main__":
    unittest.main()
