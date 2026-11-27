"""Generate the Skat surface finish with Blender's bundled Python.

Run Blender in background with --python on this script. The historical
SK02/04 texture set provides the palette reference for each surface.
"""
import hashlib
import json
from pathlib import Path

import bpy
import numpy as np


ART = Path(__file__).resolve().parents[1]
REPO = ART.parents[3]
ASSETS = REPO / "src/main/resources/assets/interstice"
FINISH = ASSETS / "textures/block/skat"
REFERENCE = ART / "source/textures_SK02"
PROOF = REPO / ".verification/skat-dock/material-finish"
SIZE = 64
COORDINATES = (np.arange(SIZE) + .5) / SIZE
U, V = np.meshgrid(COORDINATES, COORDINATES)
FREQ_U, FREQ_V = np.meshgrid(np.fft.rfftfreq(SIZE) * SIZE, np.fft.fftfreq(SIZE) * SIZE)

# Amounts are RGB steps in the 8-bit albedo. Keep texture contrast separate
# from the modeled seams and let scene lighting supply the larger contrast.
COATINGS = {
    "deck": ("Textured anti-slip paint", 712, (1, 1, 0), (13, 12), 1.6, 1.8),
    "steel": ("Brushed steel", 731, (0, 0, 0), (22, 4), 1.9, 1.1),
    "graphite": ("Powder-coated dark metal", 736, (4, 4, 4), (9, 8), 1.05, .75),
    "ivory": ("Light painted hull panels", 755, (1, 1, 1), (8, 6), 1.7, .90),
    "teal": ("Painted machinery and console", 774, (1, 0, 0), (10, 8), 1.35, .85),
    "copper": ("Brushed copper trim", 793, (0, 0, 0), (24, 4), 2.75, .9),
    "brass": ("Brushed brass fittings", 812, (0, 0, 0), (24, 5), 2.2, .85),
    "rubber": ("Fine grained rubber", 827, (3, 3, 3), (16, 15), .95, 1.3),
}


def periodic_noise(seed, spread_u, spread_v):
    random = np.random.default_rng(seed)
    spectrum = np.fft.rfft2(random.normal(size=(SIZE, SIZE)))
    falloff = np.exp(-.5 * ((FREQ_U / spread_u) ** 2 + (FREQ_V / spread_v) ** 2))
    field = np.fft.irfft2(spectrum * falloff, s=(SIZE, SIZE), axes=(0, 1))
    return (field - field.mean()) / field.std()


def in_palette(base, tone):
    return np.rint(np.clip(base + tone[:, :, None], 0, 255)).astype(np.uint8)


def coating(base, seed, temper, spread, strength, grain):
    wash = periodic_noise(seed, 3.3, 3.1)
    pattern = periodic_noise(seed + 1, *spread)
    fine = periodic_noise(seed + 2, 30, 27)
    return in_palette(base + temper, .82 * wash + strength * pattern + grain * fine)


def marine_wood(base):
    # The original Blender UV runs across the cabin floor on U and along it on V.
    # Full-length staves keep their thin seams at each repeated meter of texture.
    boundaries = [.102, .346, .597, .847]
    board = np.searchsorted(boundaries, U)
    board_tone = np.array([-2, 3.3, -3.8, 1.7, -2])[board]
    seam_distance = np.min([abs(U - x) for x in boundaries], axis=0)
    seam = np.exp(-(seam_distance / .0105) ** 2)
    shoulder = np.exp(-((seam_distance - .0145) / .0095) ** 2)
    long_variation = periodic_noise(893, 4.3, 1.55)
    fiber = periodic_noise(899, 23, 2.8)
    pore = periodic_noise(911, 30, 9)
    drift = .011 * periodic_noise(907, 3.5, 1.6)
    rings = np.sin(2 * np.pi * (U + drift) * 17)
    tone = board_tone - 18 * seam + 2.7 * shoulder + 1.8 * long_variation
    tone += 2.5 * fiber + 1.4 * rings + .60 * pore
    return in_palette(base + (3, 2, 1), tone)


def read_rgb(path):
    image = bpy.data.images.load(str(path), check_existing=False)
    width, height = image.size
    values = np.empty(width * height * 4, dtype=np.float32)
    image.pixels.foreach_get(values)
    bpy.data.images.remove(image)
    return np.rint(values.reshape((height, width, 4))[:, :, :3] * 255).astype(np.uint8)


