# Interface diagnostics

**English** · [Русский](../ru/interface-diagnostics.md)

On built-in drills, hovering over **i** opens a tooltip. The icon is not
clickable and does not copy data. It is separate from the map's coordinate-copy button.

| Screen | Where to look |
|---|---|
| Solid-fuel drill | Hover over **i** to see the compact tooltip: drill name, bullet status/reason, mining speed and remaining fuel. |
| Electric drills I–III | The compact Factorio-style tooltip shows the drill name, bullet status/reason, actual mining speed with the final bonus (for example `Mining speed: 0.90/s (+20%)`) and the productivity total (`Productivity: +20%`). Positive bonuses are green and negative ones red. Energy, tanks and the productivity bar percentage are not listed in the tooltip; their gauges and mechanics remain in the GUI. Use the double-chevron button to reveal Upgrades. |
| Custom drill | Use **Rows** to toggle diagnostic fields. The available fields depend on the profile; energy and tanks are not diagnostic rows. |
| Assembly Table | The standard screen shows the crafting state and output; there is no separate Info control. |
| Seismic stations | The main screen shows power, progress and survey state. **Report** and **3D** display results independently of drill diagnostics. |

## Checks

Try empty and full output, low power, two tanks and a profile change. On a
custom drill, disable all rows and enable one again. On electric drills, verify
that a module cannot be placed into a hidden slot while the upgrade section is closed.
With a small window, check that tooltip and scroll regions do not hide buttons.

Drill rotation spins up and coasts down smoothly using visual inertia and the
mined ore's resistance. Power loss brakes quickly but smoothly, and a restart
continues accelerating from the current visible speed. This is cosmetic only:
it never changes mining, drops, energy or fluid use.

[Modules and custom drills](drill-modules-and-profiles.md) · [Seismic surveys](seismic-survey.md)
