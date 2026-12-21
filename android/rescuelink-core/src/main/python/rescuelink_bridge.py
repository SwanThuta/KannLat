"""Small JSON boundary used by the Android Kotlin library."""
import json
import rescuelink_nlp_mobile


def analyze_json(text, context_json="{}"):
    context = json.loads(context_json)
    result = rescuelink_nlp_mobile.extract_sos(
        text,
        location=context.get("location"),
        gps_coordinates=context.get("gps_coordinates"),
        encoding=context.get("encoding", "auto"),
    )
    return json.dumps(result, ensure_ascii=False, allow_nan=False)
