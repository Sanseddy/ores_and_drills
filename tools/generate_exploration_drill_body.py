from pathlib import Path
import json
import math
import re

root = Path(__file__).resolve().parents[1] / "src/main/resources/assets/ores_and_drills"
model_dir = root / "models/block"
prefix = "ores_and_drills:block/"
state_dir = root / "blockstates"


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


# Axis, direction, and the two axes (and signs) along each vanilla UV rectangle.
face_axes = {
    "north": (2, -1, 0, -1, 1, -1),
    "south": (2, 1, 0, 1, 1, -1),
    "west": (0, -1, 2, 1, 1, -1),
    "east": (0, 1, 2, -1, 1, -1),
    "up": (1, 1, 0, 1, 2, 1),
    "down": (1, -1, 0, 1, 2, -1),
}


def clip(e, cell):
    a, b = e["from"], e["to"]
    center = [16 * i for i in cell]
    lo = [max(a[i], center[i]) for i in range(3)]
    hi = [min(b[i], center[i] + 16) for i in range(3)]
    if any(n <= l for l, n in zip(lo, hi)):
        return None

    def axis_uv(axis, sign, first, last):
        start, end = ((lo[axis], hi[axis]) if sign > 0 else (b[axis] - hi[axis] + a[axis], b[axis] - lo[axis] + a[axis]))
        t = lambda v: round(first + (last - first) * (v - a[axis]) / (b[axis] - a[axis]), 6)
        return t(start), t(end)

    faces = {}
    for direction, face in e["faces"].items():
        n, sign, u, us, v, vs = face_axes[direction]
        if (sign < 0 and lo[n] != a[n]) or (sign > 0 and hi[n] != b[n]):
            continue  # An interior cut isn't a new face.
        u1, v1, u2, v2 = face["uv"]
        uu, uU = axis_uv(u, us, u1, u2)
        vv, vV = axis_uv(v, vs, v1, v2)
        faces[direction] = dict(face, uv=[uu, vv, uU, vV])
    if not faces:
        return None
    return dict(e, **{"from": [lo[i] - center[i] for i in range(3)],
                      "to": [hi[i] - center[i] for i in range(3)], "faces": faces})


def make_item_model(base):
    # Match the vanilla block's 30/225 angle and fit the actual outline, not the nominal cube.
    elements = []
    yaw, pitch = map(math.radians, (225, 30))
    screen = []
    for model_element in base["elements"]:
        e = dict(model_element)
        for k in ("from", "to"):
            e[k] = [v / 2 for v in e[k]]
        a, b = e["from"], e["to"]
        for x in (a[0], b[0]):
            for y in (a[1], b[1]):
                for z in (a[2], b[2]):
                    cx, cy, cz = x - 8, y - 8, z - 8
                    depth = -math.sin(yaw) * cx + math.cos(yaw) * cz
                    screen.append((math.cos(yaw) * cx + math.sin(yaw) * cz,
                                   math.cos(pitch) * cy - math.sin(pitch) * depth))
        elements.append(e)
    x, y = zip(*screen)
    scale = 15.75 / max(max(x) - min(x), max(y) - min(y))
    return {**base, "elements": elements, "display": {"gui": {
        "rotation": [30, 225, 0],
        "translation": [round(-scale * (max(axis) + min(axis)) / 2, 6) for axis in (x, y)] + [0],
        "scale": [round(scale, 6)] * 3,
    }}}


design = read(Path(__file__).with_name("exploration_redesign.json"))
base = design["base"]
body = base["elements"]
sources = [("base", base, body, {})] + [
    (layer["name"], layer["model"], layer["model"]["elements"], layer["when"])
    for layer in design["layers"]
]
for name, layer, elements, conditions in sources:
    assert re.fullmatch(r"base|upgrade_[1-4]|analyzer_[1-3]", name)
    for element in elements:
        assert all(0 <= a < b <= 32 for a, b in zip(element["from"], element["to"])), (name, element)
        assert not element.get("rotation"), element
        for direction, face in element["faces"].items():
            assert direction in face_axes and len(face["uv"]) == 4 and all(0 <= uv <= 16 for uv in face["uv"]), face
