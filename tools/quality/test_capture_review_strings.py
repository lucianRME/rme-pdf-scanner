"""Public controls must preserve the information spoken by screen readers."""
import re
import unittest
from pathlib import Path
from xml.etree import ElementTree

RES = Path(__file__).resolve().parents[2] / "privacy-resources/src/main/res"


class CaptureReviewTranslationTest(unittest.TestCase):
    def test_capture_and_receipt_review_match_in_both_languages(self):
        for name in ("capture_review.xml", "receipt_review.xml"):
            def controls(locale):
                return {e.attrib["name"]: e for e in ElementTree.parse(RES / locale / name).getroot()}

            base = controls("values")
            ro = controls("values-ro")
            self.assertEqual(base.keys(), ro.keys())
            for key, element in ro.items():
                with self.subTest(key=key):
                    self.assertEqual(element.tag, base[key].tag)
                    if element.tag == "plurals":
                        self.assertEqual({e.attrib["quantity"] for e in element}, {"one", "few", "other"})
                    expected = base[key][0].text if element.tag == "plurals" else base[key].text
                    for value in (list(element) or [element]):
                        self.assertTrue(value.text.strip())
                        self.assertEqual(re.findall(r"%(?:\d+\$)?[ds%]", expected),
                                         re.findall(r"%(?:\d+\$)?[ds%]", value.text))
