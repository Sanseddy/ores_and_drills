# Custom drills in KubeJS

**English** · [Русский](README.ru.md)

Copy the `kubejs` folder into your Minecraft 1.21.1 NeoForge instance with
KubeJS 7.2 and Ores and Drills installed. Do not copy the same JS twice.
Run `/reload`, then craft Compact Drill or Wide Assay Drill at a crafting table.
The recipe book unlocks them on getting a drill head or reinforced drill head, respectively.

Copy a `drill(...)` call in the script and give it a unique ID to define a
new machine. See [the full guide](../../../docs/en/drill-modules-and-profiles.md).

The example also includes steam resources and a custom drill appearance. Server-side
collision geometry is under `kubejs/data`; client models and animation are under
`kubejs/assets`. For ports, configurable screens and JEI, see the
[profile designer](../../../docs/en/kubejs-drill-designer.md).
If you change a placed drill's dimensions or physical ports, replace the drill.

[Model, collision and effects](VISUALS.md).
