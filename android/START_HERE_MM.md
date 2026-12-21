# RescueLink app အတွက် စတင်ရန်

ဒီ folder ထဲမှာ Android Studio sample app နဲ့ app အဟောင်းထဲ ထည့်နိုင်တဲ့
rescuelink-core library ပါပါတယ်။ အသေးစိတ်ကို README.md မှာ ကြည့်ပါ။

## Sample ကို စမ်းရန်

1. Android Studio မှာ ဒီ folder ကို Open လုပ်ပါ။
2. SDK 37၊ JDK 17 နှင့် Python 3.11 ရှိကြောင်း စစ်ပြီး Gradle Sync လုပ်ပါ။
3. app ကို ဖုန်းပေါ် Run လုပ်ပါ။ ပထမ build အတွက် internet လိုပါတယ်။
4. Text ရေးပြီး Analyze text ကိုနှိပ်ပါ။ Voice အတွက် Record သို့မဟုတ်
   Choose audio file ကိုသုံးပါ။ Transcript ကို စစ်ပြီး Analyze text ကိုနှိပ်ပါ။

## ရှိပြီးသား app ထဲ ထည့်ရန်

rescuelink-core folder ကို project ထဲကူးပြီး README.md ရဲ့
Add to an existing Kotlin app အဆင့်များအတိုင်း Gradle မှာ ချိတ်ပါ။
Kotlin မှာ RescueLinkEngine(applicationContext) ကို ဖန်တီးပါ။
Text အတွက် analyzeText(text) ကို background thread က ခေါ်ပါ။
Voice အတွက် transcribeUri(uri) နဲ့ စာသားပြောင်းပြီး user ကို ပြန်စစ်ခိုင်းပါ။
အတည်ပြုပြီးတဲ့ စာသားကို analyzeText(text) နဲ့ ထပ်ခေါ်ပါ။
GPS ရှိရင် latitude နဲ့ longitude နှစ်ခုလုံးကို ထည့်ပေးနိုင်ပါတယ်။

AI ရလဒ်များကို အတည်မပြုရသေးသော အချက်အလက်အဖြစ် ပြပါ။
SOS ပို့ခြင်း၊ GPS permission ရယူခြင်းနဲ့ server ချိတ်ဆက်ခြင်းကို
ဒီ library က မလုပ်ပါ။ App ဘက်မှာ ချိတ်ပေးရပါမယ်။

ဖုန်းပေါ် ပထမဆုံး voice သုံးချိန် model ကို private storage ထဲ ကူးရပါတယ်။
ဖိုင်များကြီးလို့ storage နဲ့ RAM လုံလောက်မှုကို ဖုန်းအစစ်မှာ စမ်းပါ။
Android APK build နဲ့ ဖုန်းပေါ် voice inference ကို ဒီ environment မှာ
အတည်မပြုနိုင်သေးပါ။ စစ်ပြီးသားအချက်တွေကို VALIDATION.md မှာ ရေးထားပါတယ်။
