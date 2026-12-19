# Solid ores: textures and models

**English** · [Русский](../ru/solid-ore-models.md)

Deposit visuals are derived from baked faces of the ore block in the active
resource pack. The generator uses the four vertices, actual UVs including cropping
and rotation, tint and layer depth. Translucent overlays are composited over the
underlying face. Empty space outside opaque geometry is not treated as ore speckles.

For a solid ore, the generator uses the palette and contours of each face. A ring
accent is used only when the source has a strong radial motif; layered textures
keep their original direction. Pixels outside the original silhouette stay
transparent. Coverage at each stage is measured against the visible face area,
not the empty pixels around it.

## Mark a block as a solid ore

If an opaque ore has colours so close to its assumed host rock that it is detected
as speckled, add its block ID to this data pack tag:

File: `data/ores_and_drills/tags/block/solid_ores.json`

```json
{
  "replace": false,
  "values": ["yourmod:your_solid_ore"]
}
```

The tag changes only the visual classification of supported deposits. It does
not register the block as an ore, change reserves or affect world generation.

## Limitations

This projects baked faces from standard client models onto a deposit surface.
It does not copy the ore's physical model into the world. The texture comes
from its first frame. Shaders, dynamic block-entity renderers and geometry not
represented by baked faces are not sampled. Models with many distinct surfaces
share a limited atlas reserve. When it fills up, the number of variants is reduced;
faces and UVs are not replaced with unrelated ones.

## How adjacent blocks meet

For fully opaque, coplanar faces of the same material, adjoining pixels agree
in their reveal threshold and final colour. The mineral pattern is generated
across the whole set of tiles, with no dark border around each block. It uses
the colours of the active source texture. Larger identifiable details such as
rings and layers are shifted and warped across the surface rather than stamped
at the centre of every block.

Variants are chosen from face-plane coordinates with a separate offset for each
plane. The twelve tiles repeat every four blocks along U and every three along V.
A boundary between different depletion stages remains visible. No seam matching
is imposed between different ores, around corners or across faces with cutouts.
If atlas slots run out, the affected group of faces keeps an independent pattern.

Model UV rotation is supported. Seamless output is not guaranteed for arbitrary
world states and block rotations, dynamic models, corners or unlike materials.
Visual processing and this tag do not replace the [data pack rules](ore-deposit-datapacks.md)
needed to register an unsupported block as an ore.
