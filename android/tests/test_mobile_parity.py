"""Compare the bundled mobile classifier and rules with the original V5.

Run with Python 3.11, joblib and scikit-learn 1.6.1 installed:
  python -B tests/test_mobile_parity.py --csv path/to/results_1000.csv
The CSV must contain a text column. No Android runtime is needed.
"""
import argparse
import csv
import importlib.util
import json
from pathlib import Path
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "rescuelink-core/src/main/python"))
sys.path.insert(0, str(ROOT / "reference/text"))
import joblib
import rescuelink_nlp_mobile as mobile
from mobile_classifier import MobileClassifier

spec = importlib.util.spec_from_file_location(
    "original_v5", ROOT / "reference/text/rescuelink_nlp_6000_v5.py")
original = importlib.util.module_from_spec(spec)
spec.loader.exec_module(original)

CASES = [
    "ရေကြီးလို့ ကလေးနှစ်ယောက် အိမ်ခေါင်မိုးပေါ်မှာ ပိတ်မိနေတယ်။",
    "ငလျင်လှုပ်ပြီး လူသုံးယောက် ပိတ်မိနေတယ်။",
    "မီးလောင်နေတယ်၊ အမြန်ကယ်ပေးပါ။",
    "တောင်ပေါ်က မြေပြိုလာတယ်။",
    "မုန်တိုင်းတိုက်နေတယ်။",
    "မုန်တိုင်းတိုက်တာလား ရေကြီးတာလား မသိဘူး။",
    "ရေမကြီးဘူး၊ မနေ့က ရေကြီးခဲ့တယ်။",
    "လူကြိးနှယောက ပိတမိနတယ",
    "Flood 3 children and 2 adults trapped need rescue",
    "လက်မှာ သွေးထွက်နေတယ် အသက်ရှူရခက်နေတယ်။",
    "ဒီနေ့ မိုးရွာမလား။",
    "", "  ", "hello", "ABC  \n  def", "၁၂၃၄၅",
]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--csv", type=Path)
    args = parser.parse_args()
    texts = list(CASES)
    if args.csv:
        with args.csv.open(encoding="utf-8-sig", newline="") as f:
            texts.extend(row["text"] for row in csv.DictReader(f) if row.get("text", "").strip())
    model = joblib.load(ROOT / "reference/text/disaster_model_for_text_6000.joblib")
    portable = MobileClassifier.load()
    if list(model.classes_) != portable.classes_:
        raise AssertionError("Class order mismatch")
    started = time.monotonic()
    max_error = 0.0
    mismatches = []
    for offset in range(0, len(texts), 64):
        batch = texts[offset:offset + 64]
        a, b = model.predict_proba(batch), portable.predict_proba(batch)
        for row_a, row_b in zip(a, b):
            max_error = max(max_error, max(abs(float(x) - y) for x, y in zip(row_a, row_b)))
    for index, text in enumerate(texts):
        if not text.strip():
            continue
        a = original.extract_sos(text, encoding="unicode")
        b = mobile.extract_sos(text, encoding="unicode")
        if a != b:
            mismatches.append({"index": index, "different_fields":
                [key for key in a if a[key] != b.get(key)]})
    report = {"texts": len(texts), "max_probability_absolute_error": max_error,
              "feature_mismatches": len(mismatches), "examples": mismatches[:10],
              "encoding": "unicode", "seconds": round(time.monotonic() - started, 2)}
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if max_error > 1e-10 or mismatches:
        raise SystemExit(1)

if __name__ == "__main__":
    main()
