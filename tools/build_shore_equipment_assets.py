"""Paint the new shore equipment and build both orientations of its phase lantern."""

import json
from pathlib import Path

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/interstice"
PHASES = {
    "calm": ("#164345", "#30796d", "#68bc9b", "#d9ffe0"),
    "warning": ("#63301b", "#a55a2d", "#e49c49", "#ffe3a0"),
    "surge": ("#45254f", "#79517b", "#c384c2", "#ffe1ff"),
    "ebb": ("#1c374e", "#325f84", "#79accc", "#ddf8ff"),
}
ALL_FACES = ("up", "down", "north", "south", "west", "east")


def save_json(path, data):
    out = ASSETS / path
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def save_image(path, image):
    out = ASSETS / path
    out.parent.mkdir(parents=True, exist_ok=True)
    image.save(out, optimize=True)


def frame_texture():
    texture = Image.new("RGBA", (16, 16), "#3a2e2a")
    brush = ImageDraw.Draw(texture)
    brush.rectangle((1, 1, 14, 14), fill="#815439")
    brush.line((1, 1, 14, 1), fill="#bf8b57")
    brush.line((1, 14, 14, 14), fill="#573a31")
    brush.line((2, 11, 14, 11), fill="#684938")
    for x, y in ((2, 3), (13, 3), (3, 13), (12, 13)):
        brush.point((x, y), "#dfb785")
    save_image("textures/block/tidal_lantern/frame.png", texture)


def glass_texture(phase, colors):
    base, dark, middle, highlight = colors
    texture = Image.new("RGBA", (16, 16), base)
    brush = ImageDraw.Draw(texture)
    brush.rectangle((1, 1, 14, 14), fill=dark)
    brush.line((2, 3, 2, 12, 12, 12), fill=middle)
    brush.polygon([(8, 2), (11, 6), (11, 9), (8, 13), (5, 10), (4, 7)], fill=middle)
    brush.polygon([(8, 4), (9, 8), (7, 11), (6, 8)], fill=highlight)
    brush.point((12, 5), middle)
    brush.point((3, 10), highlight)
    save_image(f"textures/block/tidal_lantern/{phase}.png", texture)


def element(start, end, texture, lit=False):
    face = {"uv": [0, 0, 16, 16], "texture": f"#{texture}"}
    if lit:
        face["neoforge_data"] = {"block_light": 15, "sky_light": 0, "ambient_occlusion": False}
    return {"from": start, "to": end, "faces": {side: face for side in ALL_FACES}}


def body(hanging):
    height = 2 if hanging else 0
    parts = [
        element([5, height, 5], [11, height + 1.2, 11], "frame"),
        element([5.6, height + 1.2, 5.6], [10.4, height + 6.85, 10.4], "optic", lit=True),
        element([5, height + 6.7, 5], [11, height + 7.9, 11], "frame"),
        element([5.7, height + 7.9, 5.7], [10.3, height + 8.6, 10.3], "frame"),
    ]
    for x in (5.15, 10.05):
        for z in (5.15, 10.05):
            parts.append(element([x, height + 1.1, z], [x + .8, height + 6.8, z + .8], "frame"))
    parts.extend([
        element([6.6, height + 8.6, 7.5], [7.2, height + 10.4, 8.5], "frame"),
        element([8.8, height + 8.6, 7.5], [9.4, height + 10.4, 8.5], "frame"),
        element([7.2, height + 9.8, 7.5], [8.8, height + 10.4, 8.5], "frame"),
    ])
    if hanging:
        parts.extend([
            element([7.6, 12.4, 7.15], [8.4, 15.8, 7.75], "frame"),
            element([7.6, 12.4, 8.25], [8.4, 15.8, 8.85], "frame"),
            element([7.6, 15.2, 7.75], [8.4, 15.8, 8.25], "frame"),
        ])
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "interstice:block/tidal_lantern/frame",
                         "frame": "interstice:block/tidal_lantern/frame"}, "elements": parts}


def icons():
    scale = Image.new("RGBA", (16, 16))
    brush = ImageDraw.Draw(scale)
    brush.polygon([(2, 8), (6, 5), (10, 3), (14, 4), (14, 8), (10, 12), (5, 13)],
                  fill="#153d3e")
    brush.polygon([(3, 8), (6, 6), (10, 4), (13, 5), (12, 8), (9, 11), (6, 12)],
                  fill="#3c8b75")
    brush.line([(4, 8), (7, 7), (9, 5), (12, 5)], fill="#a0e7b0")
    brush.line([(6, 11), (9, 9), (11, 7)], fill="#6cca92")
    brush.point((10, 5), "#e7f8b6")
    save_image("textures/item/lumenella_scale.png", scale)
    lining = Image.new("RGBA", (16, 16))
    brush = ImageDraw.Draw(lining)
    brush.polygon([(2, 9), (5, 4), (8, 3), (13, 4), (14, 8), (11, 12), (6, 13), (2, 12)], fill="#392927")
    brush.polygon([(3, 9), (6, 5), (12, 5), (13, 8), (10, 11), (5, 12), (3, 11)], fill="#94613c")
    brush.polygon([(5, 8), (7, 5), (11, 5), (12, 8), (9, 10), (5, 10)], fill="#63826b")
    for point in ((4, 9), (6, 11), (9, 10), (12, 7)):
        brush.point(point, "#d2b17c")
    brush.line((7, 6, 10, 6), fill="#9cbd90")
    save_image("textures/item/rimacaris_boot_lining.png", lining)
    for name in ("lumenella_scale", "rimacaris_boot_lining"):
        save_json(f"models/item/{name}.json",
                  {"parent": "minecraft:item/generated", "textures": {"layer0": f"interstice:item/{name}"}})


if __name__ == "__main__":
    frame_texture()
    variants = {}
    for hanging in (False, True):
        name = "hanging" if hanging else "standing"
        save_json(f"models/block/tidal_lantern/{name}.json", body(hanging))
        for phase, colors in PHASES.items():
            if not hanging:
                glass_texture(phase, colors)
            model = f"block/tidal_lantern/{name}_{phase}"
            save_json(f"models/{model}.json", {"parent": f"interstice:block/tidal_lantern/{name}",
                                               "textures": {"optic": f"interstice:block/tidal_lantern/{phase}"}})
            variants[f"hanging={str(hanging).lower()},phase={phase}"] = {"model": f"interstice:{model}"}
    save_json("blockstates/tidal_lantern.json", {"variants": variants})
    save_json("models/item/tidal_lantern.json", {"parent": "interstice:block/tidal_lantern/standing_calm"})
    icons()
