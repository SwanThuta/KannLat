"""Regression tests for the optional Android review suggestions."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "rescuelink-core/src/main/python"))
from people_breakdown import extract_breakdown


class BreakdownTests(unittest.TestCase):
    def test_age_groups(self):
        for text in ("1 child 1 elder", "ကလေး ၁ ယောက် သက်ကြီး ၁ ယောက်",
                     "ကလေးတစ်ယောက် သက်ကြီးတစ်ယောက်"):
            with self.subTest(text=text):
                result = extract_breakdown(text)
                self.assertFalse(result["needs_review"])
                self.assertEqual((result["children"], result["elderly"]), (1, 1))

    def test_gender_and_children_are_separate(self):
        for text in ("1 man and 1 woman", "ယောက်ျား ၁ ယောက် မိန်းမ ၁ ယောက်"):
            with self.subTest(text=text):
                result = extract_breakdown(text)
                self.assertEqual((result["men"], result["women"], result["adults"]), (1, 1, None))
        result = extract_breakdown("1 boy 1 girl")
        self.assertEqual(result["children"], 2)
        self.assertIsNone(result["men"])
        self.assertIsNone(result["women"])

    def test_uncertain_or_conflicting(self):
        for text in ("about 1 child", "2 of 5 people", "1 child or 2 children",
                     "1 child. 2 children."):
            with self.subTest(text=text):
                self.assertTrue(extract_breakdown(text)["needs_review"])

    def test_age_and_gender_are_not_merged(self):
        result = extract_breakdown("2 adults including 1 man")
        self.assertTrue(result["needs_review"])
        result = extract_breakdown("2 adults, 1 man, 1 woman")
        self.assertEqual((result["adults"], result["men"], result["women"]), (2, 1, 1))


if __name__ == "__main__":
    unittest.main()
