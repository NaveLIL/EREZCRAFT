"""Paint veloraja markings and synthesize its original underwater call."""

import argparse
from pathlib import Path
import subprocess

import numpy as np
from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/interstice"


def texture():
    image = Image.new("RGBA", (128, 128), "#263d48")
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, 67, 30), fill="#2c3947")
    draw.rectangle((0, 23, 66, 27), fill="#405563")
    draw.rectangle((20, 0, 46, 19), fill="#354b59")
    draw.line((23, 2, 31, 10, 28, 16), fill="#537a7c", width=2)
    draw.line((40, 3, 34, 9, 37, 16), fill="#527779", width=2)
    draw.rectangle((0, 31, 24, 39), fill="#465460")
    draw.rectangle((49, 6, 59, 11), fill="#263841")
    draw.rectangle((50, 8, 57, 10), fill="#778e86")
    draw.rectangle((52, 8, 54, 10), fill="#b2b286")
    for u, v, width, height in ((0, 42, 57, 19), (62, 42, 49, 17), (64, 68, 44, 11), (96, 87, 17, 8)):
        draw.rectangle((u, v, u + width, v + height), fill="#334751")
        draw.line((u + 3, v + 2, u + width * 2 // 3, v + height // 2), fill="#597479", width=2)
        draw.line((u + 8, v + height - 2, u + width - 3, v + height - 2), fill="#78918c")
        for i in range(4, width - 4, 4):
            draw.point((u + i, v + 4 + i % 3), fill="#91a59d")
    draw.rectangle((0, 80, 31, 94), fill="#283d4b")
    draw.rectangle((34, 96, 72, 114), fill="#314550")
    draw.line((36, 112, 69, 112), fill="#547379")
    image.save(ASSETS / "textures/entity/veloraja.png", optimize=True)


def call(ffmpeg):
    rate = 44100
    t = np.arange(round(rate * 2.65)) / rate
    phase = 2 * np.pi * (101 * t - 4.8 * t ** 2 + .65 * np.sin(t * 2.5))
    attack = np.clip(t / .23, 0, 1) ** 2
    release = np.clip((2.6 - t) / 1.5, 0, 1) ** 1.3
    tone = .48 * np.sin(phase) + .25 * np.sin(2.04 * phase) + .11 * np.sin(3.02 * phase)
    beating = .74 + .21 * np.cos(t * 2 * np.pi * 3.4)
    value = (.74 * tone * attack * release * beating).astype("<f4")
    target = ASSETS / "sounds/veloraja/call.ogg"
    target.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run([ffmpeg, "-v", "error", "-y", "-f", "f32le", "-ar", str(rate), "-ac", "1", "-i", "pipe:0",
                    "-c:a", "libvorbis", "-q:a", "5", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(target)],
                   input=value.tobytes(), check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    args = parser.parse_args()
    texture()
    call(args.ffmpeg)
