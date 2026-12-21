"""Pure-Python inference for the exported TF-IDF character logistic regression."""
import json
import math
import re
from collections import Counter
from pathlib import Path


class MobileClassifier:
    def __init__(self, data):
        if data["format"] != "rescuelink-char-tfidf-logreg-v1":
            raise ValueError("Unsupported classifier format")
        self.classes_ = data["classes"]
        self.vocab = data["vocabulary"]
        self.idf = data["idf"]
        self.coef = data["coef"]
        self.intercept = data["intercept"]
        self.min_n, self.max_n = data["ngram_range"]
        if len(self.coef) != len(self.classes_) or len(self.idf) != len(self.vocab):
            raise ValueError("Inconsistent classifier dimensions")

    @classmethod
    def load(cls, path=None):
        if path:
            with open(path, encoding="utf-8") as f:
                return cls(json.load(f))
        import rescuelink_data
        path = Path(rescuelink_data.__file__).with_name("text_classifier.json")
        return cls(json.loads(path.read_text(encoding="utf-8")))

    def predict_proba(self, texts):
        rows = []
        for text in texts:
            # Match scikit-learn's char analyzer, including whitespace folding.
            text = re.sub(r"\s\s+", " ", text.lower())
            counts = Counter(
                self.vocab[gram]
                for n in range(self.min_n, self.max_n + 1)
                for i in range(max(0, len(text) - n + 1))
                if (gram := text[i:i + n]) in self.vocab
            )
            weighted = {i: count * self.idf[i] for i, count in counts.items()}
            norm = math.sqrt(sum(v * v for v in weighted.values()))
            if norm:
                weighted = {i: v / norm for i, v in weighted.items()}
            scores = [
                bias + sum(weights[i] * v for i, v in weighted.items())
                for weights, bias in zip(self.coef, self.intercept)
            ]
            maximum = max(scores)
            exps = [math.exp(s - maximum) for s in scores]
            total = sum(exps)
            rows.append([e / total for e in exps])
        return rows
