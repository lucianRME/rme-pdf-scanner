"""Guard the bilingual editor controls including the compact button and spoken labels."""
from pathlib import Path
import re
import unittest
from xml.etree import ElementTree

RES = Path(__file__).resolve().parents[2] / "privacy-resources/src/main/res"


def labels(directory):
    return {entry.attrib["name"]: entry.text for entry in
            ElementTree.parse(RES / directory / "page_actions.xml").findall("string")}


class EditorStringsTest(unittest.TestCase):
    def test_compact_romanian_save_label(self):
        # The full imperative stranded the last letter at 200% on 343 dp.
        labels_ro = labels("values-ro")
        self.assertEqual("Salvare", labels_ro["editor_save_short"])
        self.assertEqual("Salvează modificările", labels_ro["library_save_changes_action"])

    def test_editor_translation_and_placeholders(self):
        default, romanian = labels("values"), labels("values-ro")
        self.assertEqual(default.keys(), romanian.keys())
        for key in ("editor_save_short", "library_save_action", "library_save_changes_action",
                    "ocr_lighting_warning", "remove_selected_page", "confirm_remove_page",
                    "ocr_page_indicator", "ocr_next_page_action", "ocr_previous_page_action"):
            self.assertIn(key, default)
            self.assertNotEqual(default[key], romanian[key])
        for key, text in default.items():
            with self.subTest(key=key):
                self.assertTrue(romanian[key].strip())
                self.assertEqual(sorted(re.findall(r"%\d+\$[sd]", text)),
                                 sorted(re.findall(r"%\d+\$[sd]", romanian[key])))


if __name__ == "__main__":
    unittest.main()
