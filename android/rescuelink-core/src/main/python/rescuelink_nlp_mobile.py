# Adapted from RescueLink V5 for Android; see README.md.
"""RescueLink Burmese and English SOS analysis v5 for the 6,000-row model.

The bundled portable classifier and knowledge base are in rescuelink_data.
Counts and health fields are rule-based estimates
that require human review. Grandparents are included in elderly.
"""

import re
import unicodedata
from pathlib import Path

import rescuelink_data
from mobile_classifier import MobileClassifier


KB_PATH = Path(rescuelink_data.__file__).with_name("rescuelink_kb.json")


def _load_knowledge_base():
    import json

    try:
        with Path(rescuelink_data.__file__).with_name("rescuelink_kb.json").open(encoding="utf-8-sig") as handle:
            kb = json.load(handle)
    except (OSError, ValueError) as exc:
        raise RuntimeError(f"Cannot read RescueLink KB at {KB_PATH}: {exc}") from exc
    if not isinstance(kb, dict) or kb.get("schema_version") != 1:
        raise ValueError(f"Unsupported RescueLink KB schema in {KB_PATH}")
    for key in ("number_units", "myanmar_spelling", "english_spelling", "role_aliases",
                "english_role_aliases", "myanmar_hazard_phrases",
                "english_hazard_phrases", "body_part_aliases", "rescue_need_phrases"):
        if not isinstance(kb.get(key), dict):
            raise ValueError(f"KB section {key!r} must be an object")
    for key in ("person_count_classifiers", "person_count_markers"):
        values = kb.get(key)
        if values is not None and (
            not isinstance(values, list)
            or any(not isinstance(v, str) or not v.strip() for v in values)
        ):
            raise ValueError(f"KB section {key!r} must be a list of nonempty strings")
    for word, value in kb["number_units"].items():
        if not isinstance(word, str) or not word.strip() or type(value) is not int or not 0 <= value <= 9:
            raise ValueError("number_units must map words to integers from 0 to 9")
    for section in ("myanmar_spelling", "english_spelling", "role_aliases",
                    "english_role_aliases", "myanmar_hazard_phrases",
                    "english_hazard_phrases", "body_part_aliases", "rescue_need_phrases"):
        for key, values in kb[section].items():
            if (not isinstance(key, str) or not key.strip() or not isinstance(values, list)
                    or any(not isinstance(v, str) or not v.strip() for v in values)):
                raise ValueError(f"Invalid KB entry in {section}: {key!r}")
    for section in ("myanmar_hazard_phrases", "english_hazard_phrases"):
        if set(kb[section]) - {"flood", "fire", "earthquake", "landslide", "storm"}:
            raise ValueError(f"Unknown disaster label in {section}")
    allowed = {
        "role_aliases": {"children", "adults", "elderly", "grandparents", "grandmother",
                         "grandfather", "uncle", "aunt", "mother", "father", "parent",
                         "husband", "wife", "spouse", "brother", "sister", "pregnant",
                         "disabled", "injured", "people", "total"},
        "body_part_aliases": {"hand_or_arm", "foot_or_leg", "head", "face", "neck",
                              "chest", "abdomen", "back", "knee"},
        "rescue_need_phrases": {"boat", "medical_assistance", "food", "drinking_water",
                                "shelter", "evacuation", "rescue"},
    }
    for section, labels in allowed.items():
        if set(kb[section]) - labels:
            raise ValueError(f"Unknown output label in {section}")
    for section in ("myanmar_spelling", "english_spelling", "role_aliases"):
        owners = {}
        for key, values in kb[section].items():
            # Spelling keys are canonical forms; role keys are output labels.
            words = values if section == "role_aliases" else [key, *values]
            for word in words:
                word = unicodedata.normalize("NFC", word).casefold().strip()
                if word in owners and owners[word] != key:
                    raise ValueError(f"Conflicting alias in {section}: {word!r}")
                owners[word] = key
    return kb


_KB = _load_knowledge_base()

_MODEL = None
LABELS = {"flood", "fire", "earthquake", "landslide", "storm", "other"}


def load_model(path=None):
    """Load only a model file you trust. Return the loaded classifier."""
    global _MODEL
    candidate = MobileClassifier.load(path)
    classes = set(str(c).strip().lower() for c in getattr(candidate, "classes_", ()))
    if classes != LABELS or not callable(getattr(candidate, "predict_proba", None)):
        raise ValueError(f"Expected six-class probabilistic RescueLink model; got {sorted(classes)}")
    _MODEL = candidate
    return _MODEL


def _normalize(text):
    return unicodedata.normalize("NFC", text)


def _compact(text):
    return re.sub(r"[\s\u200b\u200c\u200d\ufeff]+", "", _normalize(text))


# Burmese unit words and possible typing variants. Nonstandard forms are
# interpreted only in a number position and flagged for confirmation.
# Burmese/ASCII digits are handled separately in to_number().
_UNITS = _KB["number_units"]
_STANDARD_UNITS = {_normalize(w) for w in (
    "တစ်", "နှစ်", "သုံး", "လေး", "ငါး", "ခြောက်", "ခုနစ်", "ခုနှစ်", "ရှစ်", "ကိုး",
)}
_UNITS = {_normalize(word): value for word, value in _UNITS.items()}
NUMBERS = {}
_STANDARD_NUMBER_FORMS = set()


def _register_number(word, value, standard=False):
    word = _normalize(word)
    if word in NUMBERS and NUMBERS[word] != value:
        raise ValueError(f"Conflicting number spelling: {word}")
    NUMBERS[word] = value
    if standard:
        _STANDARD_NUMBER_FORMS.add(word)


for word, value in (("သုည", 0), ("ဆယ်", 10), ("တစ်ဆယ်", 10), ("တဆယ်", 10)):
    _register_number(word, value, word != "တဆယ်")
for word, value in _UNITS.items():
    _register_number(word, value, word in _STANDARD_UNITS)

# A common dropped-final-letter form, accepted only in a count context.
_register_number("နှ", 2)

for tens, standard_stem in {1: "တစ်", 2: "နှစ်", 3: "သုံး", 4: "လေး", 5: "ငါး"}.items():
    stems = [word for word, value in _UNITS.items() if value == tens]
    for stem in stems:
        _register_number(stem + "ဆယ်", tens * 10, stem == standard_stem)
        if tens == 5:
            continue
        prefixes = [stem + ending for ending in ("ဆယ့်", "ဆယ့်", "ဆယ်")]
        if tens == 1 and stem == standard_stem:
            prefixes += ["ဆယ့်", "ဆယ့်"]
        for prefix in prefixes:
            for unit, value in _UNITS.items():
                # Avoid combining two misspelled components into a guess.
                if stem != standard_stem and unit not in _STANDARD_UNITS:
                    continue
                standard = (stem == standard_stem and unit in _STANDARD_UNITS
                            and prefix in (standard_stem + "ဆယ့်", "ဆယ့်"))
                _register_number(prefix + unit, tens * 10 + value, standard)

_NONSTANDARD_NUMBER_FORMS = set(NUMBERS) - _STANDARD_NUMBER_FORMS
DIGITS = str.maketrans("၀၁၂၃၄၅၆၇၈၉", "0123456789")
NUMBER_PATTERN = r"(?:[၀-၉0-9]{1,4}|" + "|".join(
    re.escape(k) for k in sorted(NUMBERS, key=len, reverse=True)
) + ")"


def to_number(value):
    value = _compact(value)
    if value in NUMBERS:
        return NUMBERS[value]
    if re.fullmatch(r"[၀-၉0-9]{1,4}", value):
        return int(value.translate(DIGITS))
    return None



_HAZARDS = {
    # Flowing water and a water crossing alone do not establish flooding.
    "flood": (
        r"ရေ(?:တွေ|တေ)?(?:တက်|ဝင်|ကြီး|လွှမ်း)"
        r"|(?:အိမ်|ရွာ|လမ်း|တံတား|ရပ်ကွက်|ကျေးရွာ|မြို့နယ်)"
        r"(?:တွေ|တေ|များ)?(?:မှာ|မာ|က|ကို)?ရေ(?:မြုပ်|ကျော်)"
        r"|ရေမြုပ်(?:နေတဲ့|သွားတဲ့)?(?:အိမ်|ရွာ|လမ်း|တံတား|ရပ်ကွက်)"
    ),
    "fire": r"(?:မီး|မိး)(?:တွေ|တေ)?လောင်",
    "earthquake": r"(?:ငလျင်|ငလင်)(?:တွေ|တေ)?(?:လှုပ်|ဖြစ်|ကြောင့်)",
    "landslide": r"မြေ(?:တွေ|တေ)?ပြို",
    "storm": r"(?:မုန်တိုင်း(?:တိုက်|ဝင်|ကြောင့်|ဖြစ်)|ဆိုင်ကလုန်း(?:တိုက်|ဝင်|ကြောင့်)|လေပြင်း(?:တိုက်|ကြောင့်)|လေပြင်တိုက်)",
}

for _label, _phrases in _KB["myanmar_hazard_phrases"].items():
    if _phrases:
        _HAZARDS[_label] = "(?:" + _HAZARDS[_label] + "|" + "|".join(
            re.escape(_compact(p)) for p in _phrases
        ) + ")"


def _hazard_reports(text):
    compact = _compact(text)
    active, nonactual = [], False
    for label, pattern in _HAZARDS.items():
        for match in re.finditer(pattern, compact):
            after = compact[match.end():]
            if re.match(r"(?:ခတ်|လာ|နေတာ|တာ|တယ်ဆိုတာ)?(?:မဟုတ်|မနေ|မယ်|မည်|မလား|နိုင်|ဘူး|လား)", after):
                nonactual = True
                continue
            active.append(label)
            break
    english_active, english_nonactual = _english_hazard_reports(text)
    active = list(dict.fromkeys(active + english_active))
    return active, nonactual or english_nonactual


def _en(pattern):
    """Match English words next to either Latin or Myanmar text."""
    return re.compile(r"(?<![A-Za-z])(?:" + pattern + r")(?![A-Za-z])", re.I)


def _kb_matches(text, phrase):
    """Search a literal KB phrase. Myanmar spacing may vary."""
    if re.search(r"[A-Za-z]", phrase):
        return text, _en(re.escape(phrase)).finditer(text)
    compact = _compact(text)
    return compact, re.finditer(re.escape(_compact(phrase)), compact)


_EN_HAZARDS = {
    "flood": r"flood\s*waters?|flood(?:ing|ed|s)?|rising water|water (?:is )?rising",
    "fire": r"fire|on fire|burning",
    "earthquake": r"earthquakes?|quakes?|tremors?",
    "landslide": r"landslides?|mudslides?|mudflows?",
    "storm": r"storms?|cyclones?|typhoons?|hurricanes?|strong winds?",
}

for _label, _phrases in _KB["english_hazard_phrases"].items():
    if _phrases:
        _EN_HAZARDS[_label] = "(?:" + _EN_HAZARDS[_label] + "|" + "|".join(
            re.escape(p) for p in _phrases
        ) + ")"


def _english_hazard_reports(text):
    active, nonactual = [], False
    for label, pattern in _EN_HAZARDS.items():
        for match in _en(pattern).finditer(text):
            before, after = text[:match.start()], text[match.end():]
            # A warning, drill, negation or forecast is not a current event.
            if (re.search(r"\b(?:no|not|without|if|possible|potential|forecast of|"
                          r"risk of|warning of|may be|might be|could be|no sign of|"
                          r"don't see|do not see)"
                          r"\s+(?:an?\s+|any\s+)?$", before, re.I)
                or re.match(r"\s+(?:warning|forecast|watch|drill|simulation|"
                            r"alarm|station|department|service|brigade|engine|fighter|truck|"
                            r"extinguisher|might|may|could|will)\b", after, re.I)
                or re.match(r"\s+(?:(?:is|was|has been)\s+)?not\b", after, re.I)
                or re.match(r"\s*(?:မဖြစ်|မတိုက်|မလောင်|မဟုတ်|မရှိ|မယ်|လား)", after)):
                nonactual = True
                continue
            active.append(label)
            break
    return active, nonactual


def _status(text, positive, negative, yes, no):
    compact = _compact(text)
    negative_matches = list(re.finditer(negative, compact))
    remaining = re.sub(negative, "", compact)
    positive_matches = list(re.finditer(positive, remaining))
    # Questions and conditional statements need a human check.
    if re.search(r"(?:လား|မလား|ဆိုရင်|ဖြစ်ရင်)[၊။]", compact) and (negative_matches or positive_matches):
        return "unknown"
    if negative_matches and positive_matches:
        return "unknown"
    if negative_matches:
        return no
    return yes if positive_matches else "unknown"


def _detect_burmese_bleeding(text):
    blood = r"(?:သွေး(?:တွေ|တေ)?|(?i:blood))"
    return _status(text, blood + r"ထွက်", blood + r"(?:မထွက်|ထွက်မနေ|ထွက်(?:တာ|နေတယ်ဆိုတာ)မဟုတ်)",
                   "bleeding_reported", "no_bleeding_reported")


def _detect_burmese_injury(text):
    return _status(text, r"ဒဏ်ရာ(?:ရ|ရှိ)",
                   r"ဒဏ်ရာ(?:မရ|မရှိ|ရ(?:သူ|တဲ့သူ)(?:လည်း|လဲ)?မရှိ|ရ(?:တာ|နေတယ်ဆိုတာ)မဟုတ်)",
                   "injured", "no_injury")


def _detect_burmese_breathing(text):
    compact = _compact(text)
    if re.search(r"အသက်(?:မရှူ|ရှူမနေ)(?:ဘူး|ပါ|တော့|$)", compact):
        return "not_breathing_reported"
    if re.search(r"အသက်ရှူ(?:ရ(?:တာ|လည်း|တာလည်း|လို့)?|တာ)?(?:အဆင်မပြေ|ခက်|ကြပ်|မဝ|မရ|အခက်အခဲ|ခက(?=န|တ|$)|ကြပ(?=န|တ|$))", compact):
        return "difficulty_reported"
    return "unknown"


def _find_burmese_body_parts(text):
    compact = _compact(text)
    patterns = {
        "hand_or_arm": r"လက်မောင်း|လက်ဖဝါး|လက်ချောင်း|လက်(?:မှာ|မာ|နာ|ဒဏ်ရာ|သွေး)",
        "foot_or_leg": r"ခြေထောက်|ခြေဖဝါး|ခြေ(?:မှာ|မာ|နာ|ဒဏ်ရာ|သွေး)",
        "head": r"ဦးခေါင်း|ခေါင်း(?:မှာ|မာ|နာ|ထိ|ဒဏ်ရာ|သွေး)",
        "face": r"မျက်နှာ(?:မှာ|မာ|နာ|ထိ|ဒဏ်ရာ|သွေး)",
        "neck": r"လည်ပင်း", "chest": r"ရင်ဘတ်", "abdomen": r"ဗိုက်(?:မှာ|မာ|နာ|ဒဏ်ရာ|သွေး)",
        "back": r"ကျော(?:မှာ|မာ|နာ|ထိ|ဒဏ်ရာ|သွေး)", "knee": r"ဒူး(?:မှာ|မာ|နာ|ထိ|ဒဏ်ရာ|သွေး)",
    }
    return [part for part, pattern in patterns.items() if re.search(pattern, compact)]


