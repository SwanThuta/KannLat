"""Conservative, editable group suggestions for the Android review form."""
import re
import rescuelink_nlp_mobile as n

# Age and gender are separate dimensions. Men and women never add to age totals.
_EN = {
    "children": r"children|child|kids?|babies|baby",
    "boys": r"boys?", "girls": r"girls?",
    "adults": r"adults?", "elderly": r"elderly(?: people)?|elders?|seniors?|old people|older people",
    "men": r"men|man", "women": r"women|woman",
}
_MY = {
    "children": ["ကလေး", "ကလေးငယ်", "ကလေးလေး"],
    "boys": ["ယောက်ျားလေး", "ယောကျ်ားလေး"], "girls": ["မိန်းကလေး"],
    "adults": ["လူကြီး", "အရွယ်ရောက်သူ"],
    "elderly": ["သက်ကြီး", "သက်ကြီးရွယ်အို", "သက်ကြီးသူ", "လူအို", "အိုမင်းသူ"],
    "men": ["ယောက်ျား", "အမျိုးသား"], "women": ["မိန်းမ", "အမျိုးသမီး"],
}
_EN_ROLES = "|".join(f"(?P<{key}>{pattern})" for key, pattern in _EN.items())
_EN_COUNT = re.compile(
    rf"(?<![A-Za-z0-9၀-၉])(?P<number>{n._EN_NUMBER})\s*(?:{_EN_ROLES})(?![A-Za-z])", re.I)
_MY_ROLES = {n._compact(alias): key for key, aliases in _MY.items() for alias in aliases}
_MY_COUNT = re.compile(
    r"(?P<role>" + "|".join(re.escape(k) for k in sorted(_MY_ROLES, key=len, reverse=True))
    + rf")(?P<number>{n.NUMBER_PATTERN})(?:ယောက်|ဦး|ပါး)(?![\u102b-\u103e])")


def extract_breakdown(text):
    decoded, _ = n.normalize_encoding(text, "auto")
    normalized, _ = n._v5_normalize(decoded, ())
    found = {}
    review = False
    for clause in n._clauses(normalized):
        compact = n._compact(clause)
        # These phrases do not establish a current, exact group count.
        if (n._time_or_uncertain(clause) or n._COUNT_NEG.search(clause)
                or n._V5_NEGATIVE["situation"].search(clause)
                or n._V5_NEGATIVE["situation"].search(compact)
                or re.search(r"\b(?:of|among|including|about|around|roughly|maybe|or|not|no)\b|ထဲက|လောက်|ခန့်|မရှိ|မဟုတ်", clause, re.I)):
            review = True
            continue
        matches = [(m.start(), next(k for k in _EN if m.group(k) is not None),
                    n._english_number(m.group("number"))) for m in _EN_COUNT.finditer(clause)]
        matches += [(m.start(), _MY_ROLES[m.group("role")], n.to_number(m.group("number")))
                    for m in _MY_COUNT.finditer(compact)]
        for _, role, value in matches:
            if value is None or (role in found and found[role] != value):
                review = True
                continue
            found[role] = value
    # Subgroups can overlap a generic count. Never add them to that count.
    if "boys" in found or "girls" in found:
        subgroup = found.get("boys", 0) + found.get("girls", 0)
        if "children" in found:
            if subgroup > found["children"]:
                review = True
        else:
            found["children"] = subgroup
    result = {key: found.get(key) for key in ("children", "adults", "elderly", "men", "women")}
    return {**result, "needs_review": review}
