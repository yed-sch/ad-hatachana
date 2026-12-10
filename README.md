# עד התחנה

שעון מעורר לפי מיקום: ישנים באוטובוס או ברכבת, והאפליקציה מעירה לפני התחנה.

- **אתר / PWA:** https://yed-sch.github.io/ad-hatachana/ (עובד כשהמסך דלוק)
- **אפליקציית אנדרואיד:** ממשיכה לעקוב גם כשהמסך כבוי. ה-APK נבנה אוטומטית ב-GitHub Actions ומתפרסם ב-Releases ("latest").

## פיתוח

```
npm ci
npm run sync          # מעתיק את האתר ל-www ומסנכרן ל-android
cd android && ./gradlew assembleDebug
```

קוד האתר הוא `index.html` בלבד. החלק המקומי: `android/app/src/main/java/il/adhatachana/app/NativeAlarmPlugin.java`
(אזעקה על ערוץ השעון המעורר, רטט והתראת מסך מלא), ומעקב הרקע מגיע מהתוסף `@capacitor-community/background-geolocation`.
צלילי האזעקה נוצרים עם `scripts/render_sounds.py`.
