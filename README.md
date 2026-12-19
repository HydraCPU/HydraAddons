# HydraAddons

Мод для Minecraft **26.2** на Fabric, написанный на Kotlin.

## Состояние проекта

Это начальная заготовка. Мод собирается, но пока не добавляет игровой функционал.
При запуске он только пишет сообщение `HydraAddons initialized` в лог.

## Требования

- Minecraft 26.2 (Java Edition)
- Java 25
- Fabric Loader 0.20.1 или новее
- Fabric API для 26.2 (`0.161.0+26.2`)
- Fabric Language Kotlin (`1.14.4+kotlin.2.5.0`) — нужен для работы мода
  и будет установлен автоматически, если вы ставите мод через лаунчер с поддержкой зависимостей

## Установка

1. Установите Fabric Loader для Minecraft 26.2.
2. Поместите в папку `mods` файлы:
   - `hydraaddons-1.0.0.jar`
   - Fabric API для 26.2
   - Fabric Language Kotlin
3. Запустите игру.

Готовый файл мода лежит в `build/libs/hydraaddons-1.0.0.jar` после сборки
(в релизах GitHub — во вложениях).

## Сборка из исходников

Нужна Java 25. Gradle устанавливать не нужно, используется wrapper.

```bash
./gradlew build
```

На Windows:

```bash
gradlew.bat build
```

Готовый jar появится в `build/libs/`.

Запуск тестового клиента с модом:

```bash
./gradlew runClient
```

## Технологии

| Компонент | Версия |
|---|---|
| Minecraft | 26.2 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.161.0+26.2 |
| Fabric Language Kotlin | 1.14.4+kotlin.2.5.0 |
| Kotlin | 2.5.0 |
| Fabric Loom | 1.17.20 |
| Gradle | 9.5.1 |
| Java | 25 |

## Структура

```
src/main/kotlin/com/hydraaddons/HydraAddons.kt   — точка входа мода
src/main/resources/fabric.mod.json               — описание мода
```

## Лицензия

MIT
