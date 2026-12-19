# Рецепты Сборочного стола

[English](assembly-recipes.en.md) · **Русский**

Для Ores and Drills на Minecraft 1.21.1 / NeoForge. Рецепты обоих способов попадают
в сам Сборочный стол, а не только в просмотрщик рецептов. KubeJS не требуется для датапака.

## KubeJS 7.2

Скопируйте `examples/kubejs/assembly-recipes/kubejs/server_scripts/assembly_recipes.js`
в `kubejs/server_scripts/` своей сборки. Измените идентификаторы под свою сборку и выполните `/reload`.
На сервере нужен доступ к этой команде.

```js
ServerEvents.recipes(event => {
    event.remove({id: 'ores_and_drills:efficiency_module_1'})

    event.recipes.ores_and_drills.drill_assembly(
        '2x ores_and_drills:iron_rod',
        ['3x minecraft:iron_ingot', '2x #c:ingots/copper'],
        80
    ).id('kubejs:assembly/iron_rod_alt')
})
```

Аргументы: выход, список компонентов по порядку слотов, время в тиках.
Можно использовать ID предметов и теги `#namespace:tag`.
Удаляйте по **ID рецепта**, а не по ID результата: например, у мотора ID рецепта
`ores_and_drills:assembly/electric_motor`, хотя ID предмета `ores_and_drills:electric_motor`.
Чтобы удалить все рецепты только этого стола, используйте
`event.remove({type: 'ores_and_drills:drill_assembly'})` **до** добавления своих.

## Датапак

Готовый пример: [датапак со своими рецептами](../examples/datapacks/assembly-recipes/).
Положите папку с `pack.mcmeta` в `saves/<мир>/datapacks/` (на сервере — в
`<папка мира>/datapacks/`), включите датапак и выполните `/reload`.
Если правите рецепты уже в открытом интерфейсе, после перезагрузки закройте и снова откройте стол.

Для добавления создайте `data/<ваш_неймспейс>/recipe/<имя>.json`:

```json
{
  "type": "ores_and_drills:drill_assembly",
  "parts": [
    {"ingredient": {"tag": "c:ingots/copper"}, "count": 3},
    {"ingredient": {"item": "minecraft:iron_ingot"}}
  ],
  "result": {"id": "ores_and_drills:iron_rod", "count": 2},
  "duration": 80
}
```

Чтобы удалить рецепт мода, добавьте его путь в фильтр `pack.mcmeta` датапака более высокого приоритета.
У `ores_and_drills:speed_module_1` пространство имён — `ores_and_drills`,
путь внутри пространства имён — `recipe/speed_module_1.json`. В фильтре используются регулярные выражения:

```json
{
  "pack": {"pack_format": 48, "description": "Сборочный стол: свои рецепты"},
  "filter": {
    "block": [
      {"namespace": "ores_and_drills", "path": "^recipe/speed_module_1\\.json$"}
    ]
  }
}
```

Чтобы заменить рецепт, положите полноценный JSON по тому же пути `data/ores_and_drills/recipe/speed_module_1.json`.
Фильтр не скрывает рецепт из своего или более приоритетного датапака. В примерах KubeJS и датапак
удаляют разные рецепты и могут использоваться одновременно. У каждого нового рецепта свой ID.

## Ограничения

- От 1 до 6 компонентов. Порядок в `parts` соответствует порядку ячеек стола.
- От 1 до 64 предметов на компонент; не указывайте больше максимального стака этого предмета.
- Если `count` компонента опущен, требуется 1 предмет.
- От 20 до 12 000 тиков. 80 тиков — 4 секунды при 20 TPS.
- Результат должен помещаться в один стак.
- В конфигурации KubeJS сначала удаляйте старый рецепт, затем добавляйте замену.
- Для переноса датапака не копируйте примеры в файлы самого мода: это отдельная папка или ZIP.

## Как диагностировать переопределение

Если результат не изменился после `/reload`, проверьте ID и порядок датапаков, затем
заново откройте Сборочный стол. Другой рецепт с таким же результатом не удаляется
вместе с выбранным. Стол запоминает выбор по ID; изменение сортировки списка не меняет этот ID.
[Игровое руководство](ru/drill-assembly.md) · [Рецепты добычи](ru/drill-mining-recipes.md).
