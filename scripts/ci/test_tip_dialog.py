import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
A = "{http://schemas.android.com/apk/res/android}"
LAYOUT = ROOT / "app/src/main/res/layout/dialog_tip.xml"


class TipDialogLayoutTest(unittest.TestCase):
    def setUp(self):
        self.panel = ET.parse(LAYOUT).getroot()[0]
        self.notes = self.panel.find("ScrollView")
        self.footer = self.panel.find("LinearLayout")
        self.buttons = {node.get(A + "id").split("/")[-1]: node for node in self.footer}

    def test_long_notes_shrink_instead_of_pushing_buttons_offscreen(self):
        self.assertEqual(self.panel.get(A + "orientation"), "vertical")
        self.assertIsNotNone(self.notes.find("TextView"))
        self.assertEqual(self.notes.get(A + "layout_height"), "0dp")
        self.assertEqual(self.notes.get(A + "layout_weight"), "1")
        self.assertIsNone(self.notes.find("LinearLayout"))
        self.assertEqual(self.footer.get(A + "layout_height"), "wrap_content")
        self.assertEqual(set(self.buttons), {"leftBtn", "rightBtn"})

    def test_both_buttons_have_a_remote_focus_route_to_the_notes(self):
        self.assertEqual(self.notes.get(A + "nextFocusDown"), "@id/leftBtn")
        for button in self.buttons.values():
            self.assertEqual(button.get(A + "focusable"), "true")
            self.assertEqual(button.get(A + "nextFocusUp"), "@id/tipScroll")
        self.assertEqual(self.buttons["leftBtn"].get(A + "nextFocusRight"), "@id/rightBtn")
        self.assertEqual(self.buttons["rightBtn"].get(A + "nextFocusLeft"), "@id/leftBtn")

    def test_hotfix_uses_short_notes_for_legacy_unscrollable_update_dialogs(self):
        notes = (ROOT / "docs/releases/1.4.9.txt").read_text(encoding="utf-8").strip()
        self.assertNotIn("\n", notes)
        self.assertLessEqual(len(notes), 25)
