"""Android ICU adapter for the V5 optional Zawgyi conversion interface."""
from java import jclass


class Transliterator:
    def __init__(self, delegate):
        self.delegate = delegate

    @classmethod
    def createInstance(cls, name):
        try:
            icu = jclass("android.icu.text.Transliterator")
            return cls(icu.getInstance(name))
        except Exception as exc:
            raise RuntimeError("Android ICU Zawgyi conversion is unavailable") from exc

    def transliterate(self, text):
        try:
            return str(self.delegate.transliterate(text))
        except Exception as exc:
            raise RuntimeError("Android ICU conversion failed") from exc
