# Модель, коллизия и эффекты кастомного бура

[English](VISUALS.md) · **Русский**

Этот фрагмент для профиля 2×2×2 из примера. Его надо поместить внутрь объекта,
который передаётся в `drill(id, config, craft)` в KubeJS server_scripts:

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/steam_drill.png',
  animations: 'ores_drills_example:animations/steam_drill.animation.json',
  render_type: 'cutout_mipped',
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

- В примере уже есть непрозрачный PNG 16×16:
  `kubejs/assets/ores_drills_example/textures/block/steam_drill.png`. У демо-профиля
  компонентов также есть непрозрачные `component_drill_frame.png`,
  `component_drill_frame_working.png`, `component_drill_ember.png`,
  `component_drill_gear.png` и `component_drill_overclock.png`; замените их своей
  графикой. Используйте непрозрачную блочную текстуру, а не тёмный предметный
  значок с прозрачными дырами: GeckoLib накладывает PNG на грани модели, и из-за
  почти прозрачного значка бур выглядит тёмным и просвечивающим. В профиле можно
  задать `working_texture` для отдельной непрозрачной текстуры во время работы, а
  `visual.texture` компонентов наглядно меняет её при установке компонентов.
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

## Типы отрисовки (render_type)

`appearance.render_type` выбирает реальный слой отрисовки всей GeckoLib-модели.
По умолчанию используется `cutout`, поэтому старые профили без этого поля сохраняют
прежний вид. Компонент может переопределить поле через `visual.render_type` по тем же
правилам приоритета, что и остальные визуальные поля: побеждает активный компонент с
наибольшим `priority`, указавший `render_type`, а после его снятия возвращается
следующее значение или базовое.

| Значение | Слой (Minecraft 1.21.1 / NeoForge / GeckoLib 4.9.2) | Что делает |
|---|---|---|
| `solid` | `RenderType.entitySolid(texture)` | Непрозрачно: без alpha-отсечения и смешивания, с отсечением задних граней. Прозрачные пиксели не вырезаются — используйте полностью непрозрачную текстуру. |
| `cutout` (по умолчанию) | `RenderType.entityCutoutNoCull(texture)` | Жёсткое отсечение по alpha 0.1, без смешивания, двусторонняя отрисовка. Совпадает с прежним поведением GeckoLib. |
| `cutout_mipped` | `NeoForgeRenderTypes.getEntityCutoutMipped(texture)` (шейдер `rendertype_entity_smooth_cutout` и мипмапленная текстура) | Жёсткое отсечение по alpha 0.1, без смешивания, с отсечением задних граней и мипмапами. Тонкие края могут сглаживаться на расстоянии; эффект заметен только при «Уровне мипмапов» выше 0 в настройках графики. |
| `translucent` | `RenderType.entityTranslucent(texture)` | Настоящее alpha-смешивание, сортировка при загрузке буфера, двусторонняя отрисовка. Ванильный шейдер всё ещё отбрасывает пиксели с alpha ниже 0.1; пиксели от 0.1 смешиваются по alpha текстуры. |

- Один режим применяется ко всей модели и её рабочей текстуре: GeckoLib не умеет
  задавать слой отдельной кости. Пиксели с alpha ниже 0.1 отбрасываются в `cutout`,
  `cutout_mipped` и `translucent`; `solid` игнорирует alpha.
- Полупрозрачные модели выводятся в translucent-слое после непрозрачной геометрии,
  поэтому фон мира виден сквозь полупрозрачные панели. Перекрывающиеся
  полупрозрачные грани внутри одной GeckoLib-модели всё равно могут сортироваться
  неточно; по возможности избегайте наложения таких поверхностей.
- `render_type` проверяется при загрузке профиля. Неизвестные значения, не-строки и
  базовый `appearance.render_type` без `model` и `texture` отклоняют профиль;
  неверное значение у компонента отклоняет определение компонента. Выбранный режим
  входит в синхронизацию блока (`ResolvedVisual.RenderType`) и в разрешение
  компонентов, поэтому установка, снятие, `/reload` и загрузка сохранённого бура
  обновляют его на клиенте.
- Поле меняет только отрисовку. Коллизия и хитбокс по-прежнему определяются
  `collision` / `collision_model`. Клетки корпуса не перекрывают соседние грани пола,
  стен и потолка, даже если GeckoLib-модель невидима, вырезана или полупрозрачна.

Пример базового профиля и переопределения компонентом (он же в
`ores_and_drills:render_type_demo` с текстурами `render_type_*.png`):

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/render_type_cutout.png',
  render_type: 'cutout_mipped',
  collision: 'solid',
},
components: {
  glass_head: {
    item: 'minecraft:amethyst_shard', slot: 'head', max_installed: 1,
    visual: {
      priority: 10,
      render_type: 'translucent',
      texture: 'ores_drills_example:textures/block/render_type_translucent.png',
    },
  },
},
```

В примере лежат `render_type_solid.png` (непрозрачная), `render_type_cutout.png`
(жёстко вырезанные прозрачные окна) и `render_type_translucent.png`
(полупрозрачные голубые панели), чтобы разница была видна в тестовом мире: `solid`
скрывает фон, `cutout` вырезает окна, а `translucent` смешивает фон сквозь них.

## Проверка на тестовом мире

Поставьте корпус лицом во все четыре стороны и проверьте реальные зазоры, порты и рабочую
анимацию. Пустая клетка модели не означает, что в эту клетку можно ставить другой блок:
она остаётся частью корпуса. После смены физической модели уже размещённую машину
следует переустановить. См. [конструктор профиля](../../../docs/ru/kubejs-drill-designer.md).
