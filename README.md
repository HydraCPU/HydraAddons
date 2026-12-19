# HydraAddons

Мод для Minecraft **26.2** (Fabric, Kotlin) с игровым меню на C++ (Dear ImGui 1.92 + Vulkan, JNI).

## Возможности

- Меню открывается клавишей **Right Shift** в мире.
- Слева — категории с иконками, в центре — карточки модулей, справа — выезжающая панель настроек.
- **ЛКМ** по карточке или переключателю включает и выключает модуль. **ПКМ** по карточке открывает настройки.
- Настройки и состояния модулей сохраняются в `config/hydraaddons.json`.

### Модуль Slayer Focus

Hide nearby entities while your Slayer boss is alive.

Настройки:

- **Hide Mobs** — скрывать остальных мобов.
- **Hide Players** — скрывать других игроков.
- **Hide Armor Stands** — скрывать посторонние стойки и надписи.
- **Keep Party Visible** — оставлять видимыми участников пати.
- **Keep Minibosses Visible** — оставлять видимыми мини-боссов.

Босс считается живым, если в скорборде есть строка с его таймером («Boss: …») при активном Slayer-квесте или в боссбаре показано имя slayer-босса. Сам босс не скрывается.

## Требования

- Minecraft 26.2 (Java Edition)
- Java 25
- Fabric Loader 0.20.1+, Fabric API `0.161.0+26.2`, Fabric Language Kotlin `1.14.4+kotlin.2.5.0`
- Для сборки: MSVC Build Tools, CMake, Vulkan SDK

## Установка

Поместите в папку `mods` файл `hydraaddons-1.0.1-beta.jar`, Fabric API и Fabric Language Kotlin.

## Сборка из исходников

```bash
./gradlew build
```

На Windows:

```bash
gradlew.bat build
```

Gradle сам собирает нативную библиотеку через CMake и упаковывает её в jar. Готовый файл — `build/libs/hydraaddons-1.0.1-beta.jar`.

Тесты и тестовый клиент:

```bash
./gradlew test
./gradlew runClient
```

## Технологии

| Компонент | Версия |
|---|---|
| Minecraft | 26.2 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.161.0+26.2 |
| Kotlin | 2.5.0 |
| Java | 25 |
| Dear ImGui | 1.92.9b |
| Vulkan | 1.4 SDK |
| Gradle | 9.5.1 |

## Структура

```
src/main/kotlin/         логика модулей, схемы настроек, конфиг
src/client/kotlin/       GUI-контроллер, сервис Slayer Focus, JNI-мост
src/client/java/         миксины (Vulkan/OpenGL, ввод, скрытие сущностей)
native/src/              C++ рендерер ImGui + Vulkan/OpenGL и JNI-мост
native/third_party/      Dear ImGui 1.92.9b, nlohmann/json
```

## Лицензия

MIT