def _detect_burmese_situation(text):
    compact = _compact(text)
    if re.search(r"မပိတ်မိ|ပိတ်မိ(?:မနေ|တာမဟုတ်|နေတယ်ဆိုတာမဟုတ်|နေသူမရှိ)", compact):
        return "unknown"
    trapped = bool(re.search(r"ပိတ်မိ|ထွက်မရ|ထွက်လို့မရ", compact))
    if trapped and re.search(r"အိမ်ခေါင်မိုးပေါ်|အမိုးပေါ်|အိမ်ခေါင်ပေါ်", compact):
        return "trapped_on_rooftop"
    if trapped:
        return "trapped"
    if re.search(r"ပြန်လာလို့မရ|ပြန်မရောက်နိုင်", compact):
        return "stranded"
    if re.search(r"လမ်း[^၊။]{0,25}(?:ပိတ်|ပြတ်)", compact):
        return "access_blocked"
    if re.search(r"ရွှေ့[^၊။]{0,15}(?:လို|ကူညီ|ပေးပါ)|(?:evacuation|evacuate)(?:လို|လိုအပ်)", compact, re.I):
        return "evacuation_needed"
    if re.search(r"(?:road|street)(?:is|was)?(?:ပိတ်|ပိတ)(?:နေ|တယ်|တယ|ပါ|$)", compact, re.I):
        return "access_blocked"
    return "unknown"


def _extract_burmese_location(text):
    """Find an explicitly labelled location or a township/ward/village name."""
    text = _normalize(text)
    match = re.search(r"(?:တည်နေရာ|နေရာ)\s*[:：]\s*([^၊။\n]{2,60})", text)
    if match:
        return match.group(1).strip()
    pattern = r"(?<![\u1000-\u109f])([\u1000-\u109f]{2,20}?(?:မြို့နယ်|ရပ်ကွက်|ကျေးရွာ))(?=မှာ|မာ|တွင်|၌|က|[\s၊။]|$)"
    names = list(dict.fromkeys(re.findall(pattern, text)))
    return names[0] if len(names) == 1 else None



_SPELLING_GROUPS = _KB["myanmar_spelling"]
_SPELLING_MAP = {
    _normalize(variant): _normalize(canonical)
    for canonical, variants in _SPELLING_GROUPS.items()
    for variant in variants
}
for _canonical in _SPELLING_GROUPS:
    _SPELLING_MAP.setdefault(_normalize(_canonical), _normalize(_canonical))


def _normalize_burmese_spelling(text, protected_terms=()):
    """Return (normalized text, changes). Protect names with protected_terms."""
    if not isinstance(text, str):
        raise TypeError("text must be a string")
    text = _normalize(text)
    protected = {_normalize(term) for term in protected_terms
                 if isinstance(term, str) and term}
    alternatives = sorted(set(_SPELLING_MAP) | protected, key=lambda s: (-len(s), s))
    def spelling_pattern(s):
        escaped = re.escape(s)
        if s in protected or _SPELLING_MAP.get(s, s) == s:
            return escaped
        # Do not replace a partial syllable before another combining mark.
        # Short blood variants need a bleeding phrase to avoid altering words
        # such as သွေဖည်.
        if s in {"သွေ", "သွီး", "သွေိး"}:
            return escaped + r"(?=\s*(?:တွေ|တေ)?\s*(?:ထွက်|လွန်|ယို|စီး|တိတ်|မထွက်))"
        return escaped + r"(?![\u102b-\u103e])"

    pattern = re.compile("|".join(spelling_pattern(s) for s in alternatives))

    changes = []

    def replace(match):
        original = match.group()
        corrected = original if original in protected else _SPELLING_MAP.get(original, original)
        if corrected != original:
            changes.append({"from": original, "to": corrected})
        return corrected

    normalized = pattern.sub(replace, text)
    # Colloquial locative spelling, limited to common body/location words.
    protected_spans = []
    for term in protected:
        protected_spans.extend(m.span() for m in re.finditer(re.escape(term), normalized))

    def fix_locative(match):
        if any(start <= match.start() and match.end() <= end for start, end in protected_spans):
            return match.group()
        original = match.group()
        corrected = match.group(1) + "မှာ"
        changes.append({"from": original, "to": corrected})
        return corrected

    normalized = re.sub(r"(လက်|ခြေ|အခန်းထဲ|အိမ်ထဲ|ခေါင်မိုးပေါ်)မာ(?=\s|သွေး|ဒဏ်ရာ|ပိတ်မိ|$)",
                        fix_locative, normalized)
    return normalized, changes


_EN_SPELLING = _KB["english_spelling"]
_EN_SPELLING_MAP = {variant.lower(): correct.lower() for correct, variants in _EN_SPELLING.items()
                    for variant in variants}
_EN_SPELLING_PATTERN = re.compile(
    r"(?<![A-Za-z])(?:" + "|".join(map(re.escape, _EN_SPELLING_MAP)) + r")(?![A-Za-z])",
    re.I,
)

_WATER_PHRASE = re.compile(
    r"(?:ယေ|ရေ)(?P<plural>တွေ|တေွ|တေ|ဒွေ)?(?P<neg>မ)?"
    r"(?:တက်|တက့်|တက|တတ်)(?![\u102b-\u103e])"
)
_BLOOD_PHRASE = re.compile(
    r"(?P<blood>သွေး|သွေိး|သွေ|သွီး|သွး|(?i:blood))[ \t]*"
    r"(?P<plural>တွေ|တေွ|တေ|ဒွေ)?[ \t]*(?P<neg>မ)?"
    r"(?:ထွက်|ထွက့်|ထွက|ထက)(?![\u102b-\u103e])"
)


def _repair_coupled_typos(text, protected_terms):
    """Repair adjacent errors in water/blood phrases while retaining negation."""
    changes = []
    protected = [_normalize(t) for t in protected_terms]

    def apply(pattern, replacement, value):
        spans = [m.span() for term in protected
                 for m in re.finditer(re.escape(term), value, re.I)]

        def replace(match):
            if any(a < match.end() and match.start() < b for a, b in spans):
                return match.group()
            corrected = replacement(match)
            if corrected != match.group():
                changes.append({"from": match.group(), "to": corrected})
            return corrected

        return pattern.sub(replace, value)

    text = apply(_WATER_PHRASE, lambda m: (
        "ရေ" + ("တွေ" if m.group("plural") else "")
        + (m.group("neg") or "") + "တက်"
    ), text)
    text = apply(_BLOOD_PHRASE, lambda m: (
        (m.group("blood") + " " if m.group("blood").lower() == "blood" else "သွေး")
        + ("တွေ" if m.group("plural") else "")
        + (m.group("neg") or "") + "ထွက်"
    ), text)
    return text, changes


def _normalize_sos_spelling_base(text, protected_terms=()):
    protected_terms = tuple(t for t in protected_terms if isinstance(t, str) and t)
    text, phrase_changes = _repair_coupled_typos(_normalize(text), protected_terms)
    text, changes = _normalize_burmese_spelling(text, protected_terms)
    changes = phrase_changes + changes
    spans = [m.span() for term in protected_terms
             for m in re.finditer(re.escape(_normalize(term)), text, re.I)]

    def replace(match):
        if any(start <= match.start() and match.end() <= end for start, end in spans):
            return match.group()
        original = match.group()
        corrected = _EN_SPELLING_MAP[original.lower()]
        if original.isupper():
            corrected = corrected.upper()
        elif original.istitle():
            corrected = corrected.title()
        changes.append({"from": original, "to": corrected})
        return corrected

    return _EN_SPELLING_PATTERN.sub(replace, text), changes



# RescueLink's 20-feature output. Age groups are estimates until reviewed.
_ROLE_ALIASES = _KB["role_aliases"]
_ROLE = {_normalize(alias): role for role, aliases in _ROLE_ALIASES.items() for alias in aliases}
_ROLE_PATTERN = re.compile(
    "(?P<role>" + "|".join(
        re.escape(a) + (r"(?!(?:ဆယ်|ဆယ့်|ဆယ့်))" if a == "ကလေးလေး" else "")
        for a in sorted(_ROLE, key=len, reverse=True)
    )
    + rf")(?:တွေ|တေ|များ|တို့)?(?P<number>{NUMBER_PATTERN})(?:ယောက်|ဦး|ပါး)"
    + r"(?![\u102b-\u103e]|ယက်)"
)
_AGE_HINTS = {_normalize(a) for a in (
    "ယောက်ျားလေး", "ယောကျ်ားလေး", "မိန်းကလေး", "သားငယ်", "သမီးငယ်",
    "သားလေး", "သမီးလေး", "ယောက်ျား", "ယောကျ်ား", "ယောက်ကျား", "ယောကျာ်း",
    "မိန်းမ", "အမျိုးသား", "အမျိုးသမီး",
)}


