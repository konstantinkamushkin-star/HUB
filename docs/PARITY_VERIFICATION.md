# Parity verification (DoD)

Перед тем как помечать экран в [android-ios-parity.md](./android-ios-parity.md) как **OK**, проверить:

## 1. Визуальная структура

- [ ] Заголовок экрана / навбар соответствует iOS (центрирование, кнопки слева/справа).
- [ ] Отступы секций согласованы с токенами (`IosDesign` / эталонный скрин).
- [ ] Состояния списков: pull-to-refresh, если есть на iOS.

## 2. Тексты

- [ ] RU и EN: смысл совпадает с `LocalizationService` / iOS таблицами для этого экрана.
- [ ] Нет «застрявших» английских строк в `values-ru`, если на iOS они локализованы.

## 3. Состояния данных

- [ ] Loading, empty, error — те же сценарии, что на iOS.
- [ ] После действия пользователя список/кэш обновляется так же по смыслу.

## 4. Навигация и deep links

- [ ] Переходы на дочерние экраны совпадают (inner routes / табы / sheets).
- [ ] `divehub://…` и пуши открывают тот же поток, что на iOS (см. `DiveHubApp` / iOS handlers).

## 5. Регресс

- [ ] Смена языка в настройках не ломает экран.
- [ ] Кнопка «Назад» / predictive back не оставляет битый стек.

## Опционально (CI)

- Скриншот-тесты Compose для стабильных экранов (логин, лента пустая, explore list).
- Полная матрица: [DiveHubAndroid/docs/SCREENSHOT_QA_MATRIX.md](../DiveHubAndroid/docs/SCREENSHOT_QA_MATRIX.md).

## Локализации (CI)

- Запуск: `python3 DiveHubAndroid/scripts/verify-locale-string-keys.py` — должен завершаться с кодом 0.
- При добавлении ключей в `values/strings.xml` прогнать `sync_missing_locale_strings.py` или вручную добавить переводы в `values-*`.
