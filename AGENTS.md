# Контекст проекта VibeMusic

## Стек и структура
- **D:\VibeMusic**: Android-приложение (`com.violetmusic.app`, `versionName 4.8.9`, `versionCode 39`). Стек: Kotlin + Jetpack Compose + Media3/ExoPlayer. Репозиторий: `yayayaicha/VibeMusic`.
- **D:\VibeMusicMiniApp**: Telegram Mini App + бот (`@VibeMusic222_bot`, Node/Express, `server.js`, деплой Render/Railway). Репозиторий: `yayayaicha/VibeMusicMiniApp`.

## Реализованные фичи
- Стриминг SoundCloud + Audius, поиск, офлайн-кэш (lossless Range-кэш, seek в скачанных HLS).
- Умная волна рекомендаций, плейлисты, импорт из Spotify/SoundCloud/списка строк, Избранное + «Умный микс».
- Плеер: скорость 0.75–2.0x, тон/Nightcore/Slowed, A–B петля, видеообложки Apple Motion, 5-полосный EQ.
- Синхронизированные тексты (LRCLIB/NetEase), подсветка, блюр, дуэты, перемотка по строке.
- Темы Violet Obsidian и Blue Obsidian (настраиваемый блюр/прозрачность), 5 виджетов рабочего стола.

## Текущие задачи и известные баги
1. **Аудит багов**: проверить `AudioEngine.kt` и `PlayerViewModel.kt` на утечки и ошибки состояния.
2. **Известные баги**: неточные тайминги текста на спидапах, поиск текста для части треков, «прыгающая» длительность трека.
3. **Идеи**: нейросеть для генерации/синхронизации текстов.

## Правила работы с кодом
- Не искать и не читать старые логи переписок в `%USERPROFILE%\.gemini` и `AppData`.
- Читать файлы точечно (через поиск по коду или нужный фрагмент), не выводить длинные листинги целиком.
