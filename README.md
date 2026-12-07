# Random Video Clips (Android)

تطبيق يقص 5 مقاطع عشوائية (60 ثانية لكل مقطع) بدون إعادة ترميز.

## طريقتا التنفيذ
- **Termux (الافتراضي):** يشغّل سكربت `app/src/main/assets/clip_script.sh` بالضبط (ffprobe + ffmpeg `-c copy`)، ويستبدل فقط `Video_URL` بالرابط أو اسم الملف. الإخراج في `Download/MEGA Downloads`.
- **مدمج:** MediaExtractor/MediaMuxer بدون Termux (روابط http/https فقط).

## إعداد Termux (مرة واحدة)
```bash
mkdir -p ~/.termux; grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties; termux-reload-settings; pkg install -y ffmpeg; termux-setup-storage
```
ثم اسمح للتطبيق بإذن «Run commands in Termux environment».

## البناء
أي push إلى `main` يبني APK وينشره كـ Release ويحذف الإصدارات السابقة.
التوقيع بمفتاح ثابت (`app/debug.keystore`) حتى تُثبَّت التحديثات فوق بعضها.
