"""Export a trusted, compatible scikit-learn pipeline to the mobile JSON format."""
import argparse
import json
from pathlib import Path
import joblib

def main():
    p = argparse.ArgumentParser()
    p.add_argument("model", type=Path)
    p.add_argument("output", type=Path)
    args = p.parse_args()
    model = joblib.load(args.model)  # Only load a trusted joblib file.
    if len(model.steps) != 2:
        raise ValueError("Expected exactly two pipeline steps")
    vector, clf = model.steps[0][1], model.steps[1][1]
    expected = {"analyzer": "char", "binary": False, "lowercase": True, "norm": "l2",
                "preprocessor": None, "strip_accents": None, "sublinear_tf": False,
                "use_idf": True, "ngram_range": (2, 4)}
    if any(vector.get_params()[k] != v for k, v in expected.items()):
        raise ValueError("Unsupported vectorizer configuration")
    if clf.solver != "lbfgs" or len(clf.classes_) != 6:
        raise ValueError("Expected six-class lbfgs logistic regression")
    vocab = {str(k): int(v) for k, v in vector.vocabulary_.items()}
    if sorted(vocab.values()) != list(range(len(vocab))):
        raise ValueError("Non-contiguous vocabulary")
    data = {"format": "rescuelink-char-tfidf-logreg-v1",
            "classes": list(map(str, clf.classes_)), "ngram_range": list(vector.ngram_range),
            "vocabulary": vocab, "idf": vector.idf_.tolist(),
            "coef": clf.coef_.tolist(), "intercept": clf.intercept_.tolist()}
    args.output.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":"),
                                      allow_nan=False), encoding="utf-8")

if __name__ == "__main__":
    main()
