export type Language = "en" | "my";
export type Translate = (english: string, burmese: string) => string;

const values: Record<string, string> = {
  PENDING: "စောင့်ဆိုင်းနေ", ACCEPTED: "လက်ခံထား", RESPONDING: "ကယ်ဆယ်နေ",
  RESOLVED: "ဖြေရှင်းပြီး", CANCELLED: "ပယ်ဖျက်ပြီး", UNFLAGGED: "တိုင်ကြားချက်မရှိ",
  UNDER_REVIEW: "စိစစ်နေ", CLEARED: "စိစစ်ပြီး အတည်ပြု", CONFIRMED_FAKE: "အတုအဖြစ် အတည်ပြု",
  VERIFIED: "အတည်ပြုပြီး", APPROVED: "လက်ခံပြီး", REJECTED: "ငြင်းပယ်ပြီး",
  RESCUE_MEMBER: "ကယ်ဆယ်ရေးအဖွဲ့ဝင်", ORGANIZATION_ADMIN: "အဖွဲ့အစည်း စီမံသူ",
  flood: "ရေကြီးမှု", fire: "မီးလောင်မှု", earthquake: "ငလျင်", landslide: "မြေပြိုမှု",
  storm: "မုန်တိုင်း", other: "အခြား",
  ORG_VERIFIED: "အဖွဲ့အစည်း အတည်ပြု", ORG_REJECTED: "အဖွဲ့အစည်း ငြင်းပယ်",
  ORG_RESTORED: "အဖွဲ့အစည်း ပြန်ဖွင့်", ORG_SUSPENDED: "အဖွဲ့အစည်း ဆိုင်းငံ့",
  MEMBER_APPROVED: "အဖွဲ့ဝင် လက်ခံ", MEMBER_REJECTED: "အဖွဲ့ဝင် ငြင်းပယ်",
  ACCOUNT_RESTORED: "အကောင့် ပြန်ဖွင့်", ACCOUNT_SUSPENDED: "အကောင့် ဆိုင်းငံ့",
  SOS_CLEARED: "SOS စိစစ်ပြီး အတည်ပြု", SOS_CONFIRMED_FAKE: "SOS အတုအဖြစ် အတည်ပြု",
};

export function label(value: string | null | undefined, t: Translate) {
  if (!value) return t("Unknown", "မသိရ");
  const english = value.replaceAll("_", " ").toLowerCase().replace(/^./, (letter) => letter.toUpperCase());
  return t(english, values[value] ?? english);
}