# English number words are converted only inside a counted person phrase.
_EN_ONES = ("zero", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen",
            "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
_EN_NUMBERS = {word: n for n, word in enumerate(_EN_ONES)}
for _ten, _word in enumerate(("twenty", "thirty", "forty", "fifty", "sixty",
                               "seventy", "eighty", "ninety"), start=2):
    _EN_NUMBERS[_word] = _ten * 10
    for _unit in range(1, 10):
        for _separator in (" ", "-"):
            _EN_NUMBERS[_word + _separator + _EN_ONES[_unit]] = _ten * 10 + _unit

_EN_NUMBER = (r"(?:[၀-၉0-9]{1,4}|"
              + "|".join(re.escape(w) for w in sorted(_EN_NUMBERS, key=len, reverse=True))
              + r")")
_EN_ROLES = {
    "children": r"children|child|kids?|babies|baby|boys?|girls?",
    "adults": r"adults?|adult people",
    "elderly": r"elderly(?: people| persons?)?|older (?:adults?|people|persons?)|seniors?|old people",
    "grandmother": r"grandmothers?|grandmas?|grannies",
    "grandfather": r"grandfathers?|grandpas?",
    "grandparents": r"grandparents?",
    "uncle": r"uncles?", "aunt": r"aunts?|aunties",
    "mother": r"mothers?|moms?|mums?", "father": r"fathers?|dads?",
    "parent": r"parents?", "husband": r"husbands?", "wife": r"wives|wife",
    "spouse": r"spouses?", "brother": r"brothers?", "sister": r"sisters?",
    "pregnant": r"pregnant (?:women|woman|people|persons?)",
    "disabled": r"disabled (?:people|persons?)|people with disabilities",
    "injured": r"injured (?:people|persons?|patients?)|wounded (?:people|persons?)",
    "people": r"people|persons?|individuals?",
}

for _role, _aliases in _KB["english_role_aliases"].items():
    if _role not in _EN_ROLES:
        raise ValueError(f"Unknown English role in KB: {_role}")
    if _aliases:
        _EN_ROLES[_role] = "(?:" + _EN_ROLES[_role] + "|" + "|".join(
            re.escape(a) for a in sorted(_aliases, key=len, reverse=True)
        ) + ")"

_ROLE_CANONICAL = {
    "children": "ကလေး", "adults": "လူကြီး", "elderly": "သက်ကြီးရွယ်အို",
    "grandmother": "အဘွား", "grandfather": "အဘိုး", "grandparents": "အဘိုးအဖွား",
    "uncle": "ဦးလေး", "aunt": "အဒေါ်", "mother": "အမေ", "father": "အဖေ",
    "parent": "မိဘ", "husband": "ခင်ပွန်း", "wife": "ဇနီး", "spouse": "အိမ်ထောင်ဖက်",
    "brother": "အစ်ကို", "sister": "အစ်မ", "pregnant": "ကိုယ်ဝန်ဆောင်",
    "disabled": "မသန်စွမ်းသူ", "injured": "ဒဏ်ရာရသူ", "people": "လူ",
    "total": "စုစုပေါင်း",
}
_EN_ROLE_PATTERN = "|".join(
    f"(?P<{role}>{pattern})" for role, pattern in _EN_ROLES.items()
)
_EN_COUNT_AFTER = re.compile(
    rf"(?<![A-Za-z0-9၀-၉])(?P<number>{_EN_NUMBER})\s*(?:{_EN_ROLE_PATTERN})(?![A-Za-z])",
    re.I,
)
# Separate compiled patterns avoid duplicate group names in one expression.
_EN_COUNT_BEFORE = re.compile(
    rf"(?<![A-Za-z])(?:{_EN_ROLE_PATTERN})\s*[:：=]?\s*(?P<number>{_EN_NUMBER})(?![A-Za-z0-9၀-၉])",
    re.I,
)
_EN_TOTAL = re.compile(
    rf"(?<![A-Za-z])(?:in\s+total|total(?:\s+of)?)\s*[:：=]?\s*"
    rf"(?P<number>{_EN_NUMBER})\s*(?:people|persons?|individuals?)(?![A-Za-z])"
    rf"|(?<![A-Za-z0-9၀-၉])(?P<after>{_EN_NUMBER})\s*(?:people|persons?)\s+(?:in\s+)?total\b"
    rf"|(?<![A-Za-z])total\s*[:：=]\s*(?P<labelled>{_EN_NUMBER})(?![A-Za-z0-9၀-၉])",
    re.I,
)
_EN_INJURED_COUNT = re.compile(
    rf"(?<![A-Za-z0-9၀-၉])(?P<number>{_EN_NUMBER})\s*"
    r"(?P<group>people|persons?|children|child|kids?|adults?)"
    r"\s+(?:(?:are|were|is|was)\s+)?(?:injured|hurt|wounded)(?![A-Za-z])",
    re.I,
)
_MY_ROLE = "|".join(re.escape(a) for a in sorted(_ROLE, key=len, reverse=True))
_MY_COUNT_EN = re.compile(
    rf"(?P<role>{_MY_ROLE})\s*(?P<number>{_EN_NUMBER})\s*(?:ယောက်|ဦး|ပါး|people|persons?)(?![A-Za-z])",
    re.I,
)
_EN_COUNT_MY = re.compile(
    rf"(?<![A-Za-z0-9၀-၉])(?P<number>{_EN_NUMBER})\s*(?P<role>{_MY_ROLE})(?![\u1000-\u109f])",
    re.I,
)


def _english_number(value):
    value = value.lower()
    if value in _EN_NUMBERS:
        return _EN_NUMBERS[value]
    if re.fullmatch(r"[၀-၉0-9]{1,4}", value):
        return int(value.translate(DIGITS))
    return None


def _translate_count_phrases(text):
    """Make English count phrases available to the existing Burmese count parser."""
    needs_review = set()

    def replace(match, role, value):
        before = text[max(0, match.start() - 25):match.start()]
        after = text[match.end():match.end() + 20]
        # Approximate, disputed and negated counts need a person to confirm.
        if (re.search(r"\b(?:about|around|roughly|at least|more than|less than|"
                      r"up to|maybe|not|no)\s*$", before, re.I)
            or re.match(r"\s*(?:or so|approximately|လောက်|ခန့်|မရှိ|မပါ)", after, re.I)):
            needs_review.add("count_source")
            lower = re.search(r"\b(at least|more than)\s*$", before, re.I)
            if lower and value is not None:
                needs_review.add(("minimum", value + (lower.group(1).lower() == "more than")))
            return match.group()
        if value is None:
            needs_review.add("count_source")
            return match.group()
        return f"{_ROLE_CANONICAL[role]}{value}ယောက်"

    # Replace explicit totals first, protecting them from a generic people match.
    # Work on one original string and select non-overlapping matches.
    candidates = []
    for pattern, mode in ((_EN_TOTAL, "total"), (_EN_INJURED_COUNT, "injured"),
                          (_EN_COUNT_AFTER, "english"),
                          (_EN_COUNT_BEFORE, "english"), (_MY_COUNT_EN, "my"),
                          (_EN_COUNT_MY, "my")):
        for match in pattern.finditer(text):
            candidates.append((match.start(), match.end(), mode, match))
    candidates.sort(key=lambda item: (item[0], -(item[1] - item[0])))
    pieces, end = [], 0
    for start, stop, mode, match in candidates:
        if start < end:
            continue
        if mode == "injured":
            value = _english_number(match.group("number"))
            group = match.group("group").lower()
            role = ("children" if group in {"children", "child", "kid", "kids"}
                    else "adults" if group in {"adult", "adults"} else "injured")
        elif mode == "total":
            role = "total"
            value = _english_number(match.group("number") or match.group("after")
                                    or match.group("labelled"))
        elif mode == "english":
            role = next(name for name in _EN_ROLES if match.group(name) is not None)
            value = _english_number(match.group("number"))
        else:
            role = _ROLE[_normalize(match.group("role"))]
            value = _english_number(match.group("number"))
        replacement = replace(match, role, value)
        if mode == "injured" and role != "injured" and replacement != match.group():
            replacement += f" ဒဏ်ရာရသူ{value}ယောက်"
        pieces.extend((text[end:start], replacement))
        end = stop
    pieces.append(text[end:])
    return "".join(pieces), needs_review


def _standalone_trapped_count(text):
    """Read an unlabelled count near a trapping report, e.g. နှစ်ယောက်ထဲ.

    Return (reported count, needs review). This is a reported group size,
    not proof of the total number of people at the incident.
    """
    classifiers = _KB.get("person_count_classifiers", ["ယောက်", "ယောက", "ဦး", "ပါး"])
    markers = _KB.get("person_count_markers", ["ထဲပဲ", "တည်းပဲ", "ထဲ", "တည်း", "ပဲ", "သာ"])

    def alternatives(values):
        return "|".join(re.escape(_compact(v)) for v in sorted(values, key=len, reverse=True))

    candidates = set()
    if classifiers:
        marker_pattern = alternatives(markers) if markers else r"(?!)"
        pattern = re.compile(
            rf"(?<![0-9၀-၉])(?P<number>{NUMBER_PATTERN})"
            rf"(?:{alternatives(classifiers)})(?P<marker>{marker_pattern})?"
        )
        for clause in re.split(r"[။၊;.!?\n]+", text):
            compact = _compact(clause)
            if (not re.search(r"(?<!မ)ပိတ်မိ|ထွက်မရ|ထွက်လို့မရ", compact)
                or re.search(r"မဟုတ်|ဆိုရင်|ဖြစ်ရင်|လောက်|ခန့်|နီးပါး|လား$", compact)
                or "?" in clause):
                continue
            for match in pattern.finditer(compact):
                marker = match.group("marker") or ""
                after = compact[match.end():]
                # "နှစ်ယောက်ထဲက" means "from among two"; do not count
                # those two as the trapped group.
                if marker.startswith("ထဲ") and re.match(r"က|မှာ|တွင်|မှ|ကို", after):
                    continue
                direct = re.match(
                    r"(?:က|လည်း|လဲ)?(?:ပိတ်မိ|ထွက်မရ|ထွက်လို့မရ)"
                    r"|(?:အိမ်|အခန်း|တိုက်|အဆောက်အအုံ)(?:ထဲ|မှာ|မာ)(?:မှာ|မာ)?ပိတ်မိ",
                    after,
                )
                # An explicit "only/alone" can also follow the trapping phrase.
                before = compact[:match.start()]
                follows_trap = re.search(r"(?<!မ)ပိတ်မိ[^။၊]{0,16}$", before)
                if not direct and not (marker and follows_trap):
                    continue
                value = to_number(match.group("number"))
                if value is not None and value > 0:
                    candidates.add(value)

    # "Two of us are trapped" and "I'm alone and trapped" are explicit
    # reports. A bare "alone" does not establish who or how many.
    en_count = re.compile(
        rf"(?<![A-Za-z0-9၀-၉])(?P<number>{_EN_NUMBER})\s+"
        r"(?:of (?:us|them)\s+)?(?:(?:are|were|is|was)\s+)?(?:trapped|stuck)\b", re.I
    )
    for clause in re.split(r"[.!?;\n]+", text):
        if _en(r"if|maybe|perhaps|not|never|might|could be").search(clause):
            continue
        for match in en_count.finditer(clause):
            value = _english_number(match.group("number"))
            if value is not None and value > 0:
                candidates.add(value)
        if _en(r"(?:I am|I'm|I’m) (?:trapped alone|alone and trapped|alone and stuck)").search(clause):
            candidates.add(1)
    return (next(iter(candidates)), True) if len(candidates) == 1 else (None, bool(candidates))


def _person_counts(text):
    original_text = text
    text, english_review = _translate_count_phrases(text)
    english_minimums = [item[1] for item in english_review if isinstance(item, tuple)]
    english_review = {item for item in english_review if isinstance(item, str)}
    compact = _compact(text)
    found = {}
    injured_after_count = []
    age_hints = set()
    number_review = set()
    conflict = False
    uncertain = False
    last_age_group = None
    separate_age_groups = False
    for match in _ROLE_PATTERN.finditer(compact):
        role = _ROLE[match.group("role")]
        value = to_number(match.group("number"))
        suffix = compact[match.end():]
        if role == "grandparents" and suffix.startswith("စီ") and value is not None:
            value *= 2  # One count for each of the two named grandparents.
            suffix = suffix[1:]
        if re.match(r"ထဲ(?:က|မှာ|တွင်|မှ)", suffix):
            # A group mentioned after "among/from" may contain the trapped
            # people without being the number of trapped people.
            uncertain = True
            continue
        if re.match(r"(?:က|တို့|တွေ|တေ|လည်း|တော့|ပဲ|မှ)*(?:မရှိ|မပါ|မဟုတ်|မလာ|မရောက်)", suffix):
            uncertain = True
            continue
        if re.match(r"(?:လောက်|ခန့်|ကျော်|နီးပါး|ထက်မနည်း|ထက်ပို)", suffix):
            uncertain = True
            continue
        if value is None:
            uncertain = True
            continue
        age_kind = ("adult" if role == "adults" else "elderly" if role in {
            "elderly", "grandmother", "grandfather", "grandparents"
        } else None)
        if age_kind and last_age_group and age_kind != last_age_group[0]:
            between = compact[last_age_group[1]:match.start()]
            also_present = re.match(r"(?:က)?(?:လည်း|လညး|လဲ)ရှိ|(?:also(?:present|there))",
                                    suffix, re.I)
            inclusive = re.search(r"including|ofwhom|ထဲက|အနက်|အပါအဝင်", between, re.I)
            if also_present and not inclusive:
                separate_age_groups = True
        if age_kind:
            last_age_group = (age_kind, match.end())
        if match.group("number") in _NONSTANDARD_NUMBER_FORMS:
            feature = {
                "children": "children", "adults": "adults", "elderly": "elderly",
                "grandmother": "elderly", "grandfather": "elderly", "grandparents": "elderly",
                "pregnant": "pregnant_women", "disabled": "disabled_people",
                "injured": "injured_people", "people": "total_people", "total": "total_people",
            }.get(role, "adults")
            number_review.add(feature)
        if role in found:
            conflict = True  # Repeated descriptions may refer to the same people.
            found[role] = max(found[role], value)
        else:
            found[role] = value
        if match.group("role") in _AGE_HINTS:
            age_hints.add(role)
        if role in {"people", "total", "children", "adults", "elderly"}:
            injury_match = re.match(
                r"(?:က|မှာ|မာ|တို့|တွေ|တေ|လည်း)?(?:ဒဏ်ရာရ)(?:နေ|တယ်|ပြီး|ပါ|တာ)",
                suffix,
            )
            if injury_match and not re.match(
                r"(?:တာ|နေတယ်ဆိုတာ|တယ်ဆိုတာ)?မဟုတ်",
                suffix[injury_match.end():],
            ):
                injured_after_count.append(value)

    if injured_after_count:
        injury_values = set(injured_after_count)
        if "injured" in found:
            injury_values.add(found["injured"])
        if len(injury_values) == 1:
            found["injured"] = next(iter(injury_values))
        else:
            # Different groups may overlap. Ask for the injured count.
            found.pop("injured", None)
            uncertain = True

    def grouped(generic, specific):
        values = [found[r] for r in specific if r in found]
        candidates = ([found[generic]] if generic in found else []) + ([sum(values)] if values else [])
        return max(candidates) if candidates else None

    elderly = grouped("elderly", ("grandmother", "grandfather"))
    if "grandparents" in found:
        elderly = max(elderly or 0, found["grandparents"])
    parents = grouped("parent", ("mother", "father")) or 0
    spouses = grouped("spouse", ("husband", "wife")) or 0
    title_roles = ("uncle", "aunt", "brother", "sister")
    title_count = parents + spouses + sum(found.get(r, 0) for r in title_roles)
    has_titles = any(r in found for r in
                     ("parent", "mother", "father", "spouse", "husband", "wife") + title_roles)
    generic_adults = found.get("adults")
    children = found.get("children")
    adults = generic_adults if generic_adults is not None else (title_count if has_titles else None)
    if generic_adults is not None and title_count > generic_adults:
        conflict = True
        adults = None
    # A generic adult count may include elderly people. Do not invent a split.
    overlap = (generic_adults is not None and elderly is not None and elderly > 0
               and not separate_age_groups)
    if overlap:
        adults = None
        adult_elder_min = max(generic_adults, title_count + elderly)
    else:
        adult_elder_min = (adults or 0) + (elderly or 0)
    age_min = (children or 0) + adult_elder_min
    pregnant = found.get("pregnant")
    disabled = found.get("disabled")
    injured = found.get("injured")
    people = found.get("people")
    explicit = found.get("total")
    lone_group = False
    if not found:
        standalone, review = _standalone_trapped_count(original_text)
        if standalone is not None:
            people = standalone
            lone_group = True
        elif review:
            uncertain = True
    lower_bounds = [v for v in (age_min if any(
        x is not None for x in (children, adults, elderly, generic_adults)) else None,
        pregnant, disabled, injured, people, explicit) if v is not None]
    lower_bounds.extend(english_minimums)
    minimum = max(lower_bounds) if lower_bounds else None
    total = explicit
    if total is None and people is not None and not any(
        x is not None for x in (children, adults, elderly, generic_adults, pregnant, disabled, injured)
    ):
        total = people
    if total is not None and minimum is not None and minimum > total:
        conflict = True
    if conflict:
        total = None
    source = ("conflicting" if conflict else "explicit_total" if explicit is not None
              else "reported_group" if total is not None
              else "age_group_estimate" if age_min else
              "reported_group" if lower_bounds else "unknown")
    confirm = sorted(age_hints | number_review)
    if number_review:
        confirm.append("count_source")
    if has_titles:
        confirm.append("adults")
    if any(r in found for r in ("grandmother", "grandfather", "grandparents")):
        confirm.append("elderly")
    if overlap:
        confirm.extend(("adults", "elderly"))
    if separate_age_groups:
        # Separate mentions are still estimates until a reviewer confirms ages.
        confirm.extend(("adults", "elderly"))
    if lone_group:
        # A trapped group can be part of a larger incident.
        confirm.append("total_people")
    if conflict or uncertain or english_review:
        confirm.append("count_source")
    confirm.extend(sorted(english_review))
    return {
        "total_people": total, "minimum_people": minimum, "children": children,
        "adults": adults, "elderly": elderly, "pregnant_women": pregnant,
        "disabled_people": disabled, "injured_people": injured,
        "count_source": source, "confirm": confirm,
    }


_NEED_PATTERNS = {
    "boat": r"(?:စက်လှေ|လှေ)(?:နဲ့|ဖြင့်)?(?:လာကယ်|လိုအပ်|လို|ပို့ပေး|ပေး)",
    "medical_assistance": r"(?:ဆရာဝန်|ဆေးဝါး|ဆေးကုသမှု|လူနာတင်ကား)(?:လိုအပ်|လို|ပို့ပေး|ပေး)",
    "food": r"(?:အစားအစာ|ရိက္ခာ|ထမင်း)(?:လိုအပ်|လို|ပို့ပေး|ပေး)",
    "drinking_water": r"(?:သောက်ရေ|သောက်ဖို့ရေ)(?:လိုအပ်|လို|ပို့ပေး|ပေး)",
    "shelter": r"(?:ခိုလှုံရာ|ယာယီနေရာ|အမိုးအကာ)(?:လိုအပ်|လို|ပေး)",
    "evacuation": r"(?:ရွှေ့ပြောင်း|ရွှေ့ဖို့)(?:ဖို့|ရန်)?(?:လိုအပ်|လို|ကူညီပေး)",
    "rescue": r"(?:ကယ်ဆယ်ရေးအဖွဲ့(?:လိုအပ်|လို|ပို့ပေး)|လာကယ်ပေး|ကယ်ပေးပါ)",
}


def _detect_burmese_rescue_needs(text):
    compact = _compact(text)
    needs = []
    for need, pattern in _NEED_PATTERNS.items():
        for match in re.finditer(pattern, compact):
            if re.match(r"(?:တာ|တယ်ဆိုတာ)?(?:မဟုတ်|ဘူး|မလို)", compact[match.end():]):
                continue
            needs.append(need)
            break
    return needs


# English and code-switched messages use the same output fields. These rules
# recognize explicit phrases; unknown values remain unknown for human review.
def _merge_status(burmese, english):
    if burmese == "unknown":
        return english
    if english == "unknown" or english == burmese:
        return burmese
    return "unknown"


def _english_status(text, patterns):
    """Return one explicit status, or unknown for conflicting/uncertain reports."""
    found = set()
    for clause in re.findall(r"[^.!?;\n။]+[.!?;။]?", text):
        if clause.rstrip().endswith("?") or _en(
            r"if|maybe|perhaps|possibly|might|will be|could be"
        ).search(clause):
            continue
        remaining = clause
        for status, pattern in patterns:
            matches = list(_en(pattern).finditer(remaining))
            if matches:
                found.add(status)
                remaining = _en(pattern).sub(" ", remaining)
    return next(iter(found)) if len(found) == 1 else "unknown"


def detect_bleeding(text):
    english = _english_status(text, [
        ("no_bleeding_reported", r"not (?:(?:currently|actively) )?bleeding|no longer bleeding"
                                 r"|no (?:active |signs of )?bleeding"
                                 r"|(?:nobody|no one) (?:is |was )?bleeding|without bleeding"
                                 r"|no blood (?:is )?(?:coming|flowing|from)"
                                 r"|isn.t bleeding|aren.t bleeding"),
        ("unknown", r"bleeding (?:has )?stopped|was bleeding|previously bleeding"),
        ("bleeding_reported", r"bleeding|bleeds|blood (?:is )?(?:coming out|flowing|running)"
                              r"|blood from (?:the |his |her |my )?(?:hand|arm|leg|foot|head|nose)"),
    ])
    return _merge_status(_detect_burmese_bleeding(text), english)


def detect_injury(text):
    english = _english_status(text, [
        ("no_injury", r"not (?:currently )?(?:injured|hurt|wounded)|(?:nobody|no (?:one|people|person)) "
                      r"(?:(?:is|was|were) )?(?:injured|hurt|wounded)"
                      r"|no injuries|no injury|without injuries|isn.t (?:injured|hurt)"),
        ("injured", r"injured|wounded|hurt|has (?:an? )?(?:injury|wound)"
                    r"|suffered (?:an? )?(?:injury|wound)"),
    ])
    return _merge_status(_detect_burmese_injury(text), english)


def detect_breathing(text):
    english = _english_status(text, [
        ("unknown", r"no (?:difficulty|trouble) breathing|not (?:having |in )?"
                    r"(?:difficulty|trouble) breathing|breathing (?:is |has )?normal"),
        ("not_breathing_reported", r"not breathing|stopped breathing|isn.t breathing|no breathing"),
        ("difficulty_reported", r"can(?:not|'t|’t) breathe|not able to breathe|hard to breathe|struggling to breathe"
                                r"|difficulty breathing|trouble breathing|shortness of breath"
                                r"|breathing (?:difficulty|difficulties)"),
    ])
    return _merge_status(_detect_burmese_breathing(text), english)


def find_body_parts(text):
    english = {
        "hand_or_arm": r"hands?|arms?|wrists?|fingers?|elbows?",
        "foot_or_leg": r"feet|foot|legs?|ankles?|toes?",
        "head": r"head|scalp", "face": r"face|cheeks?|forehead",
        "neck": r"neck", "chest": r"chest", "abdomen": r"abdomen|stomach|belly",
        "back": r"back", "knee": r"knees|knee",
    }
    parts = _find_burmese_body_parts(text)
    for part, pattern in english.items():
        if _en(pattern).search(text) and part not in parts:
            parts.append(part)
    for part, aliases in _KB["body_part_aliases"].items():
        if part not in parts and any(any(_kb_matches(text, a)[1]) for a in aliases):
            parts.append(part)
    return parts


def _detect_situation_v2(text):
    if _en(r"not trapped|no longer trapped|not stranded|no evacuation needed|"
           r"(?:no one|nobody) (?:is |was )?trapped").search(text):
        return "unknown"
    burmese = _detect_burmese_situation(text)
    english = _english_status(text, [
        ("unknown", r"not trapped|no longer trapped|not stranded|no evacuation needed"),
        ("trapped_on_rooftop", r"trapped (?:on|at) (?:the |a )?(?:roof|rooftop)"
                               r"|stuck on (?:the |a )?(?:roof|rooftop)"),
        ("trapped", r"trapped|stuck inside|cannot get out|can't get out|can’t get out"),
        ("stranded", r"stranded"), ("access_blocked", r"road (?:is |was )?(?:blocked|closed)"),
        ("evacuation_needed", r"(?:need|needs|require|requires) (?:an? )?evacuation"
                              r"|evacuation (?:is )?needed|need to evacuate"),
    ])
    if english == "unknown":
        return burmese
    if burmese == "unknown" or burmese == english:
        return english
    if {burmese, english} == {"trapped", "trapped_on_rooftop"}:
        return "trapped_on_rooftop"
    return "unknown"


def extract_location(text):
    locations = re.findall(r"(?im)(?<![A-Za-z])(?:location|address)\s*[:=]\s*"
                           r"([^\n;။.!?]{2,60})", text)
    if locations:
        unique = list(dict.fromkeys(value.strip().rstrip(" ,.") for value in locations))
        return unique[0] if len(unique) == 1 else None
    return _extract_burmese_location(text)


def _legacy_rescue_needs(text):
    patterns = {
        "boat": r"(?:need|send|request) (?:a |an )?boat|boat (?:is )?needed",
        "medical_assistance": r"(?:need|send|request) (?:a |an )?(?:ambulance|doctor|medic)"
                              r"|medical (?:help|assistance) (?:is )?needed"
                              r"|(?:need|send|request) (?:a |an )?(?:rescue team|help)"
                              r" and (?:an? )?ambulance",
        "food": r"(?:need|send|request) (?:some )?food|food (?:is )?needed",
        "drinking_water": r"(?:need|send|request) (?:some )?drinking water|drinking water (?:is )?needed",
        "shelter": r"(?:need|send|request) (?:a |an )?shelter|shelter (?:is )?needed",
        "evacuation": r"(?:need|request) (?:an? )?evacuation|evacuate us",
        "rescue": r"need (?:rescue|help)|send (?:help|rescuers)|please rescue",
    }
    needs = _detect_burmese_rescue_needs(text)
    for need, pattern in patterns.items():
        for match in _en(pattern).finditer(text):
            if re.search(r"\b(?:no|don't|don’t|do not|does not|not)\s*$",
                         text[:match.start()], re.I):
                continue
            if need not in needs:
                needs.append(need)
            break
    for need, aliases in _KB["rescue_need_phrases"].items():
        if need in needs:
            continue
        for phrase in aliases:
            haystack, matches = _kb_matches(text, phrase)
            for match in matches:
                before, after = haystack[:match.start()], haystack[match.end():]
                if (re.search(r"\b(?:no|not|don't|don’t|do not|if|maybe)\s*$", before, re.I)
                    or re.match(r"(?:မဟုတ်|မလို|ဘူး)", after)
                    or before.endswith("မ")):
                    continue
                needs.append(need)
                break
            if need in needs:
                break
    return needs


_NEED_NOUNS = {
    "boat": (r"(?:rescue\s+)?boats?", r"စက်လှေ|လှေ"),
    "medical_assistance": (
        r"ambulances?|medics?|doctors?|medical (?:help|assistance|care)",
        r"လူနာတင်ကား|ဆရာဝန်|ဆေးဘက်ဆိုင်ရာအကူအညီ|ဆေးကုသမှု",
    ),
    "food": (r"food", r"အစားအစာ|ရိက္ခာ|ထမင်း"),
    "drinking_water": (r"drinking water", r"သောက်ရေ|သောက်ဖို့ရေ"),
    "shelter": (r"shelters?", r"ခိုလှုံရာ|အမိုးအကာ"),
    "evacuation": (r"evacuation|evacuating", r"ရွှေ့ပြောင်း|ရွှေ့ပေး"),
    "rescue": (r"rescue(?: team)?|rescuers?", r"ကယ်ဆယ်ရေး(?:အဖွဲ့)?|လာကယ်|ကယ်ဆယ်"),
}


def _detect_rescue_needs_v2(text):
    """Recognize explicit requests in either language, including code-switching."""
    if not isinstance(text, str):
        raise TypeError("text must be a string")
    found = set()
    for clause in _clauses(text):
        if _time_or_uncertain(clause) or re.search(
            r"မလို(?:ဘူး|အပ်)|မတောင်း|\b(?:no need|do not need|don't need|"
            r"does not need|not needed)\b", clause, re.I
        ):
            continue
        compact = _compact(clause)
        for label, (english, myanmar) in _NEED_NOUNS.items():
            for match in _en(english).finditer(clause):
                before, after = clause[:match.start()], clause[match.end():]
                if label == "rescue" and re.match(r"\s+boats?\b", after, re.I):
                    continue
                if re.search(r"\b(?:no|not|without|don't|do not|need no|need no more)\s*$",
                             before, re.I):
                    continue
                requested = re.search(
                    r"\b(?:need|needs|send|request|require|requires)\s+"
                    r"(?:(?:a|an|the|some)\s+)?$", before, re.I
                ) or re.search(
                    r"\b(?:need|needs|send|request|require|requires)\b"
                    r"[^.!?;]{1,60}\band\s+(?:(?:a|an|the|some)\s+)?$", before, re.I
                ) or re.match(
                    r"\s*(?:(?:is|are)\s+)?(?:needed|required)\b|"
                    r"\s*(?:လိုအပ်|လို)(?:တယ်|ပါတယ်|နေ|ပါ|$)", after, re.I
                )
                if requested:
                    found.add(label)
            for match in re.finditer(r"(?:" + myanmar + r")", compact):
                after = compact[match.end():]
                if re.match(r"(?:လိုအပ်|လို)(?:တယ်|ပါတယ်|နေ|ပါ|$)|ပို့ပေး|လာကယ်|ပေးပါ",
                            after):
                    found.add(label)
        # KB entries can also be complete request phrases, such as
        # လူနာတင်ယာဉ်လိုအပ်. Keep the request cue mandatory for bare aliases.
        for label, phrases in _KB["rescue_need_phrases"].items():
            for phrase in phrases:
                if re.search(r"[A-Za-z]", phrase):
                    continue  # English requests are handled by the patterns above.
                alias = _compact(phrase)
                noun = re.sub(r"(?:လိုအပ်|လို)$", "", alias)
                if not noun:
                    continue
                for match in re.finditer(re.escape(noun), compact):
                    before, after = compact[:match.start()], compact[match.end():]
                    if before.endswith("မ") or re.match(r"(?:လိုအပ်|လို)(?:တာမဟုတ်|မဟုတ်|ဘူးမဟုတ်)", after):
                        continue
                    if re.match(r"(?:လိုအပ်|လို)(?:တယ်|ပါတယ်|နေ|ပါ|$)", after):
                        found.add(label)
    return [label for label in _NEED_NOUNS if label in found]


def _validate_gps(value):
    if value is None:
        return None
    if not isinstance(value, dict) or set(value) != {"latitude", "longitude"}:
        raise ValueError("gps_coordinates must contain latitude and longitude.")
    lat, lon = value["latitude"], value["longitude"]
    if any(isinstance(n, bool) or not isinstance(n, (int, float)) for n in (lat, lon)):
        raise ValueError("GPS latitude and longitude must be numbers.")
    if not (-90 <= lat <= 90 and -180 <= lon <= 180):
        raise ValueError("GPS coordinates are out of range.")
    return {"latitude": lat, "longitude": lon}


def _extract_gps(text):
    # Only accept explicitly labelled coordinate pairs, in latitude/longitude order.
    text = _normalize(text).translate(DIGITS)
    match = re.search(
        r"(?i)\bGPS\s*[:=]\s*([-+]?\d{1,2}\.\d+)\s*,\s*([-+]?\d{1,3}\.\d+)(?![\d.])", text
    )
    if not match:
        return None
    try:
        return _validate_gps({"latitude": float(match.group(1)), "longitude": float(match.group(2))})
    except ValueError:
        return None


def _generic_trapped_report(text):
    """A count and a trapping statement alone do not identify a disaster."""
    classifiers = _KB.get("person_count_classifiers", ["ယောက်", "ယောက", "ဦး", "ပါး"])
    markers = _KB.get("person_count_markers", ["ထဲပဲ", "တည်းပဲ", "ထဲ", "တည်း", "ပဲ", "သာ"])
    classifier = "|".join(re.escape(_compact(v)) for v in sorted(classifiers, key=len, reverse=True))
    marker = "|".join(re.escape(_compact(v)) for v in sorted(markers, key=len, reverse=True))
    compact = _compact(text).strip("။၊,.!?;")
    if classifier:
        optional_marker = rf"(?:(?:{marker}))?" if marker else ""
        count = rf"(?:လူ)?{NUMBER_PATTERN}(?:{classifier}){optional_marker}"
        trapped = r"(?:ပိတ်မိ|ထွက်မရ|ထွက်လို့မရ)(?:နေတယ်|နေပါတယ်|နေတာ|တယ်|ပါတယ်|နေပါသည်|နေကြတယ်|ပါ)?"
        if re.fullmatch(rf"(?:{count}{trapped}|{trapped}{count})", compact):
            return True
    english = text.strip().strip(".!?;").strip()
    return bool(re.fullmatch(
        rf"{_EN_NUMBER}\s+(?:of (?:us|them)\s+)?"
        r"(?:(?:people|persons?|us)\s+)?(?:(?:are|were|is|was)\s+)?(?:trapped|stuck)"
        r"|(?:I am|I'm|I’m) (?:trapped alone|alone and trapped|alone and stuck)",
        english, re.I,
    ))




# Context handling and optional encoding support.
def normalize_encoding(text, encoding="auto"):
    """Return (text, needs_encoding_review). Optional dependencies enable conversion.

    'unicode' leaves text unchanged. 'zawgyi' explicitly converts it. 'auto'
    converts only a high-scoring input, and flags ambiguous/unavailable detection.
    """
    if encoding not in {"auto", "unicode", "zawgyi"}:
        raise ValueError("encoding must be auto, unicode or zawgyi")
    if encoding == "unicode" or not re.search(r"[\u1000-\u109f]", text):
        return text, False
    if encoding == "auto":
        try:
            from myanmartools import ZawgyiDetector
        except ImportError:
            return text, True
        score = ZawgyiDetector().get_zawgyi_probability(text)
        if score <= 0.05:
            return text, False
        if score < 0.95:
            return text, True
    try:
        from icu import Transliterator
        converted = Transliterator.createInstance("Zawgyi-my").transliterate(text)
    except (ImportError, AttributeError, RuntimeError) as exc:
        if encoding == "zawgyi":
            raise RuntimeError("Install requirements-zawgyi.txt to convert Zawgyi.") from exc
        return text, True
    return converted, False


_SPLIT = re.compile(r"[။၊!?;\n]+|,(?!\d)|(?<!\d)\.(?!\d)|\b(?:but|however|whereas)\b|"
                    r"ဒါပေမယ့်|ဒါပေမဲ့|ပေမယ့်|ပေမဲ့", re.I)
_UNCERTAIN = re.compile(
    r"\b(?:maybe|perhaps|possibly|probably|uncertain|unsure|not sure|I think|"
    r"might|could be|may (?:be|have|flood|start|happen))\b|"
    r"မသေချာ|ဖြစ်နိုင်|(?:ကြီး|တက်|ဝင်|လောင်|ပြို|လှုပ်|တိုက်|ထွက်|ရှူ)နိုင်|"
    r"ထင်ရ|ထင်တယ်|လား(?:$|မသေချာ)|လား.*(?:လား|မသိ|မသေချာ)|ဆိုရင်|ဖြစ်ရင်", re.I)
_PAST = re.compile(r"\b(?:yesterday|previously|formerly|last (?:night|week|month|year)|"
                   r"was|were|used to)\b|မနေ့က|ယခင်က|အရင်က|လွန်ခဲ့|ခဲ့(?:တယ်|ပါတယ်|သည်|ပြီး)", re.I)
_NOW = re.compile(r"\b(?:now|currently|today|still)\b|အခု|ယခု|လက်ရှိ|အခုထိ|ယခုထိ", re.I)
_FUTURE = re.compile(r"\b(?:tomorrow|forecast|warning|will|expected|if)\b|"
                     r"မနက်ဖြန်|သတိပေး|ဖြစ်မယ်|တိုက်မယ်|ဖြစ်ရင်|ဆိုရင်", re.I)
_ENDED = {
    "fire": re.compile(r"\b(?:extinguished|put out|fire (?:is |has been )?out)\b|"
                       r"မီးငြိမ်း|မီးသတ်ပြီး|fire\s*ငြိမ်း", re.I),
    "flood": re.compile(r"\b(?:flood (?:has )?(?:receded|ended)|water (?:has )?receded)\b|ရေပြန်ကျ|ရေကျသွား", re.I),
    "storm": re.compile(r"\b(?:storm (?:has )?(?:ended|passed))\b|မုန်တိုင်းပြီးသွား", re.I),
}
_HAZARD_MY = {
    "flood": r"ရေ(?:တွေ|တေ)?မ?(?:တက်|ဝင်|ကြီး|လွှမ်း)",
    "fire": r"မီးမ?လောင်",
    "earthquake": r"ငလျင်မ?(?:လှုပ်|ဖြစ်)",
    "landslide": r"မြေ(?:တွေ|တေ)?မ?ပြို",
    "storm": r"မုန်တိုင်းမ?(?:တိုက်|ဝင်|ဖြစ်)|လေပြင်းမ?တိုက်",
}
_NEG_BEFORE = re.compile(r"\b(?:no(?: sign of| active| current)?|not(?: a| an| any)?|without|never|neither|"
                         r"not reporting(?: a| an| any)?(?: active| current)?|"
                         r"(?:isn't|isn’t|wasn't|wasn’t)(?: a| an| any)?)\s*$|"
                         r"\b(?:no|neither|without|not)\s+[A-Za-z]+\s+(?:or|nor)\s*$", re.I)
_NEG_AFTER = re.compile(r"^\s*(?:is not|was not|isn't|isn’t|wasn't|wasn’t)\b|"
                        r"^(?:တာ|နေတယ်ဆိုတာ|တယ်ဆိုတာ)?မ(?:ဟုတ်|နေ|ဘူး|ပါ)", re.I)
_COORD_MED = re.compile(r"\b(?:no|without|neither|not)\s+(?:injur(?:y|ies|ed)|bleeding|wounds?)"
                        r"\s+(?:or|nor)\s+(?:injur(?:y|ies|ed)|bleeding|wounds?)\b", re.I)


def _merge_current_status(clauses, detector, mention):
    values, review = set(), False
    for clause in clauses:
        if not re.search(mention, _compact(clause), re.I):
            continue
        if _time_or_uncertain(clause):
            review = True
            continue
        coordinated = _COORD_MED.search(clause)
        if coordinated:
            phrase = coordinated.group()
            if detector is detect_injury and re.search(r"injur|wound", phrase, re.I):
                values.add("no_injury")
                continue
            if detector is detect_bleeding and re.search(r"bleeding", phrase, re.I):
                values.add("no_bleeding_reported")
                continue
        value = detector(clause)
        if value != "unknown":
            values.add(value)
        else:
            review = True
    if len(values) > 1:
        return "unknown", True
    return (next(iter(values)) if values else "unknown"), review


_EN_SCOPE = re.compile(rf"(?<![A-Za-z0-9၀-၉])(?P<part>{_EN_NUMBER})\s+"
                       rf"(?:out of|of|among)\s+(?P<group>{_EN_NUMBER})\s+"
                       r"(?:people|persons?)\b", re.I)
_MY_SCOPE = re.compile(rf"(?P<group>{NUMBER_PATTERN})(?:ယောက်|ဦး|ပါး)ထဲ(?:က|မှ|တွင်)"
                       rf"(?P<part>{NUMBER_PATTERN})(?:ယောက်|ဦး|ပါး)?")
_MIX_SCOPE = re.compile(rf"(?<![A-Za-z0-9၀-၉])(?P<group>{_EN_NUMBER})\s*"
                        rf"(?:people|persons?)\s*ထဲ(?:က|မှ)\s*(?P<part>{_EN_NUMBER})(?![A-Za-z0-9၀-၉])", re.I)
_GENERIC = re.compile(rf"(?P<number>{NUMBER_PATTERN})(?:ယောက်|ဦး|ပါး)")
_ADDITIONAL_BEFORE = re.compile(r"(?:နောက်ထပ်|နောက်|ထပ်ပြီး|ထပ်|another|additional|plus|onemore|twomore)$", re.I)
_ADDITIONAL_AFTER = re.compile(r"^(?:ထပ်|နောက်ထပ်)")
_COUNT_NEG = re.compile(r"(?:\b(?:no|not|about|around|roughly|maybe|at least|up to)\s*|"
                        r"မဟုတ်|လောက်|ခန့်)$", re.I)
_AGE_ROLES = {"children": "children", "adults": "adults", "elderly": "elderly",
              "grandmother": "elderly", "grandfather": "elderly", "grandparents": "elderly",
              "uncle": "adults", "aunt": "adults", "mother": "adults", "father": "adults",
              "parent": "adults", "husband": "adults", "wife": "adults", "spouse": "adults",
              "brother": "adults", "sister": "adults", "pregnant": "pregnant_women",
              "disabled": "disabled_people", "injured": "injured_people",
              "people": "people", "total": "total"}


_BARE_ROLE_COUNT = re.compile(
    r"(?P<role>" + "|".join(re.escape(a) for a in sorted(_ROLE, key=len, reverse=True))
    + r")\s+(?P<number>[၀-၉0-9]+)(?![၀-၉0-9])(?=\s|[၊။]|$)"
)


def _expand_listed_counts(text):
    """Supply omitted person classifiers in explicit, space-separated lists."""
    matches = list(_BARE_ROLE_COUNT.finditer(text))
    roles = {_ROLE[m.group("role")] for m in matches}
    if len(roles & {"children", "adults", "elderly", "grandmother",
                    "grandfather", "grandparents", "total"}) < 2:
        return text

    def add_classifier(match):
        after = text[match.end():].lstrip()
        if re.match(r"(?:ယောက်|ဦး|ပါး)", after):
            return match.group()
        if (not after or after[0] in "၊။" or _BARE_ROLE_COUNT.match(after)
                or re.match(r"(?:ရှိ|ပါ|ပိတ်မိ)", after)):
            return match.group() + "ယောက်"
        return match.group()

    return _BARE_ROLE_COUNT.sub(add_classifier, text)


def _counts_v2(clauses):
    """Extract reported lower bounds. Keep subset counts separate from group size."""
    values, scopes, review, additions = {}, [], False, []
    for clause in clauses:
        clause = _expand_listed_counts(clause)
        if _time_or_uncertain(clause):
            if re.search(r"ယောက်|\b(?:people|person|persons|children|adults)\b", clause, re.I):
                review = True
            continue
        if re.search(rf"\b(?:between\s+{_EN_NUMBER}\s+and|{_EN_NUMBER}\s+or)\s+{_EN_NUMBER}\b", clause, re.I):
            review = True
            continue
        # Match English/mixed phrases before removing whitespace. Myanmar
        # phrases can have arbitrary spaces between their syllables.
        for pattern, english in ((_EN_SCOPE, True), (_MIX_SCOPE, True), (_MY_SCOPE, False)):
            target = clause if english else _compact(clause)
            for match in pattern.finditer(target):
                convert = _english_number if english or pattern is _MIX_SCOPE else to_number
                group, part = convert(match.group("group")), convert(match.group("part"))
                if group is not None and part is not None and 0 <= part <= group:
                    scopes.append({"group": group, "subset": part})
                else:
                    review = True
                review = True
            if english:
                clause = pattern.sub(" ", clause)
            else:
                indices = [i for i, char in enumerate(clause) if not re.match(r"[\s\u200b\u200c\u200d\ufeff]", char)]
                for match in reversed(list(pattern.finditer(target))):
                    clause = clause[:indices[match.start()]] + " " + clause[indices[match.end() - 1] + 1:]
        # Translate counted English roles with the existing bilingual parser.
        expanded = re.sub(r"\banother\s+(person|child|adult|people|children|adults)\b", r"another 1 \1", clause, flags=re.I)
        expanded = re.sub(rf"\b({_EN_NUMBER})\s+more\s+(?=people|persons?|children|child|adults?)", r"additional \1 ", expanded, flags=re.I)
        expanded = re.sub(rf"\b({_EN_NUMBER})\s+(?=(?:(?:are|is)\s+)?(?:trapped|stuck)\b)", r"\1 people ", expanded, flags=re.I)
        translated, translation_review = _translate_count_phrases(expanded)
        if translation_review:
            review = True
        compact = _compact(translated)
        found = []
        for match in _ROLE_PATTERN.finditer(compact):
            raw_role = _ROLE[match.group("role")]
            if raw_role in {"grandmother", "grandfather", "grandparents", "uncle", "aunt", "brother", "sister"}:
                review = True  # Family titles are only age hints.
            found.append((match.start(), match.end(), _AGE_ROLES.get(raw_role, "people"),
                          to_number(match.group("number"))))
        for match in _GENERIC.finditer(compact):
            if not any(a <= match.start() < b for a, b, _, _ in found):
                found.append((match.start(), match.end(), "people", to_number(match.group("number"))))
        for start, end, role, number in sorted(found):
            if number is None:
                review = True
                continue
            before, after = compact[:start], compact[end:]
            if (_COUNT_NEG.search(before[-25:]) or re.match(r"(?:က|လည်း|တို့|တွေ)?(?:မရှိ|မပါ|မဟုတ်|လောက်|ခန့်)", after)
                    or re.match(r"ထဲ(?:က|မှာ|တွင်|မှ)", after)):
                review = True
                continue
            extra = bool(_ADDITIONAL_BEFORE.search(before) or _ADDITIONAL_AFTER.match(after))
            if extra:
                additions.append((role, number))
            else:
                if role in values and values[role] != number:
                    review = True
                values[role] = max(values.get(role, 0), number)
    # An explicitly additional group is counted once. An additional group
    # without a known preceding group is only a lower-bound observation.
    initial_age = values.get("children", 0) + max(values.get("adults", 0), values.get("elderly", 0))
    initial_min = max([initial_age] + [values.get(k, 0) for k in
                      ("people", "pregnant_women", "disabled_people", "injured_people", "total")])
    for role, number in additions:
        if role in values and role not in {"total", "injured_people", "disabled_people", "pregnant_women"}:
            values[role] += number
        else:
            values[role] = max(values.get(role, 0), number)
        review = True
    distinct_age_list = (
        all(k in values for k in ("children", "adults", "elderly", "total"))
        and values["children"] + values["adults"] + values["elderly"] == values["total"]
    )
    age_min = (values.get("children", 0) + values.get("adults", 0) + values.get("elderly", 0)
               if distinct_age_list else
               values.get("children", 0) + max(values.get("adults", 0), values.get("elderly", 0)))
    if values.get("adults") and values.get("elderly"):
        review = True  # The adult and elderly descriptions may overlap.
    candidates = [age_min] if any(k in values for k in ("children", "adults", "elderly")) else []
    candidates += [values[k] for k in ("people", "pregnant_women", "disabled_people", "injured_people", "total") if k in values]
    candidates += [scope["subset"] for scope in scopes]
    if initial_min and additions:
        candidates.append(initial_min + sum(number for _, number in additions))
    minimum = max(candidates) if candidates else None
    total = values.get("total")
    conflict = total is not None and minimum is not None and total < minimum
    if conflict:
        total, minimum, review = None, None, True
    source = ("conflicting" if conflict else "explicit_total" if total is not None
              else "age_group_estimate" if age_min else "reported_group" if minimum is not None else "unknown")
    result = {key: values.get(key) for key in ("children", "adults", "elderly", "pregnant_women", "disabled_people", "injured_people")}
    result.update(total_people=total, minimum_people=minimum, count_source=source)
    return result, review, scopes




# The public API below returns the same 20 fields used by the RescueLink app.
# Model scores are uncalibrated. These thresholds only gate fallback suggestions.
_FALLBACK_SCORE = 0.70
_FALLBACK_MARGIN = 0.25
_EXTRA_HAZARDS = {
    "flood": (r"(?:လမ်း|အိမ်|ရွာ|ရပ်ကွက်|ကျေးရွာ)"
              r"(?:တွေ|တေ)?(?:ထဲ|မှာ|မာ|က|ကို|အထိ)?"
              r"(?:ရေ(?:တွေ|တေ)?မ?(?:ပြည့်|ဖုံး|မြုပ်|လျှံ))"
              r"|ရေ(?:တွေ|တေ)?ပြန်(?:တက်|ဝင်)"
              r"|(?:မြစ်|ချောင်း)(?:ကလည်း|က|လည်း)?ရေ(?:တွေ|တေ)?လျှံ"
              r"|(?:အိမ်|အိမ|လမ်း|ရွာ)(?:ထဲ|မှာ|မာ)(?i:water|watr)(?:ဝင်|ဝင)"),
    "fire": (r"မီးမ?စွဲ|(?:အိမ်|ဆိုင်|ဂိုဒေါင်|အဆောက်အအုံ)(?:ထဲ|မှာ|မာ)?မီးတောက်"
             r"|မီးထဲ(?:မှာ|မာ)?ပိတ်မိ"),
    "earthquake": (r"မြေငလျင်မ?(?:လှုပ်|ဖြစ်)|ငလျင်(?:ကလည်း|လည်း)(?:လှုပ်|ဖြစ်)"
                   r"|(?:ငလျင်|ငလင်|ငလျဉ်|ငလငျ|ငလျင)(?:မ)?(?:လုက်|လှုက်|လှုပ်)"
                   r"|(?:ငလျင်|ငလင်)ကြောင(?:်)?"),
    "landslide": (r"(?:တောင်|တောင်စောင်း|တောင်ပေါ်)(?:က|မှာ)?မြေ(?:တွေ|တေ)?ပြို"
                  r"|မြေ(?:တွေ|တေ)?လည်းပြို"),
    "storm": r"(?:မုန်တိုင်း|ဆိုင်ကလုန်း)(?:လေ|ကလည်း|လည်း)?မ?(?:တိုက်|ဝင်)",
}

_CONTEXT_UNCERTAINTY = re.compile(
    r"မသိ|မသေချာ|ဟုတ်မဟုတ်|အတည်မပြု|မအတည်ပြု|"
    r"(?:လို့|ဆိုတာ)ကြား|ကြား(?:ရတယ်|ရပေမယ့်)|လို့ပြော|"
    r"\b(?:unconfirmed|reportedly|suspected|rumou?red|not confirmed|either)\b", re.I,
)


def _normalize_sos_spelling_v2(text, protected_terms=()):
    """Apply KB spelling rules and a few context-bound repairs."""
    text, changes = _normalize_sos_spelling_base(text, protected_terms)
    repairs = (
        (re.compile(r"မိးစွဲ"), lambda m: "မီးစွဲ"),
        (re.compile(r"(?:ယေ|ရေ)(?:ဝင|ဝင့်)(?=နေ|နတ|တယ်|တယ|လာ|ပိ|ပြီး|လို့|$)"),
         lambda m: "ရေဝင်"),
        (re.compile(r"((?:မြစ်|ချောင်း)(?:ကလည်း|က|လည်း)?ရေ)(?:လျှမ|လျမ)"
                    r"(?=နေ|ပိး|ပြီး|တယ်|တယ)"), lambda m: m.group(1) + "လျှံ"),
    )
    for pattern, replacement in repairs:
        spans = [m.span() for term in protected_terms if isinstance(term, str) and term
                 for m in re.finditer(re.escape(_normalize(term)), text, re.I)]

        def fix(match):
            if any(a < match.end() and match.start() < b for a, b in spans):
                return match.group()
            corrected = replacement(match)
            if corrected != match.group():
                changes.append({"from": match.group(), "to": corrected})
            return corrected

        text = pattern.sub(fix, text)
    return text, changes


def _time_or_uncertain(clause):
    return bool(clause.rstrip().endswith(("?", "？")) or _UNCERTAIN.search(clause)
                or _FUTURE.search(clause) or _CONTEXT_UNCERTAINTY.search(_compact(clause))
                or (_PAST.search(clause) and not _NOW.search(clause)))


def _clauses(text):
    """Keep question marks so questions cannot become confirmed reports."""
    parts = []
    for part in re.split(
        r"(?<=[?？])|[။၊!;\n]+|,(?!\d)|(?<!\d)\.(?!\d)|"
        r"\b(?:but|however|whereas)\b|ဒါပေမယ့်|ဒါပေမဲ့|ပေမယ့်|ပေမဲ့",
        text, flags=re.I,
    ):
        if _PAST.search(part) and _NOW.search(part):
            subparts = re.split(r"\b(?:and|then)\b|(?=\b(?:now|currently|today)\b)|(?=အခု|ယခု)",
                                part, flags=re.I)
        else:
            subparts = [part]
        parts.extend(p.strip() for p in subparts if p.strip())
    return list(dict.fromkeys(parts))


def _hazards(clauses):
    """Find current positive reports while tracking uncertain/non-current mentions."""
    active, review = set(), False
    for clause in clauses:
        compact = _compact(clause)
        if any(p.search(clause) or p.search(compact) for p in _ENDED.values()):
            review = True
        for label in ("flood", "fire", "earthquake", "landslide", "storm"):
            patterns = [
                (compact, _HAZARD_MY[label]),
                (compact, _HAZARDS[label]),
                (compact, _EXTRA_HAZARDS[label]),
                (clause, None),
            ]
            for value, pattern in patterns:
                matches = (_en(_EN_HAZARDS[label]).finditer(value) if pattern is None
                           else re.finditer(pattern, value))
                for match in matches:
                    before, after = value[:match.start()], value[match.end():]
                    phrase = match.group()
                    negated = (bool(_NEG_BEFORE.search(before)) or bool(_NEG_AFTER.search(after))
                               or bool(re.search(r"လို့မပြော|ဆိုတာမဟုတ်", compact))
                               or bool(re.search(r"မ(?:တက်|ဝင်|ကြီး|လောင်|လှုပ်|ဖြစ်|ပြို|တိုက်|လွှမ်း|ပြည့်|ဖုံး|မြုပ်|စွဲ|တောက်)", phrase)))
                    reference = bool(re.match(
                        r"\s+(?:station|department|engine|alarm|drill|warning|forecast|truck|fighter|"
                        r"may|might|could|will)\b", after, re.I))
                    ended = label in _ENDED and bool(
                        _ENDED[label].search(clause) or _ENDED[label].search(compact))
                    future_or_hearsay = bool(re.match(
                        r"(?:နေ)?(?:တော့)?(?:မယ်|မည်)|(?:တယ်|တာ)?လို့(?:သတင်း)?ကြား|"
                        r"(?:တယ်|တာ)?လို့မပြော", _compact(after)))
                    if (negated or reference or ended or future_or_hearsay or _time_or_uncertain(clause)
                            or clause.rstrip().endswith(("?", "？"))):
                        review = True
                    else:
                        active.add(label)
    return active, review


def _scope_details(clauses, counts, scopes):
    """Keep subset counts separate; promote a group only if explicitly total."""
    if not scopes:
        return False
    # A subset such as "2 of 5 people are trapped" establishes 2 affected
    # people. The larger group is retained in diagnostic notes.
    group_minimum = max(scope["group"] for scope in scopes)
    if counts["total_people"] is not None and counts["total_people"] < group_minimum:
        counts.update(total_people=None, minimum_people=None, count_source="conflicting")
        return True
    subset_minimum = max(scope["subset"] for scope in scopes)
    counts["minimum_people"] = max(counts["minimum_people"] or 0, subset_minimum)
    if counts["count_source"] == "unknown":
        counts["count_source"] = "reported_group"
    injured = set()
    for clause in clauses:
        if _time_or_uncertain(clause):
            continue
        for pattern, target in ((_MY_SCOPE, _compact(clause)), (_EN_SCOPE, clause), (_MIX_SCOPE, clause)):
            for match in pattern.finditer(target):
                after = target[match.end():]
                before = target[:match.start()]
                if re.search(r"(?:စုစုပေါင်း|in total|total of)\s*$", before, re.I):
                    convert = _english_number if pattern is not _MY_SCOPE else to_number
                    group = convert(match.group("group"))
                    if group is not None:
                        if counts["total_people"] not in (None, group):
                            return True
                        counts.update(total_people=group, minimum_people=group, count_source="explicit_total")
                positive = re.match(r"(?:က|တို့|လည်း|ကတော့)?(?:ဒဏ်ရာရ|ထိခိုက်ဒဏ်ရာရ)", after)
                positive = positive or re.match(
                    r"\s+(?:(?:are|is|were|was)\s+)?(?:injured|hurt|wounded)\b", after, re.I)
                if not positive or re.search(r"မဟုတ်|မရှိ|မရဘူး", after[:20]):
                    continue
                convert = _english_number if pattern is not _MY_SCOPE else to_number
                part = convert(match.group("part"))
                if part is not None:
                    injured.add(part)
    if len(injured) == 1:
        value = next(iter(injured))
        if counts["injured_people"] not in (None, value):
            return True
        counts["injured_people"] = value
    return len(injured) > 1


def _current_needs(clauses):
    needs = []
    for clause in clauses:
        if (_time_or_uncertain(clause) or re.search(
            r"မလို(?:ဘူး|အပ်)|မတောင်း|\b(?:no need|do not need|don't need|does not need|"
            r"doesn't need|not needed)\b", _compact(clause) if not re.search(r"[A-Za-z]", clause)
            else clause, re.I,
        )):
            continue
        for need in detect_rescue_needs(clause):
            if need not in needs:
                needs.append(need)
    return needs


def _model_candidate(original, normalized):
    if _MODEL is None:
        load_model()
    inputs = [normalized] if original == normalized else [original, normalized]
    probabilities = _MODEL.predict_proba(inputs)
    scores = probabilities[0] if len(inputs) == 1 else [0.4 * a + 0.6 * b for a, b in zip(probabilities[0], probabilities[1])]
    ranking = sorted(zip((str(c).lower() for c in _MODEL.classes_), scores),
                     key=lambda pair: float(pair[1]), reverse=True)
    label, score = ranking[0]
    margin = float(score - ranking[1][1])
    return label, float(score), margin



# V3 additions retain the same model, KB and twenty output fields.
# Repairs are literal, reviewed variants. No unrestricted fuzzy replacement.
_V3_SPELLINGS = {
    "မဟုတဘူ": "မဟုတ်ဘူး", "မဟုတ": "မဟုတ်", "မလောင": "မလောင်",
    "မနကဖန": "မနက်ဖြန်", "မုနတိုငး": "မုန်တိုင်း",
    "မသေချာဘူ": "မသေချာဘူး", "တိုကမယ": "တိုက်မယ်",
    "တိုကနိင်": "တိုက်နိုင်", "မတိုကသေးဘူ": "မတိုက်သေးဘူး",
    "သတငးကြား": "သတင်းကြား", "ကယဆယရေး": "ကယ်ဆယ်ရေး",
    "လိုနတယ": "လိုနေတယ်", "လိုတယ": "လိုတယ်",
    "မိးတောက": "မီးတောက်", "မိးစွေ": "မီးစွဲ",
    "မုန်တိုင်းတိုက": "မုန်တိုင်းတိုက်", "မြေတေထပပြိ": "မြေတွေထပ်ပြို",
    "မြေတေပြိ": "မြေတွေပြို", "ဒနရာ": "ဒဏ်ရာ",
    "သွေတေထွက": "သွေးတွေထွက်", "အသကရှု": "အသက်ရှူ",
    "လကမာ": "လက်မှာ", "လမး": "လမ်း", "ခကနတယ": "ခက်နေတယ်",
    "ခကနတယ်": "ခက်နေတယ်", "မလှုပရှား": "မလှုပ်ရှား",
}
_V3_LITERAL = re.compile('|'.join(re.escape(k) + r'(?![\u102b-\u103e])' for k in sorted(_V3_SPELLINGS, key=len, reverse=True)))

def normalize_sos_spelling(text, protected_terms=()):
    protected_terms = tuple(protected_terms)
    changes = []
    def repair(value):
        spans = [m.span() for term in protected_terms if term
                 for m in re.finditer(re.escape(_normalize(term)), value, re.I)]
        def replace(match):
            if any(a < match.end() and match.start() < b for a, b in spans):
                return match.group()
            new = _V3_SPELLINGS[match.group()]
            changes.append({'from': match.group(), 'to': new})
            return new
        return _V3_LITERAL.sub(replace, value)
    text = repair(text)
    text, existing = _normalize_sos_spelling_v2(text, protected_terms)
    changes.extend(existing)
    text = repair(text)
    for pattern, replacement in ((r'\bpersn\b', 'person'), (r'\bchildrn\b', 'children'),
                                 (r'\bbreathng\b', 'breathing'), (r'\bbleedng\b', 'bleeding')):
        spans = [m.span() for term in protected_terms if term
                 for m in re.finditer(re.escape(_normalize(term)), text, re.I)]
        def fix(match):
            if any(a < match.end() and match.start() < b for a, b in spans):
                return match.group()
            changes.append({'from': match.group(), 'to': replacement})
            return replacement
        text = re.sub(pattern, fix, text, flags=re.I)
    return text, changes

_V3_HAZARDS = {
    'flood': r'ရေ(?:တွေ|တေ)?(?:က|လည်း)?(?:(?:အိမ်|အမိ|လမ်း|ရွာ)(?:ထဲ|မှာ|မာ|ကို|ထိ))?မ?(?:တက်|ဝင်|ကြီး|ပြည့်|လွှမ်း)',
    'fire': r'မီး(?:တွေ|တေ)?(?:က)?(?:(?:အိမ်|ဆိုင်|ဂိုဒေါင်)(?:မှာ|မာ|ကို))?မ?လောင်',
    'landslide': r'မြေ(?:တွေ|တေ)?(?:ထပ်|လည်း|က)?မ?ပြို',
    'storm': r'မုန်တိုင်း(?:လေ)?(?:က)?(?:အရမ်း)?မ?(?:တိုက်|ဝင်)',
}
for _label, _pattern in _V3_HAZARDS.items():
    _EXTRA_HAZARDS[_label] = '(?:' + _EXTRA_HAZARDS[_label] + '|' + _pattern + ')'

def detect_situation(text):
    result = _detect_situation_v2(text)
    if result != 'unknown':
        return result
    compact = _compact(text)
    if _time_or_uncertain(text):
        return 'unknown'
    if re.search(r'မထွက်နိုင်|ဆင်းလို့မရ|အပြင်ထွက်မရ', compact):
        return 'trapped'
    if re.search(r'ဖြတ်လို့မရ|မဖြတ်နိုင်|ဖြတ်မရ', compact):
        return 'access_blocked'
    return 'unknown'

def detect_rescue_needs(text):
    found = set(_detect_rescue_needs_v2(text))
    for clause in _clauses(text):
        if _time_or_uncertain(clause):
            continue
        compact = _compact(clause)
        if re.search(r'မလို|မတောင်း|မဟုတ်|\b(?:no need|not needed|do not need|don.t need)\b', clause, re.I):
            continue
        for label, (english, myanmar) in _NEED_NOUNS.items():
            noun = '(?:' + myanmar + '|' + english.replace(' ', r'\s*') + ')'
            if re.search(noun + r'(?:အကူအညီ|လုပ်|လုပ်ပေး|ပေး|ပေးဖို့|ဖို့|လုပ်ဖို့|လုပ်ပေးဖို့)?'
                         r'(?:လိုအပ်|လို)(?:နေ|တယ်|ပါတယ်|ပါ|$)', compact, re.I):
                found.add(label)
        if re.search(r'ကယ်(?:ဆယ်)?(?:ပေး|ဖို့|ပေးဖို့)(?:ပါ|လို)', compact):
            found.add('rescue')
        if re.search(r'ရွှေ့(?:ပြောင်း)?(?:ပေး)?(?:ဖို့)?(?:လို|ပေးပါ)', compact):
            found.add('evacuation')
    return [label for label in _NEED_NOUNS if label in found]

def _counts(clauses):
    counts, review, scopes = _counts_v2(clauses)
    injured = set()
    for clause in clauses:
        if _time_or_uncertain(clause) or detect_injury(clause) != 'injured':
            continue
        translated, _ = _translate_count_phrases(clause)
        compact = _compact(translated)
        # Associate a counted person/group directly with an injury predicate.
        # Health subgroups do not add extra people to the total.
        for match in _GENERIC.finditer(compact):
            after = compact[match.end():]
            if re.match(r'(?:က|လည်း|တို့|မှာ|ကတော့)?(?:ဒဏ်ရာရ|ထိခိုက်ဒဏ်ရာရ|injured|(?:is|are)injured)', after, re.I):
                if not re.match(r'(?:က|လည်း|တို့|မှာ|ကတော့)?ဒဏ်ရာရ(?:တာ)?မဟုတ်', after):
                    value = to_number(match.group('number'))
                    if value is not None:
                        injured.add(value)
    if injured:
        candidate = max(injured)
        if len(injured) > 1:
            review = True
        if counts['injured_people'] not in (None, candidate):
            review = True
        else:
            counts['injured_people'] = candidate
        if counts['total_people'] is not None and candidate > counts['total_people']:
            counts['injured_people'] = None
            review = True
    return counts, review, scopes


# V4 disaster decisions. These rules supplement the existing, read-only KB.
# Match phrases in their own clause and keep non-current evidence for review.
_V4_MY = {
    "flood": (
        r"(?:လမ်း|လမ်းကြား|လမ်းမ|အိမ်|အဆောင်|ကျောင်း|ဈေး|စျေး|ရွာ|ရပ်ကွက်|"
        r"ဘူတာရုံ|ကားဂိတ်|ဆိပ်ကမ်း|လယ်ကွင်း|မြေအောက်ခန်း)"
        r"(?:တွေ|တေ)?(?:ထဲမှာ|ထဲမာ|ထဲ|မှာ|မာ|ကို|အထိ|က)?"
        r"ရေ(?:တွေ|တေ|က)?မ?(?:ပြည့်|ဖုံး|မြုပ်|လျှံ|ကျော်|စီးဝင်|ဝင်|တက်)"
        r"|(?:မြစ်|ချောင်း|ရေကန်)(?:က|မှာ|ရေ)?ရေ(?:တွေ|တေ)?မ?(?:လျှံ|ကျော်)"
        r"|(?:ရေ|ယေ)(?:တွေ|တေ)?မ?(?:မြုပ်|မွပ်|လွှမ်း|လျှံ|လျမ)(?:နေ|လာ|ကုန်|တယ်|တယ|ပိ|ပြီး|လို့)"
        r"|ရေ(?:တွေ|တေ)?မ(?:တက်|ဝင်|ကြီး)"
    ),
    "fire": (
        r"မီး(?:တွေ|တေ|က)?မ?(?:လောင်|စွဲ|တောက်|ကူး)"
        r"|မီးက(?:အိမ်|ဆိုင်|တဲ|အမိုး|အိမ်နီးချင်း|ဘက်|နား|ကို|သို့|"
        r"တစ်ဖက်|ကနေ|ဆီ|[\u1000-\u109f]){1,20}?ကူး"
    ),
    "earthquake": (
        r"(?:မြေ)?(?:ငလျင်|ငလင်|ငလျဉ်|ငလျဥ်|ငလငျ|ငလျင|ငလင)"
        r"(?:က|လည်း|ထပ်|ပြင်းပြင်း|အကြီးအကျယ်|စ)?မ?"
        r"(?:လှုပ်ခတ်|လှုပ်|လှုက်|လုက်|လုက|လှုပ|ဖြစ်|ကြောင့်|ကြောင)"
    ),
    "landslide": (
        r"မြေ(?:သား|ကြီး|တောင်|တေ|တွေ)?(?:တွေလည်း|တွေလဲ|တွေ|တေ|က|လည်း|ထပ်)?"
        r"မ?(?:ပြိုဆင်း|ပြိုဆင်|ပြိုကျ|ပြို|လျှောကျ|လျှော)"
        r"|(?:တောင်စောင်း|တောင်ကမ်းပါး|တောင်ပေါ်)(?:က|မှာ|ဘေး)?"
        r"(?:မြေသား|မြေ|ကျောက်တုံး)(?:တွေ|တေ)?(?:ပြိုကျ|ပြိုဆင်း|လျှောကျ|ပြို)"
    ),
    "storm": (
        r"(?:မုန်တိုင်း|မုနတိုငး|ဆိုင်ကလုန်း|ဆိုင်ကလုန်)"
        r"(?:က|လည်း|ထပ်|လေ|ပြင်းပြင်း)?မ?(?:တိုက်ခတ်|တိုက်|ဝင်|ဖြစ်)"
        r"|လေ(?:ပြင်း|ပြငး|ပင်း|ပြင််း)မ?(?:တိုက်ခတ်|တိုက်)"
        r"|လေ(?:ပြင်း|ပြငး|ပင်း)(?:နဲ့|ကြောင့်)[\u1000-\u109f]{0,24}?"
        r"(?:ပျက်|လဲကျ|လန်|ပြို)"
    ),
}
_V4_EN = {
    "flood": (r"flood(?:s|ed|ing|waters?| water)?|water (?:is )?flooding "
              r"(?:the )?(?:road|house|street)|water (?:is )?rising "
              r"(?:in|on|around) (?:the )?(?:road|house|street|village)"),
    "fire": r"wildfires?|fire(?:s)?|on fire|(?:house|building|warehouse) (?:is )?burning",
    "earthquake": r"earthquakes?|quakes?|tremors?",
    "landslide": r"land\s?slides?|landslips?|mud\s?slides?|mudflows?",
    "storm": r"storms?|cyclones?|typhoons?|hurricanes?",
}
_V4_MY_PATTERNS = {
    label: re.compile("(?:" + _V4_MY[label] + "|" + _HAZARD_MY[label]
                      + "|" + _HAZARDS[label] + "|" + _EXTRA_HAZARDS[label] + ")")
    for label in LABELS - {"other"}
}
_V4_EN_PATTERNS = {
    label: _en("(?:" + _V4_EN[label] + "".join(
        "|" + re.escape(p) for p in _KB["english_hazard_phrases"].get(label, ())
    ) + ")")
    for label in LABELS - {"other"}
}
_V4_MY_NEG = re.compile(
    r"^(?:နေတယ်ဆိုတာ|နေတာ|နေတယ်|တယ်ဆိုတာ|တယဆိုတာ|ဆိုတာ|ဖြစ်တာ|"
    r"တာ|တယ်|တယ|လာတာ|လာ|က|ပါ|ဖြစ်)?(?:မဟုတ်|မဖြစ်|မရှိ|မတွေ့|မလာ)"
    r"|^(?:တယ်|တယ|တာ)?လို့မပြော"
    r"|^(?:လို့|ကြောင့်)[\u1000-\u109f]{0,20}?(?:တာ|ဆိုတာ)မဟုတ်"
)
_V4_INTERNAL_NEG = re.compile(
    r"မ(?:တက်|ဝင်|ကြီး|လောင်|လှုပ်|လုက်|လုက|ဖြစ်|ပြို|လျှော|တိုက်|"
    r"လွှမ်း|ပြည့်|ဖုံး|မြုပ်|စွဲ|တောက်|ကူး)"
)
_V4_MY_UNCERTAIN = re.compile(
    r"^(?:နေ|နေတာ|နေတယ်|တာ|တယ်|တယ|လာ|လာတာ|ခဲ့|ဆိုတာ)?"
    r"(?:လား|မသိ|မသေချာ|ဖြစ်နိုင်|နိုင်|မယ်|မည်|မလား)"
)
_V4_EN_UNCERTAIN_BEFORE = re.compile(
    r"\b(?:maybe|perhaps|possibly|possible|suspected|might be|could be|"
    r"may be|risk of|warning of|forecast of|if)\s+(?:an?\s+)?$", re.I
)
_V4_EN_UNCERTAIN_AFTER = re.compile(
    r"^\s+(?:may|might|could|will|forecast|warning|watch|drill|simulation|"
    r"risk|station|department|service|engine|fighter|truck|alarm|extinguisher|"
    r"training|safety)\b", re.I
)
_V4_MY_REFERENCE = re.compile(r"^(?:သတင်း|လေ့ကျင့်ခန်း|သတိပေးချက်|သတိပေးမှု|ဖြစ်နိုင်ခြေ)")
_V4_PAST_LINK = re.compile(r"ကြောင့်|လို့|အတွက်|\b(?:due to|because of|after|from)\b", re.I)
_V4_DISTRESS = re.compile(
    r"ပိတ်မိ(?:နေ|တယ်|တယ|ထား)|ထွက်(?:လို့)?မရ|ကယ်ဆယ်(?:ပေး|ပါ)|"
    r"\b(?:trapped|stuck|need rescue|rescue us)\b", re.I
)
_V4_DISTRESS_NEG = re.compile(
    r"မပိတ်မိ|ပိတ်မိ(?:တာ|နေတယ်ဆိုတာ)မဟုတ်|"
    r"\b(?:not (?:trapped|stuck)|no one (?:is |are )?trapped|no rescue needed)\b", re.I
)


def _v4_current_distress(clauses):
    return any((_V4_DISTRESS.search(c) or _V4_DISTRESS.search(_compact(c)))
               and not _V4_DISTRESS_NEG.search(_compact(c))
               and not _V4_DISTRESS_NEG.search(c) and not _time_or_uncertain(c)
               for c in clauses)


def _v4_mention_state(clause, value, match, label, linked_distress):
    """Return active, linked_past, negative, uncertain, resolved or reference."""
    before, after = value[:match.start()], value[match.end():]
    phrase = match.group()
    tail = _compact(after)
    if (_V4_INTERNAL_NEG.search(phrase) or _NEG_BEFORE.search(before)
            or _NEG_AFTER.search(after) or _V4_MY_NEG.search(tail)
            or re.search(r"^(?:isn['’]t|wasn['’]t|is not|was not)\b", after.strip(), re.I)):
        return "negative"
    if (_V4_EN_UNCERTAIN_AFTER.search(after) or _V4_MY_REFERENCE.search(tail)):
        return "reference"
    if (_V4_EN_UNCERTAIN_BEFORE.search(before) or _V4_MY_UNCERTAIN.search(tail)
            or re.match(r"^(?:လို့|ဆိုတာ)(?:သတင်း)?ကြား", tail)
            or clause.rstrip().endswith(("?", "？"))):
        return "uncertain"
    if label in _ENDED and (_ENDED[label].search(clause) or _ENDED[label].search(_compact(clause))):
        return "resolved"
    if _time_or_uncertain(clause):
        if (linked_distress and _PAST.search(clause) and _V4_PAST_LINK.search(clause)
                and not _FUTURE.search(clause) and not _UNCERTAIN.search(clause)
                and not _CONTEXT_UNCERTAINTY.search(_compact(clause))):
            return "linked_past"
        return "uncertain"
    return "active"


def _hazards_v4(clauses):
    active, negative, uncertain = set(), set(), set()
    review = False
    linked_distress = _v4_current_distress(clauses)
    for clause in clauses:
        compact = _compact(clause)
        for label in ("flood", "fire", "earthquake", "landslide", "storm"):
            for value, pattern in ((compact, _V4_MY_PATTERNS[label]),
                                   (clause, _V4_EN_PATTERNS[label])):
                for match in pattern.finditer(value):
                    state = _v4_mention_state(clause, value, match, label, linked_distress)
                    if state in {"active", "linked_past"}:
                        active.add(label)
                        review = review or state == "linked_past"
                    else:
                        review = True
                        if state == "negative":
                            negative.add(label)
                        elif state == "uncertain":
                            uncertain.add(label)
    # Contradictory or uncertain mentions of the same hazard need review.
    return active, review, bool(active & (negative | uncertain))


_V4_SUPPORT = {
    "flood": re.compile(r"(?:အိမ်|လမ်း|ရွာ|ရပ်ကွက်|အဆောင်|ကျောင်း)[\u1000-\u109f]{0,12}?"
                        r"ရေ(?:တွေ|တေ)?(?:မြုပ်|ပြည့်|ဖုံး|လျှံ|ကျော်)"),
    "fire": re.compile(r"မီး(?:က|တွေ|တေ)?[\u1000-\u109f]{0,12}?(?:ကူး|တောက်|စွဲ|လောင်)"),
    "earthquake": re.compile(r"(?:ငလျင်|ငလင်|ငလင)(?:ဒဏ်|ကြောင့်|ကြောင)"),
    "landslide": re.compile(r"မြေသား(?:တွေ|တေ)?(?:ပြို|လျှော)"),
    "storm": re.compile(r"လေ(?:ပြင်း|ပြငး)(?:တိုက်|ခတ်|ကြောင့်|နဲ့)"),
}


def _v4_has_support(text, candidate):
    pattern = _V4_SUPPORT.get(candidate)
    return bool(pattern and pattern.search(_compact(text)))



# V5 keeps the existing model, KB and output fields. These local rules cover
# additional explicit phrases; ambiguous or conflicting reports need review.
_V5_REPAIRS = {
    'အသကမရှုဘူ': 'အသက်မရှူဘူး', 'အသကမရှုဘူး': 'အသက်မရှူဘူး',
    'အသက်မရှုဘူ': 'အသက်မရှူဘူး', 'အသက်မရှူဘူ': 'အသက်မရှူဘူး',
    'အသကရှုရခက': 'အသက်ရှူရခက်', 'အသက်ရှုရခက': 'အသက်ရှူရခက်',
    'သွေတေထွက': 'သွေးတွေထွက်', 'သွေထွက': 'သွေးထွက်',
    'ကယဆယရေး': 'ကယ်ဆယ်ရေး', 'ကယဆယ်ရေး': 'ကယ်ဆယ်ရေး',
    'လူကြိးနှယောက': 'လူကြီးနှစ်ယောက်', 'နှယောက': 'နှစ်ယောက်',
    'တယောက်ထဲ': 'တစ်ယောက်ထဲ', 'တယောကထဲ': 'တစ်ယောက်ထဲ',
    'မြေမပြိ': 'မြေမပြို', 'မြေမပြိဘူ': 'မြေမပြိုဘူး',
    'မုန်တိုငး': 'မုန်တိုင်း', 'မုန်တိုင်': 'မုန်တိုင်း',
}


def _v5_normalize(text, protected_terms):
    text, changes = normalize_sos_spelling(text, protected_terms)
    pattern = re.compile(
        r"(?:"
        + "|".join(
            re.escape(k)
            for k in sorted(_V5_REPAIRS, key=len, reverse=True)
        )
        + r")(?![\u102B-\u103E])"
    )
    spans = [m.span() for term in protected_terms if isinstance(term, str) and term
             for m in re.finditer(re.escape(_normalize(term)), text, re.I)]

    def replace(match):
        if any(a < match.end() and match.start() < b for a, b in spans):
            return match.group()
        replacement = _V5_REPAIRS[match.group()]
        changes.append({'from': match.group(), 'to': replacement})
        return replacement

    return pattern.sub(replace, text), changes


_V5_NEGATIVE = {
    'situation': re.compile(
        r'မပိတ်မိ(?:ဘူး|ပါ)?|ပိတ်မိမနေ(?:ဘူး|ပါ)?|ပိတ်မိ(?:တာ|နေတယ်ဆိုတာ)မဟုတ်(?:ဘူး|ပါ)?|'
        r'\b(?:not|no longer) (?:trapped|stuck)|\b(?:no one|nobody) (?:is |was )?(?:trapped|stuck)', re.I),
    'injury_status': re.compile(
        r'ဒဏ်ရာ(?:မရ|မရှိ)(?:ဘူး|ပါ)?|ဒဏ်ရာရ(?:တာ|နေတယ်ဆိုတာ)မဟုတ်(?:ဘူး|ပါ)?|'
        r'\b(?:not (?:injured|hurt|wounded)|no injuries|no injury|without injuries)\b|'
        r'\b(?:nobody|no one) (?:is |was )?(?:injured|hurt|wounded)\b', re.I),
    'bleeding_status': re.compile(
        r'သွေး(?:တွေ|တေ)?(?:မထွက်|ထွက်မနေ)(?:ဘူး|ပါ)?|'
        r'\b(?:not (?:currently |actively )?bleeding|no longer bleeding|no (?:active |signs of )?bleeding|'
        r'no blood (?:is )?(?:coming|flowing)|(?:nobody|no one) (?:is )?bleeding)\b', re.I),
}
_V5_STATUS_RULES = (
    ('injury_status', detect_injury, r'ဒဏ်ရာ|ထိခိုက်|injur|hurt|wound', 'no_injury'),
    ('bleeding_status', detect_bleeding, r'သွေး|bleed|blood', 'no_bleeding_reported'),
    ('breathing_status', detect_breathing, r'အသက်ရှူ|အသက်မရှူ|breath|breathe', None),
    ('situation', detect_situation, r'ပိတ်မိ|ထွက်မရ|ပြန်လာလို့မရ|လမ်း|ရွှေ့|trapped|stuck|stranded|evacuat|blocked', 'unknown'),
)


def _v5_statuses(clauses):
    statuses, review = {}, []
    for field, detector, mention, negative_value in _V5_STATUS_RULES:
        values = set()
        for clause in clauses:
            if not re.search(mention, clause, re.I) and not re.search(mention, _compact(clause), re.I):
                continue
            if _time_or_uncertain(clause):
                review.append(field)
                continue
            remaining = clause
            # A shared negative applies to both items in "no injuries or bleeding".
            if field in {'injury_status', 'bleeding_status'}:
                coordinated = list(_COORD_MED.finditer(remaining))
                for match in reversed(coordinated):
                    phrase = match.group()
                    relevant = (re.search(r'injur|wound', phrase, re.I) if field == 'injury_status'
                                else re.search(r'bleeding', phrase, re.I))
                    if relevant:
                        values.add(negative_value)
                    remaining = remaining[:match.start()] + ' ' + remaining[match.end():]
                if not re.search(mention, remaining, re.I) and coordinated:
                    continue
            if field in _V5_NEGATIVE:
                pattern = _V5_NEGATIVE[field]
                # Match spaced English and compact Burmese independently.
                if pattern.search(remaining) or pattern.search(_compact(remaining)):
                    values.add(negative_value)
                    if field == 'situation':
                        review.append(field)  # The existing schema has no explicit not-trapped value.
                    remaining = pattern.sub(' ', remaining)
                    if pattern.search(_compact(remaining)):
                        remaining = pattern.sub(' ', _compact(remaining))
                    if not re.search(mention, remaining, re.I):
                        continue
            # Negative breathing is itself an urgent reported status.
            value = detector(remaining)
            if value != 'unknown':
                if field == 'situation' and value == 'trapped' and re.search(
                    r'အိမ်ခေါင်မိုးပေါ်|အမိုးပေါ်|\b(?:roof|rooftop)\b', remaining, re.I
                ):
                    value = 'trapped_on_rooftop'
                values.add(value)
            else:
                review.append(field)
        if len(values) > 1:
            # A rooftop report also satisfies the general trapped status.
            if values == {'trapped', 'trapped_on_rooftop'}:
                values = {'trapped_on_rooftop'}
            else:
                review.append(field)
                values.clear()
        statuses[field] = next(iter(values), 'unknown')
    return statuses, list(dict.fromkeys(review))


def _v5_needs(clauses):
    """Recognize coordinated requests while keeping negated clauses out."""
    found = set(_current_needs(clauses))
    for clause in clauses:
        if _time_or_uncertain(clause) or re.search(
            r'မလို|မတောင်း|မဟုတ်|\b(?:no need|not needed|do not need|don.t need|does not need)\b', clause, re.I
        ):
            continue
        compact = _compact(clause)
        for label, (english, myanmar) in _NEED_NOUNS.items():
            noun = '(?:' + myanmar + ')'
            if re.search(noun + r'(?:နဲ့|နှင့်|ရယ်|ရော|လည်း|ကော|ပါ|အကူအညီ|ဖို့|ပေးဖို့)'
                         r'[^။၊]{0,35}?(?:လိုအပ်|လို)(?:နေ|တယ်|တယ|ပါတယ်|ပါ|$)', compact):
                found.add(label)
            en_noun = r'\b(?:' + english + r')\b'
            if re.search(r'\b(?:need|send|request|require)\b[^.!?;]{0,55}\b(?:and|or)\s+(?:an?\s+)?'
                         + en_noun, clause, re.I):
                found.add(label)
    return [label for label in _NEED_NOUNS if label in found]


def _v5_body_parts(text):
    # Avoid matching anatomical substrings in common unrelated words.
    cleaned = re.sub(r'လက်ရှိ|လက်နက်|လက်မှတ်|ခြေရာ|ခြေကျင်|ခေါင်းစဉ်', ' ', text)
    cleaned = re.sub(r'\b(?:back(?:ground|up)|head(?:line|quarters)|hand(?:ful|fuls))\b', ' ', cleaned, flags=re.I)
    return find_body_parts(cleaned)


def _v5_location(text):
    # A labelled address can contain spaces. Do not infer GPS from a place name.
    matches = re.findall(r'(?im)(?<![A-Za-z])(?:address|location)\s*[:=]\s*([^\n;။.!?]{2,80})', text)
    if matches:
        unique = list(dict.fromkeys(s.strip(' ,.') for s in matches if s.strip(' ,.')))
        return unique[0] if len(unique) == 1 else None
    return extract_location(text)


def _v5_counts(clauses, injury):
    # A person who relays a message is not automatically part of the trapped group.
    reporter = re.compile(r'(?:နောက်)?(?:တစ်|တ|နှစ်|နှစ|သုံး|သုး)ယောက်(?:က|ကလည်း)'
                          r'(?:ပြော|ပြန်ပြော|သတင်းပို့)[^။၊]{0,12}')
    count_clauses = [reporter.sub(' ', c) for c in clauses]
    counts, review, scopes = _counts(count_clauses)
    review = _scope_details(count_clauses, counts, scopes) or review
    current = '။ '.join(c for c in count_clauses if not _time_or_uncertain(c)
                        and not _V5_NEGATIVE['situation'].search(c)
                        and not _V5_NEGATIVE['situation'].search(_compact(c)))
    if counts['minimum_people'] is None:
        standalone, uncertain = _standalone_trapped_count(current)
        if standalone is not None:
            counts.update(minimum_people=standalone, count_source='reported_group')
            review = True
        review = review or uncertain
    # A global statement of no injuries can establish zero. A negative about
    # one individual cannot establish zero for the whole group.
    if injury == 'no_injury' and re.search(
        r'ဘယ်သူမှ\s*ဒဏ်ရာမရ|ဒဏ်ရာရသူ(?:တစ်ယောက်မှ)?မရှိ|'
        r'\b(?:no one|nobody) (?:is|was|were) (?:injured|hurt|wounded)\b|'
        r'\bno (?:injured people|injuries)\b', ' '.join(count_clauses), re.I
    ) and counts['injured_people'] is None:
        counts['injured_people'] = 0
    return counts, review, scopes


def analyze_with_notes(text, location=None, injury_status=None, protected_terms=(), *,
                       gps_coordinates=None, verified=False, encoding="auto"):
    """Return (20-field result, diagnostic notes). Review uncertain output."""
    if not isinstance(text, str) or not text.strip():
        raise ValueError("Please enter an SOS message.")
    if injury_status is not None and injury_status not in {"unknown", "injured", "no_injury"}:
        raise ValueError("Invalid injury_status.")
    if location is not None and (not isinstance(location, str) or not location.strip()):
        raise ValueError("location must be a nonempty string or None.")
    if not isinstance(verified, bool):
        raise ValueError("verified must be a boolean.")
    if isinstance(protected_terms, str):
        raise ValueError("protected_terms must be a collection of strings.")
    protected_terms = tuple(protected_terms)
    original = _normalize(text)
    decoded, encoding_review = normalize_encoding(original, encoding)
    normalized, changes = _v5_normalize(decoded, protected_terms)
    clauses = _clauses(normalized)
    candidate, score, margin = _model_candidate(decoded, normalized)
    active, hazard_review, hazard_conflict = _hazards_v4(clauses)
    statuses, status_review = _v5_statuses(clauses)
    counts, count_review, scopes = _v5_counts(clauses, statuses['injury_status'])
    confirm = list(status_review)
    injury = injury_status if injury_status is not None else statuses["injury_status"]
    if hazard_conflict or len(active) > 1:
        disaster = "other"
        confirm.append("disaster_type")
    elif len(active) == 1:
        disaster = next(iter(active))
        if disaster != candidate or hazard_review:
            confirm.append("disaster_type")
    elif hazard_review:
        # Never promote a negated, uncertain, resolved or reference-only
        # mention using the classifier's fallback score.
        disaster = "other"
        confirm.append("disaster_type")
    else:
        generic = (_generic_trapped_report(normalized)
                   or any(_time_or_uncertain(c) for c in clauses)
                   or any(v != "unknown" for v in statuses.values())
                   or counts["minimum_people"] is not None
                   or bool(re.search(r"(?:အိမ်|တိုက်|နံရံ)ပြို", _compact(normalized))))
        supported = _v4_has_support(normalized, candidate)
        if (candidate != "other" and score >= _FALLBACK_SCORE
                and margin >= _FALLBACK_MARGIN and (not generic or supported)):
            disaster = candidate
        else:
            disaster = "other"
        # A fallback prediction remains a suggestion for review.
        confirm.append("disaster_type")
    if count_review:
        confirm.append("count_source")
    if counts["total_people"] is None:
        confirm.append("total_people")
    if changes or encoding_review or decoded != original:
        confirm.append("text")
    descriptive = location.strip() if location is not None else _v5_location(normalized)
    if location is None:
        confirm.append("descriptive_location")
    gps = _validate_gps(gps_coordinates)
    if gps is None:
        confirm.append("gps_coordinates")
    current = "။ ".join(c for c in clauses if not _time_or_uncertain(c))
    result = {
        "disaster_type": disaster,
        "total_people": counts["total_people"],
        "minimum_people": counts["minimum_people"],
        "children": counts["children"],
        "adults": counts["adults"],
        "elderly": counts["elderly"],
        "pregnant_women": counts["pregnant_women"],
        "disabled_people": counts["disabled_people"],
        "injured_people": counts["injured_people"],
        "situation": statuses["situation"],
        "injury_status": injury,
        "breathing_status": statuses["breathing_status"],
        "bleeding_status": statuses["bleeding_status"],
        "body_parts": _v5_body_parts(current),
        "descriptive_location": descriptive,
        "gps_coordinates": gps,
        "rescue_needs": _v5_needs(clauses),
        "needs_confirmation": list(dict.fromkeys(confirm)),
        "count_source": counts["count_source"],
        "verification_status": "verified" if verified else "unverified",
    }
    return result, {
        "model_candidate": candidate, "model_score_uncalibrated": score,
        "model_margin_uncalibrated": margin, "active_hazard_candidates": sorted(active),
        "encoding_review": encoding_review, "spelling_changes": changes,
        "reported_subsets": scopes,
    }


def extract_sos(text, location=None, injury_status=None, protected_terms=(), *,
                gps_coordinates=None, verified=False, encoding="auto"):
    """Return the app's 20-field JSON-compatible dictionary."""
    return analyze_with_notes(text, location, injury_status, protected_terms,
                              gps_coordinates=gps_coordinates, verified=verified,
                              encoding=encoding)[0]


if __name__ == "__main__":
    import argparse
    import json
    parser = argparse.ArgumentParser(description="Analyze RescueLink v5 Burmese or English SOS text.")
    parser.add_argument("--text", help="Analyze one message and exit.")
    parser.add_argument("--encoding", choices=("auto", "unicode", "zawgyi"), default="auto")
    args = parser.parse_args()
    load_model()
    if args.text is not None:
        print(json.dumps(extract_sos(args.text, encoding=args.encoding), ensure_ascii=False, indent=2))
    else:
        print("RescueLink v5. Enter a message, or type exit to quit.")
        while True:
            try:
                message = input("\nSOS > ").strip()
            except (EOFError, KeyboardInterrupt):
                break
            if message.lower() in {"exit", "quit"}:
                break
            if not message:
                continue
            try:
                print(json.dumps(extract_sos(message, encoding=args.encoding), ensure_ascii=False, indent=2))
            except (ValueError, RuntimeError) as exc:
                print(f"Cannot analyze this message: {exc}")
