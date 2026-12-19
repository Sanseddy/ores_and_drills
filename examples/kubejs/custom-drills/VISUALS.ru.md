# Модель, коллизия и эффекты кастомного бура

[English](VISUALS.md) · **Русский**

Этот фрагмент для профиля 2×2×2 из примера. Его надо поместить внутрь объекта,
который передаётся в `drill(id, config, craft)` в KubeJS server_scripts:

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/steam_drill.png',
  animations: 'ores_drills_example:animations/steam_drill.animation.json',
  work_animation: 'animation.ores_drills_example.work',
  idle_animation: 'animation.ores_drills_example.idle',
  collision: 'model',
  collision_model: 'ores_drills_example:geo/steam_drill.geo.json',
  effects: {
    start_sound: 'minecraft:block.piston.extend',
    work_particle: 'minecraft:smoke',
    stop_sound: 'minecraft:block.piston.contract',
    interval: 16,
  },
},
```

- Подготовьте свой PNG и положите его в `kubejs/assets/ores_drills_example/textures/block/steam_drill.png`.
  Если в старом примере указан `drill_frame_side.png`, замените путь: этот PNG больше не входит в мод.
- Видимая геометрия, текстура и движения берутся из `kubejs/assets/<namespace>/...`.
  `work_animation` идёт во время добычи; в других состояниях включается
  `idle_animation`, а если она не задана — воспроизведение работы прекращается.
  Ресурсы доступны клиентам, у которых установлен ресурс-пак.
- Для коллизии `model` файл `collision_model` берётся из
  `kubejs/data/<namespace>/...`, а не из клиентских ресурсов. В примере обе
  копии геометрии одинаковы: клиент и сервер используют одну форму. Вместо
  ссылки можно передать объект Bedrock geometry напрямую в `collision_geometry`.
  Модель должна содержать одну геометрию, помещаться в заявленные габариты
  корпуса и укладываться в бюджет вокселизации. Модельный (0, 0, 0) находится
  на уровне пола по центру прямоугольного корпуса; В игре игрок подходит к
  передней стороне контроллера.
- `collision: 'solid'` занимает коллизией весь корпус, даже если на картинке
  есть просветы. При коллизии `model` пустоты остаются проходимыми; геометрия
  берётся из статической позы и не пересчитывается при вращении бура.
  При размещении оба режима резервируют все клетки корпуса.
- В `effects` можно задать звук и простой тип частицы для старта
  (`start_sound`/`start_particle`), работы (`work_sound`/`work_particle`),
  остановки (`stop_sound`/`stop_particle`) и демонтажа
  (`break_sound`/`break_particle`). `interval` измеряется в тиках и применяется
  только к повторяющимся рабочим эффектам.

## Проверка на тестовом мире

Поставьте корпус лицом во все четыре стороны и проверьте реальные зазоры, порты и рабочую
анимацию. Пустая клетка модели не означает, что в эту клетку можно ставить другой блок:
она остаётся частью корпуса. После смены физической модели уже размещённую машину
следует переустановить. См. [конструктор профиля](../../../docs/ru/kubejs-drill-designer.md).
