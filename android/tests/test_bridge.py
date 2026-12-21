"""Desktop smoke tests for the same JSON bridge used by Android."""
import json
from pathlib import Path
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "rescuelink-core/src/main/python"))
from rescuelink_bridge import analyze_json

FIELDS = {
    "disaster_type", "total_people", "minimum_people", "children", "adults",
    "elderly", "pregnant_women", "disabled_people", "injured_people",
    "situation", "injury_status", "breathing_status", "bleeding_status",
    "body_parts", "descriptive_location", "gps_coordinates", "rescue_needs",
    "needs_confirmation", "count_source", "verification_status",
}

class BridgeTests(unittest.TestCase):
    def test_unicode_and_context(self):
        context = {"location": "Test place", "gps_coordinates": {"latitude": 16.8, "longitude": 96.1},
                   "encoding": "unicode"}
        result = json.loads(analyze_json(
            "ရေကြီးလို့ ကလေးနှစ်ယောက် အိမ်ခေါင်မိုးပေါ်မှာ ပိတ်မိနေတယ်။",
            json.dumps(context)))
        self.assertEqual(set(result), FIELDS)
        self.assertEqual(result["disaster_type"], "flood")
        self.assertEqual(result["children"], 2)
        self.assertEqual(result["minimum_people"], 2)
        self.assertEqual(result["gps_coordinates"], context["gps_coordinates"])
        self.assertEqual(result["descriptive_location"], "Test place")
        self.assertEqual(result["verification_status"], "unverified")

    def test_invalid_coordinates(self):
        with self.assertRaises(ValueError):
            analyze_json("Flood", '{"gps_coordinates":{"latitude":100,"longitude":96}}')

    def test_blank_message(self):
        with self.assertRaises(ValueError):
            analyze_json("   ")

if __name__ == "__main__":
    unittest.main()
