# Кастомные буры в KubeJS

[English](README.md) · **Русский**

Скопируйте папку `kubejs` в инстанс Minecraft 1.21.1 с NeoForge,
KubeJS 7.2 и Ores and Drills. Не копируйте один и тот же JS дважды.
Выполните `/reload` и соберите Compact Drill или Wide Assay Drill на верстаке.
Первый рецепт открывается после получения буровой головки, второй — после
получения усиленной буровой головки.

Чтобы создать новый бур, скопируйте вызов `drill(...)` в скрипте и задайте ему
уникальный ID. См. [полное руководство](../../../docs/ru/drill-modules-and-profiles.md).
Новые опциональные профили показывают
[компоненты, питание жидкостями, кинетику Create и типизированные интеграции](../../../docs/ru/custom-drill-power-and-components.md),
а `ores_and_drills:render_type_demo` демонстрирует типы отрисовки `solid`, `cutout`,
`cutout_mipped` и `translucent` в базовом профиле и через компоненты.
В `ores_and_drills_addon_examples.js` лежат опциональные примеры рецептов и
трубопроводов для KubeJS Mekanism, KubeThaum, Modern Industrialization и KubeJS
EnderIO; каждый блок проверяет `Platform.isLoaded`, поэтому та же папка работает без
этих модов. При установленном Thaumaturge профиль `ores_and_drills:essentia_demo`
показывает настоящие трубки Thaumaturge: они питают `essentia_in` (фильтр на ignis) и
отводят `essentia_out` в кувшины.

В примере также есть паровая жидкость и ресурсы для кастомного корпуса.
Серверная геометрия коллизии лежит в `kubejs/data`, клиентская модель и анимации —
в `kubejs/assets`. Настройки портов, окон и JEI описаны в
[конструкторе профилей](../../../docs/ru/kubejs-drill-designer.md).
После изменения габаритов или физических портов уже установленный бур нужно переставить.

[Модель, коллизия и эффекты](VISUALS.ru.md).
