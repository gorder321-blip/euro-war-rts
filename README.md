# Война в Европе: RTS 3D (v1.1)

3D Android RTS игра (OpenGL ES 2.0). Проект переведён на стандартную структуру Gradle,
чтобы APK собирался автоматически на GitHub Actions — без локального Android SDK.

## Как получить APK через GitHub

1. Создайте новый репозиторий на GitHub (например, `euro-war-rts`), **без** README/лицензии при создании.
2. Загрузите в него содержимое этой папки целиком (сохранив структуру папок) — через веб-интерфейс
   (кнопка "Add file → Upload files", можно перетащить всю папку) или через git:
   ```bash
   cd euro-war-rts
   git init
   git add .
   git commit -m "Initial commit"
   git branch -M main
   git remote add origin https://github.com/<ваш-логин>/<репозиторий>.git
   git push -u origin main
   ```
3. Откройте вкладку **Actions** в репозитории — сборка "Build APK" запустится автоматически
   при пуше в `main` (занимает 2-4 минуты).
4. Когда сборка позеленеет, зайдите в неё и внизу страницы в разделе **Artifacts** скачайте
   `euro-war-rts-debug-apk` (это zip с готовым APK внутри).
5. Установите APK на Android-телефон (разрешите установку из неизвестных источников при запросе).

### Чтобы получить ссылку на готовый релиз
Создайте тег вида `v1.1` и запушьте его — тогда сборка дополнительно создаст
GitHub Release с прикреплённым APK:
```bash
git tag v1.1
git push origin v1.1
```

### Собрать вручную (workflow_dispatch)
Во вкладке Actions → Build APK → Run workflow — можно запустить сборку без пуша.

## Локальная сборка в Termux (альтернатива)
Исходный скрипт `build-termux.sh` оставлен для сборки прямо на телефоне через Termux
(требует aapt2, d8, zipalign, apksigner, javac — пакеты Termux):
```bash
bash build-termux.sh
```

## Структура проекта
```
app/src/main/java/com/eurowar/rts/   — исходники (Java)
app/src/main/res/                    — ресурсы (иконка, строки)
app/src/main/AndroidManifest.xml
app/build.gradle                     — настройки приложения (minSdk 24, targetSdk 34)
.github/workflows/build-apk.yml      — сборка APK в облаке GitHub Actions
```

## Об игре
Про боевые действия в европейском селе с двумя сторонами: Украина и Россия (РФ).
Выбор стороны в меню, высадка техники, выделение тапом/рамкой, приказ «ОГОНЬ!»,
3D-бронетехника, туман войны, большая карта «Село Степовое» (3600×2200).