def write_rgb(path, pixels):
    height, width, _ = pixels.shape
    image = bpy.data.images.new(path.stem, width, height, alpha=True)
    rgba = np.ones((height, width, 4), dtype=np.float32)
    rgba[:, :, :3] = pixels / 255
    image.pixels.foreach_set(rgba.reshape(-1))
    image.filepath_raw = str(path)
    image.file_format = "PNG"
    image.save()
    bpy.data.images.remove(image)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def neighboring_rgb(pixels, axis):
    values = pixels.astype(np.int16)
    return np.max(np.abs(np.diff(values, axis=axis)), axis=2)


def checks(old, new):
    steps_u = neighboring_rgb(new, 1)
    steps_v = neighboring_rgb(new, 0)
    seam_u = abs(new[:, -1, :].astype(np.int16) - new[:, 0, :])
    seam_v = abs(new[-1, :, :].astype(np.int16) - new[0, :, :])
    max_u, max_v = int(seam_u.max()), int(seam_v.max())
    assert max_u <= max(4, np.quantile(steps_u, .98) + 2)
    assert max_v <= max(4, np.quantile(steps_v, .98) + 2)
    assert np.linalg.norm(new.mean(axis=(0, 1)) - old.mean(axis=(0, 1))) < 10
    return {"unique_rgb_before": len(np.unique(old.reshape(-1, 3), axis=0)),
            "unique_rgb_after": len(np.unique(new.reshape(-1, 3), axis=0)),
            "adjacent_difference_p98_u": float(np.quantile(steps_u, .98)),
            "adjacent_difference_p98_v": float(np.quantile(steps_v, .98)),
            "maximum_texture_wrap_difference_u": max_u, "maximum_texture_wrap_difference_v": max_v}


def save_comparison(pairs):
    scale = 2
    tile = SIZE * scale
    padding = 12
    before_after_gap = 6
    row_width = tile * 4 + before_after_gap
    row_height = tile * 2
    width = 2 * row_width + 3 * padding
    height = 5 * row_height + 6 * padding
    page = np.full((height, width, 3), (24, 29, 34), dtype=np.uint8)
    for index, (before, after) in enumerate(pairs):
        column, row = index % 2, (len(pairs) - 1) // 2 - index // 2
        x, y = padding + column * (row_width + padding), padding + row * (row_height + padding)
        before = np.repeat(np.repeat(before, SIZE // before.shape[0], axis=0), SIZE // before.shape[1], axis=1)
        for shift, pixels in ((0, before), (tile * 2 + before_after_gap, after)):
            pixels = np.repeat(np.repeat(pixels, scale, axis=0), scale, axis=1)
            page[y:y + row_height, x + shift:x + shift + tile * 2] = np.tile(pixels, (2, 2, 1))
    write_rgb(PROOF / "skat-surface-before-after.png", page)


def main():
    PROOF.mkdir(parents=True, exist_ok=True)
    comparison = []
    materials = {}
    for name in ("wood", *COATINGS):
        old = REFERENCE / (name + ".png")
        result = FINISH / (name + ".png")
        original = read_rgb(old)
        base = original.mean(axis=(0, 1))
        if name == "wood":
            label, output = "Oil-finished timber with longitudinal staves", marine_wood(base)
        else:
            label, seed, temper, spread, strength, grain = COATINGS[name]
            output = coating(base, seed, temper, spread, strength, grain)
        write_rgb(result, output)
        written = read_rgb(result)
        assert np.array_equal(written, output), name
        materials[name] = {"finish": label, "palette_reference": old.relative_to(REPO).as_posix(),
                           "prior_sha256": digest(old), "sha256": digest(result), **checks(original, output)}
        comparison.append((original, output))
    save_comparison(comparison)
    record = {
        "tile_size": [SIZE, SIZE],
        "license": "CC0-1.0",
        "generator": Path(__file__).relative_to(REPO).as_posix(),
        "palette_provenance": "art/sources/erez-studio/25_skat/source/ASSET_PROVENANCE_SK02.json",
        "comparison_order": list(materials),
        "materials": materials,
    }
    path = ASSETS / "provenance/skat_material_finish.json"
    path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(record))


if __name__ == "__main__":
    main()
