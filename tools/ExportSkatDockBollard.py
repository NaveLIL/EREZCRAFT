"""Build the block model from the bollard scene.

Run with Blender in background mode and pass the scene and JSON destinations
after --. Minecraft block-space uses Y as up, while Blender uses Z.
"""

from pathlib import Path
import json
import sys

import bpy


PARTS = [
    ("Base plate", (3, 0, 3), (13, 2, 13), "cap", {"down": "down"}),
    ("Post", (5, 2, 5), (11, 9, 11), "body", {}),
    ("Head", (3, 8, 4), (13, 11, 12), "cap", {}),
]
FACES = ("north", "south", "west", "east", "up", "down")


def blender_coordinates(p):
    return (p[0], p[2], p[1])


def main(scene_file, model_file):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    materials = {}
    for name, color in (("body", (.40, .45, .46, 1)), ("cap", (.08, .09, .10, 1))):
        material = bpy.data.materials.new(name)
        material.diffuse_color = color
        materials[name] = material

    elements = []
    for name, low, high, texture, cull in PARTS:
        center = [(a + b) / 32 for a, b in zip(low, high)]
        half = [(b - a) / 32 for a, b in zip(low, high)]
        bpy.ops.mesh.primitive_cube_add(size=2, location=blender_coordinates(center))
        obj = bpy.context.object
        obj.name = name
        obj.scale = blender_coordinates(half)
        obj.data.materials.append(materials[texture])
        bpy.context.view_layer.update()

        corners = [blender_coordinates(obj.matrix_world @ vertex.co) for vertex in obj.data.vertices]
        faces = FACES if name != "Post" else FACES[:4]
        elements.append({
            "from": [round(min(point[axis] for point in corners) * 16) for axis in range(3)],
            "to": [round(max(point[axis] for point in corners) * 16) for axis in range(3)],
            "faces": {
                side: {"texture": f"#{texture}", **({"cullface": cull[side]} if side in cull else {})}
                for side in faces
            },
        })

    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(scene_file.resolve()))
    model = {
        "parent": "minecraft:block/block",
        "textures": {
            "body": "minecraft:block/iron_block",
            "cap": "minecraft:block/polished_blackstone",
            "particle": "minecraft:block/iron_block",
        },
        "elements": elements,
    }
    model_file.write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main(*map(Path, sys.argv[sys.argv.index("--") + 1:]))
