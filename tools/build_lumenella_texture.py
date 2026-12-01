"""Paint the original 64×32 atlas for the Lumenella model cubes."""

from pathlib import Path
from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[1]
texture = Image.new("RGBA", (64, 32))
paint = ImageDraw.Draw(texture)

# Separate the sides, crown, belly and the smaller cubes in the baked UV layout.
paint.rectangle((0, 0, 27, 15), fill="#142633")
paint.rectangle((0, 10, 8, 14), fill="#385461")
paint.rectangle((13, 10, 22, 14), fill="#3b6063")
paint.rectangle((6, 1, 19, 7), fill="#254454")
paint.line((1, 12, 8, 12), fill="#87a98b")
paint.line((14, 12, 22, 12), fill="#87a98b")
for x in (2, 4, 6, 15, 17, 19):
    paint.point((x, 11), fill="#5b8d86")
paint.rectangle((0, 16, 11, 22), fill="#4b6870")
paint.rectangle((0, 23, 11, 30), fill="#2e5963")
paint.rectangle((15, 20, 31, 28), fill="#407f7d")
paint.line((16, 24, 31, 24), fill="#acd7a5")
paint.rectangle((28, 0, 38, 9), fill="#37606c")
paint.rectangle((38, 13, 48, 22), fill="#3a6e75")
paint.line((39, 17, 47, 17), fill="#83b59d")

# Reserved UV pixels for the emissive layer only.
paint.rectangle((48, 0, 58, 5), fill="#84dfa9")
paint.line((49, 1, 57, 1), fill="#e2f7b7")

# Small glow seen at the interface between Lower Sea toxin and air.
paint.ellipse((55, 22, 63, 30), fill="#265752")
paint.ellipse((56, 23, 62, 29), fill="#4ba884")
paint.ellipse((57, 24, 61, 28), fill="#a9e5a7")
paint.rectangle((58, 25, 60, 27), fill="#ecffd1")
destination = ROOT / "src/main/resources/assets/interstice/textures/entity/lumenella.png"
destination.parent.mkdir(parents=True, exist_ok=True)
texture.save(destination, optimize=True)
