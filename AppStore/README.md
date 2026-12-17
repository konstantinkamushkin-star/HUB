# App Store screenshots — DiveHub

Премиум-скриншоты для App Store Connect в стиле **Windy**: фото-фон + наклонённый iPhone с UI + крупный заголовок снизу.

## Быстрый старт (iPhone 6.5", 1284×2778)

```bash
cd AppStore
python3 -m venv .venv && source .venv/bin/activate
pip install Pillow
cd ..
python3 AppStore/generate_appstore_screenshots.py
```

Результат: `AppStore/iphone-6_5-marketing-ru/` — 8 PNG для локали **Russian**.

## iPad 13" (2064×2752)

```bash
python3 AppStore/generate_ipad_13_appstore_screenshots.py
```

Результат: `AppStore/ipad-13-inch-appstore-in-use/` (+ копия в `play-upload-tablet-*`).

## Google Play

После iPhone-прогона:

```bash
python3 AppStore/sync_play_upload_from_iphone.py
```

## DEBUG-переменные (simctl)

| Переменная | Назначение |
|------------|------------|
| `DH_APPSTORE_SCREENSHOTS=1` | Обход логина, фикстуры данных |
| `DH_APPSTORE_INITIAL_TAB=N` | Вкладка 0–6 (Explore…Profile) |
| `DH_APPSTORE_EXPLORE_MAP=1` | Карта дайв-сайтов на Explore |
| `DH_APPSTORE_OPEN_DIVE_EDITOR=1` | Открыть редактор с демо-фото |
| `DH_APPSTORE_FREEZE_SPLASH=1` | Заморозить сплэш (бренд-слайд) |

Реализация: `DiveHub/Utilities/AppStoreScreenshot.swift`, `AppStoreFixtures.swift`.

## Набор слайдов (iPhone)

1. Карта дайв-сайтов  
2. Список Explore  
3. Логбук  
4. Лента  
5. Соцсеть  
6. Dive Editor  
7. Профиль  
8. Бренд-сплэш  

## Композиция (`layout: windy`)

- Фон: `AppStore/assets/backgrounds/*.jpg`
- iPhone с UI внутри рамки, наклон ~14°
- Заголовок снизу, белый, крупный
- Рамка: `AppStore/assets/device/device-frame.json`

## Советы

- Симулятор: **iPhone 17 Pro Max** / **iPad Pro 13-inch (M5)** (переопределить `DEVICE=…`).
- Status bar: 9:41, полный заряд (Simulator → Features).
- Повторный прогон даёт стабильный контент за счёт фикстур в DEBUG.
