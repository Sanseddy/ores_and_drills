# Machine balance

**English** · [Русский](../ru/machine-balance.md)

Base values assume 20 TPS, constant power, and room in the output. Output/s and FE/output are long-run averages for single-drop ores, including built-in productivity.

| Drill | Ticks/cycle | Deposit units/s | Built-in productivity | Output/s | Draw | Buffer | FE/output |
|---|---:|---:|---:|---:|---:|---:|---:|
| Burner | 133⅓ | 0.15 | none | 0.15 | 12 deposit units per coal | - | - |
| Electric I | 50 | 0.40 | none | 0.40 | 100 FE/t | 48,000 FE | 5,000 |
| Electric II | 26⅔ | 0.75 | +20% | 0.90 | 360 FE/t | 96,000 FE | 8,000 |
| Electric III | 10 | 2.00 | +45% | 2.90 | 960 FE/t | 192,000 FE | ≈6,621 |

- The burner uses the vanilla furnace fuel table. Coal or charcoal provides 12 cycles, and a lava bucket provides 150 and returns the bucket. Fractional cycle lengths are averages: unused progress carries to the next cycle. An item already lit burns even if the output blocks; no new item ignites while idle. Electric drills pay only while working.
- Wet recipes charge their declared amount on a successful stock drill cycle. Productivity copies use no additional fluid or deposit stock. Tanks and KubeJS profiles are unchanged.
- Factorio 1.1 module effects are unchanged. Only II and III accept productivity modules. The +45% figure is III's built-in bonus, not a module change.
- New survey defaults: detailed pulses 550 ticks at 72 FE/t; regional pulses 1,100 ticks at 100 FE/t. At the maximum base radius, including the 40-tick startup, the totals are 42,480 and 114,000 FE. The focused station uses 4 ticks at 56 FE per layer (224 FE/layer), with a 64,000 FE buffer.
- Recipe and machine IDs stay the same. In-progress stock drill cycles are rescaled proportionally and saved FE is retained. Existing server overrides in `ores_and_drills-seismic.toml` are respected.

[Manufacturing](drill-assembly.md) · [Mining recipes](drill-mining-recipes.md)

## Ore impacts in Sable structures

Only ore carried by a physical Sable sub-level can lose reserves on impact. Terrain outside the structure is unchanged, and lost units produce no item drops.

| Speed removed along the impact axis | Loss of original reserve at the impact point, before rounding |
|---|---:|
| Below 3 blocks/s | None |
| 3 blocks/s | 1% |
| 6 blocks/s | 4% |
| 10 blocks/s | 10% |
| 18 blocks/s or more | 15% |

Severity ramps smoothly between thresholds. Only nearby blocks on the deposit's outline chip: the effect falls to zero at three blocks from an actual contact with loaded terrain. The code checks the exposed ore faces in world space instead of treating the whole front edge as struck. Samples and bounces within 20 ticks (1 s at 20 TPS) share the original contact area; a stronger sample adds only the difference. Acceleration, tangential speed and the first three physics ticks after assembly do not cost ore. A clean extraction or transport can leave the entire vein intact. This is a terrain contact probe after a braking event, not Sable's native contact manifold.

Survey timings above are configured defaults, not a fixed bill for every scan.
See [seismic survey](seismic-survey.md) for radius, presets and scanner upgrades.
