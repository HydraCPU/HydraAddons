# HydraAddons

Мод для Minecraft **26.2** (Fabric, Kotlin) с игровым меню на C++ (Dear ImGui 1.92, Vulkan или OpenGL, JNI).

## Возможности

- Меню открывается клавишей **Right Shift** в мире.
- **Ctrl+K** или клик по строке поиска ищет модули во всех видимых разделах. **Enter** открывает настройки первого результата, **Esc** очищает поиск.
- Слева — категории с иконками, в центре — карточки модулей, справа — выезжающая панель настроек.
- **ЛКМ** по карточке или переключателю включает и выключает модуль. **ПКМ** по карточке открывает настройки, повторный ПКМ закрывает их.
- Для назначения клавиши нажмите **СКМ по карточке** или **ЛКМ по квадратной кнопке привязки** рядом с переключателем. **Esc** во время назначения снимает привязку. **Левый Shift + ЛКМ** по кнопке меняет режим между переключением и удержанием.
- Настройки и состояния модулей сохраняются в `config/hydraaddons.json`.

### Slayers → General

В **Visibility** можно по отдельности скрыть или вернуть разделы Zombie, Wolf, Spider, Enderman, Blaze и Vampire. General доступен всегда. Видимость влияет только на меню.

#### Slayer Focus

Hide nearby entities while your Slayer boss is alive.

Настройки:

- **Hide Mobs** — скрывать остальных мобов.
- **Hide Players** — скрывать других игроков.
- **Hide Armor Stands** — скрывать посторонние стойки и надписи.
- **Keep Party Visible** — оставлять видимыми участников пати.
- **Keep Minibosses Visible** — оставлять видимыми мини-боссов.

Босс считается живым, если в скорборде есть строка с его таймером («Boss: …») при активном Slayer-квесте или в боссбаре показано имя slayer-босса. Сам босс не скрывается.

### AutoClicker

Включается в разделе **Combat**. В режиме **Hold** первый удар остаётся ручным, а повторы начинаются после случайной задержки из диапазона **Hold delay** (по умолчанию 100–150 мс). В режиме **Toggle** повторы запускаются и останавливаются клавишей **Toggle key** (по умолчанию **J**). Для запуска повторов и включения модуля используйте разные клавиши.

Обе границы **CPS** (1–20, по умолчанию 10–14) и **Hold delay** (0–2000 мс) настраиваются отдельно. **Gaussian timing** чаще выбирает значения около середины диапазона CPS. **Terminator only** ограничивает повторы предметом Terminator. При открытии меню повторы останавливаются.

### AutoSprint

Удерживает спринт в мире, пока модуль включён. При открытии меню или экрана, потере фокуса и выключении модуля клавиша спринта отпускается. Настроек нет.

## Требования

- Minecraft 26.2 (Java Edition)
- Java 25
- Fabric Loader 0.20.1+, Fabric API `0.161.0+26.2`, Fabric Language Kotlin `1.14.4+kotlin.2.5.0`
- Для сборки на Linux нужны CMake, компилятор C++20, Make или Ninja, заголовки и библиотеки Vulkan и OpenGL.
- Для сборки на Windows нужны Visual Studio 2022 Build Tools с C++, CMake и Vulkan SDK.

## Установка

Поместите в папку `mods` файл `hydraaddons-1.0.3-beta.jar`, Fabric API и Fabric Language Kotlin.

## Сборка из исходников

```bash
./gradlew build
```

На Windows:

```bash
gradlew.bat build
```

Gradle собирает нативную библиотеку текущей платформы через CMake и упаковывает её в `build/libs/hydraaddons-1.0.3-beta.jar`. На Linux это `libhydraaddons_native.so`, на Windows — `hydraaddons_native.dll`.

Чтобы собрать JAR для обеих систем, передайте путь к библиотеке второй платформы из той же версии исходников. Например, на Linux используйте `./gradlew build -PextraNative=/path/to/hydraaddons_native.dll`.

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
