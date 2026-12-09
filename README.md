# سوبر فلاش — Honor X9c (BRP-NX1)

## الميزات
- تشغيل/إطفاء الفلاش + سلايدر للسطوع (Android 13+ عبر `turnOnTorchWithStrengthLevel`).
- زر "⚡ أقصى سطوع": فلاش النظام يعمل على المستوى الافتراضي، والتطبيق يصل لأقصى مستوى.
- وميض سريع (ستروب) مع سلايدر للسرعة من 1 إلى 25 ومضة/ثانية.
- وضع الروت: كتابة مباشرة في `/sys/class/leds` لتجاوز حدود نظام الكاميرا حتى أقصى تيار يسمح به الكيرنل، مع إمكانية تشغيل كل الليدات معاً.
- زر في الإعدادات السريعة (اسحب الإشعارات ← تعديل ← أضف "سوبر فلاش").

## البناء
1. افتح المجلد في Android Studio (نسخة Ladybug أو أحدث).
2. انتظر Gradle Sync.
3. Build ← Build APK(s)، أو شغّل مباشرة على الهاتف عبر USB.

من سطر الأوامر: `./gradlew assembleDebug` والملف يكون في `app/build/outputs/apk/debug/`.

## فحص عقد الفلاش يدوياً (روت)
```sh
su -c 'for d in /sys/class/leds/*; do echo "$(basename $d) max=$(cat $d/max_brightness)"; done'
```

نتيجة Honor X9c: led:torch_0 و led:torch_1 (500 لكل منهما)، led:switch_0/1/2،
led:flash_0/1 (1500 للومضات القصيرة فقط)، torch-light0/1 (واجهة جانبية بحد 255).

تشغيل يدوي بأقصى سطوع (الليدين 500mA):
```sh
su -c 'cd /sys/class/leds; for s in led:switch_*; do echo 0 > $s/brightness; done;
echo 500 > led:torch_0/brightness; echo 500 > led:torch_1/brightness;
for s in led:switch_*; do echo 1 > $s/brightness; done'
```
إطفاء:
```sh
su -c 'cd /sys/class/leds; for s in led:switch_*; do echo 0 > $s/brightness; done;
echo 0 > led:torch_0/brightness; echo 0 > led:torch_1/brightness'
```

## ملاحظة عن "أكثر من الأقصى"
الكيرنل يقيّد القيمة بـ `max_brightness`. تجاوزها يحتاج تعديل الـ device tree وبناء كيرنل،
وهذا يعرّض الليد للاحتراق، لذلك لم يُضمَّن.
