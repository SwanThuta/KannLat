"""Regression cases for the count evidence consumed by the Android review form."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "rescuelink-core/src/main/python"))
from rescuelink_bridge import analyze_json


class PeopleCountTests(unittest.TestCase):
    def analyze(self, text):
        return json.loads(analyze_json(text))

    def test_clear_reported_groups(self):
        for text in ("Five people are trapped.", "There are 5 people trapped.",
                     "လူ ၅ ယောက် ပိတ်မိနေပါတယ်။", "လူငါးယောက် ပိတ်မိနေတယ်။"):
            with self.subTest(text=text):
                result = self.analyze(text)
                self.assertEqual(result["minimum_people"], 5)
                self.assertEqual(result["count_source"], "reported_group")
                self.assertNotIn("count_source", result["needs_confirmation"])

    def test_age_group_estimate(self):
        result = self.analyze("ကလေး ၂ ယောက် လူကြီး ၃ ယောက် ပိတ်မိနေပါတယ်။")
        self.assertEqual(result["minimum_people"], 5)
        self.assertEqual((result["children"], result["adults"]), (2, 3))
        self.assertEqual(result["count_source"], "age_group_estimate")

    def test_ambiguous_and_subset_counts_require_review(self):
        for text in ("About 5 people are trapped.", "2 of 5 people are trapped.",
                     "5 people or 6 people are trapped."):
            with self.subTest(text=text):
                self.assertIn("count_source", self.analyze(text)["needs_confirmation"])


if __name__ == "__main__":
    unittest.main()
