"""Create the Rimacaris atlas, shell icon and original positional clip."""

import argparse
from pathlib import Path
import subprocess

import numpy as np
from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/interstice"


def paint_atlas():
    atlas = Image.new("RGBA", (64, 32))
    brush = ImageDraw.Draw(atlas)
    brush.rectangle((0, 0, 28, 12), fill="#374640")
    brush.rectangle((0, 7, 27, 9), fill="#566f63")
    brush.line((0, 8, 27, 8), fill="#579b83")
    brush.rectangle((5, 1, 26, 5), fill="#52695d")
    brush.rectangle((29, 0, 51, 8), fill="#60786a")
    brush.rectangle((34, 1, 45, 4), fill="#719584")
    brush.line((35, 3, 42, 3), fill="#91a78c")
    for x, y in ((7, 3), (11, 5), (16, 4), (21, 2), (38, 1), (43, 4), (47, 2)):
        brush.point((x, y), fill="#b7ad85")
    brush.rectangle((51, 1, 58, 4), fill="#292d24")
    brush.rectangle((52, 2, 56, 3), fill="#dabc6c")
    brush.rectangle((0, 14, 16, 18), fill="#5e5548")
    brush.line((1, 16, 15, 16), fill="#8c8163")
    brush.rectangle((0, 21, 9, 26), fill="#52675e")
    brush.rectangle((11, 21, 22, 26), fill="#658672")
    brush.line((12, 23, 21, 23), fill="#8ea885")
    brush.rectangle((22, 21, 29, 25), fill="#976f52")
    brush.line((23, 23, 27, 23), fill="#cba57a")
    atlas.save(ASSETS / "textures/entity/rimacaris.png", optimize=True)


def paint_shell():
    icon = Image.new("RGBA", (16, 16))
    brush = ImageDraw.Draw(icon)
    brush.polygon([(2, 8), (3, 5), (6, 3), (11, 3), (14, 6), (14, 9), (11, 12), (8, 13), (3, 11)],
                  fill="#354d43")
    brush.polygon([(3, 7), (6, 4), (10, 4), (13, 6), (12, 9), (8, 11), (4, 10)], fill="#7e9e88")
    brush.line([(4, 7), (6, 5), (10, 5), (12, 6)], fill="#caab81")
    brush.line([(11, 8), (8, 8), (6, 9)], fill="#bad2a9")
    brush.line([(12, 8), (9, 10), (7, 10)], fill="#567d65")
    brush.point((4, 8), fill="#d5c294")
    icon.save(ASSETS / "textures/item/rimacaris_shell.png", optimize=True)


def synthesize_click(ffmpeg):
    rate = 44100
    clip = np.zeros(int(.36 * rate), dtype=np.float32)
    for time, strength, tune in ((.018, .65, 1.0), (.14, .43, .86), (.185, .20, 1.13)):
        t = np.arange(int(.065 * rate)) / rate
        rise = np.minimum(t / .001, 1)
        carrier = .52 * np.sin(np.pi * 2 * 930 * tune * t) + .31 * np.sin(np.pi * 2 * 2420 * tune * t)
        carrier += .17 * np.sin(np.pi * 2 * 3840 * tune * t)
        hit = carrier * rise * np.exp(-t * 125)
        start = round(rate * time)
        clip[start:start + len(hit)] += strength * hit
    target = ASSETS / "sounds/rimacaris/click.ogg"
    target.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run([ffmpeg, "-v", "error", "-y", "-f", "f32le", "-ar", str(rate), "-ac", "1", "-i", "pipe:0",
                    "-c:a", "libvorbis", "-q:a", "5", "-fflags", "+bitexact", "-flags:a", "+bitexact", str(target)],
                   input=clip.tobytes(), check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    arguments = parser.parse_args()
    paint_atlas()
    paint_shell()
    synthesize_click(arguments.ffmpeg)
