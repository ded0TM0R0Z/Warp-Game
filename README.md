# Тысяча жизней

Самостоятельная 3D RPG для Android. Текущая версия исходников — 0.8.0 (`ru.epoch.magicworld.preview.v07`). Движок реализован на Java и OpenGL ES 2.0. Проект не требует старой платформы WARP GAME.

## Исходники и сборка

Весь Gradle-проект находится в [`1000_lives_android/`](1000_lives_android/). Сохранены оригинальные исходники, ресурсы и тесты.

Требования: JDK 17, Android SDK 35, Gradle 8.9.

```sh
gradle --no-daemon -p 1000_lives_android testDebugUnitTest assembleDebug
```

GitHub Actions автоматически выполняет тесты и собирает debug APK. Открой вкладку Actions, выбери последнюю успешную сборку **1000 Lives Android APK**, затем скачай артефакт **1000-lives-android-apk**. Внутри ZIP находится `app-debug.apk`.

Debug-подпись может различаться между сборками CI. Если Android не принимает обновление, не удаляй старую игру до резервного копирования её сохранений. Проверка запуска и производительности требуется на телефоне.

[Состояние и управление](DEVELOPMENT_STATUS.md) · [Концепция](GAME_DESIGN.md)

## История

Исходное состояние репозитория сохранено в ветке `backup/warp-game-before-1000-lives-extraction` (коммит `5982cafb64066b9fc8f1872f0a243ccf4eb95c2f`). Остальные старые ветки сохранены.