emitter = design["emitter"]
for element in emitter["elements"]:
    assert all(0 <= a < b <= 32 for a, b in zip(element["from"], element["to"])), element
    assert element["from"][1] >= 3.25, element
    assert not element.get("rotation"), element
write(model_dir / "precision_seismic_emitter.json", emitter)
combined = {**base, "textures": {**base["textures"], **emitter["textures"]},
            "elements": body + emitter["elements"]}
item = make_item_model(combined)
write(root / "models/item/exploration_drill.json", item)
legacy_model = "exploration_body/precision_legacy"
write(model_dir / f"{legacy_model}.json",
      {key: value for key, value in item.items() if key != "display"})
write(model_dir / f"{legacy_model}_active.json",
      {"parent": prefix + legacy_model, "textures": design["activeTextures"]})

# Author models with internal facing SOUTH; the visual front is north (towards the player).
rotations = {"north": 180, "east": 270, "south": 0, "west": 90}
# Old saves keep one occupied cell but display a compact version of the new instrument.
main = []
for face, angle in {"north": 0, "east": 90, "south": 180, "west": 270}.items():
    for active in (False, True):
        base_ref = prefix + legacy_model + ("_active" if active else "")
        apply = {"model": base_ref}
        if angle:
            apply["y"] = angle
        main.append({"when": {"body": "false", "facing": face, "active": str(active).lower()}, "apply": apply})
parts = []
generated = set()
for x in range(2):
    for y in range(2):
        for z in range(2):
            cell = (1 - x, y, z)
            controller = (x, y, z) == (1, 0, 0)
            where = {"body": "true"} if controller else {
                "offset_x": str(x), "offset_y": str(y), "offset_z": str(z)}
            target = main if controller else parts
            for name, layer, elements, conditions in sources:
                boxes = [piece for e in elements if (piece := clip(e, cell))]
                if not boxes:
                    continue
                model = f"exploration_body/{x}{y}{z}_{name}"
                generated.add(model_dir / f"{model}.json")
                write(model_dir / f"{model}.json",
                      {"parent": "minecraft:block/block", "textures": base["textures"] | layer["textures"],
                       "elements": boxes})
                active_states = (False, True) if name == "base" else (None,)
                for active in active_states:
                    local = model
                    when = where | conditions
                    if active is not None:
                        when = when | {"active": str(active).lower()}
                        if active:
                            local = model + "_active"
                            generated.add(model_dir / f"{local}.json")
                            write(model_dir / f"{local}.json",
                                  {"parent": prefix + model, "textures": design["activeTextures"]})
                    for facing, rotation in rotations.items():
                        apply = {"model": prefix + local}
                        if rotation:
                            apply["y"] = rotation
                        target.append({"when": when | {"facing": facing}, "apply": apply})
write(state_dir / "exploration_drill.json", {"multipart": main})
write(state_dir / "exploration_drill_part.json", {"multipart": parts})
for old in (model_dir / "exploration_body").glob("*.json"):
    if old not in generated and re.fullmatch(r"[01]{3}_(base(_active)?|upgrade_[1-4]|analyzer_[1-3])\.json", old.name):
        old.unlink()

# The collision loader mirrors X, then rotates 180 degrees for internal NORTH.
# Express the same authored (SOUTH) base geometry in that loader's Bedrock coordinates.
cubes = []
for e in body:
    a, b = e["from"], e["to"]
    cubes.append({"origin": [round(8 - b[0], 5), a[1], round(a[2] - 16, 5)],
                  "size": [round(b[i] - a[i], 5) for i in range(3)], "uv": [0, 0]})
write(root / "geo/exploration_collision.geo.json", {
    "format_version": "1.12.0",
    "minecraft:geometry": [{
        "description": {"identifier": "geometry.exploration_drill_collision",
                        "texture_width": 16, "texture_height": 16},
        "bones": [{"name": "body", "pivot": [0, 0, 0], "cubes": cubes}],
    }],
})
