# Mic Booster

Простое Android-приложение: берёт звук с микрофона, усиливает голос и
отдаёт его в наушники и/или сохраняет в WAV-файл.

Логика усиления перенесена из плагина exteraGram `mic_booster`:
- усиление x1 … x30 (по умолчанию x8);
- бас (low-pass ~130 Гц), 0 … 2.4 (по умолчанию 1.0);
- мягкий лимитер, чтобы звук не хрипел при клиппинге.

Telegram-хуки и отправка в чат удалены: приложение работает само по себе.
Сети приложение не использует.

## Важно про безопасность
- Слушать через динамик вместе с микрофоном нельзя: будет свист.
  Используй **наушники**.
- На больших усилениях звук очень громкий. Начинай с малого и береги слух.

## Сборка
Как у AutoTyper: GitHub → Actions → **Build APK** → скачать артефакт
`MicBooster-debug-apk`.

## Структура
```
settings.gradle.kts
build.gradle.kts
gradle.properties
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/res/values/strings.xml
app/src/main/java/com/micbooster/Boost.kt        — DSP (усиление, бас, лимитер)
app/src/main/java/com/micbooster/MicEngine.kt    — микрофон → Boost → наушники / WAV
app/src/main/java/com/micbooster/MainActivity.kt — интерфейс
.github/workflows/build.yml
```
