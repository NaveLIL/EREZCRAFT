"""Replace the pre-1.21 AE2 sprites in the EREZCRAFT dark resource pack."""

import argparse
import hashlib
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


AE2 = "assets/ae2/"
TEXTURES = AE2 + "textures/"
PALETTE = AE2 + "screens/common/palette.json"
DARKENED_SHA512 = (
    "a9f66c018df80e98fdee0ceeda0efb83bbff31417c01660d30ce35d12d9b26181d"
    "3fa7d123f4cca2a3acfa44c36ecaaea94805909c86c73f9d42fe4fc5bdfe85"
)
REQUIRED = {
    PALETTE,
    TEXTURES + "guis/terminal.png",
    TEXTURES + "guis/states.png",
    TEXTURES + "gui/sprites/vertical_buttons_bg.png",
}
CREDITS = """EREZCRAFT dark theme for Applied Energistics 2 19.2.18

Default Dark Mode by nebuIr, CC BY-NC-SA 4.0.
https://modrinth.com/resourcepack/default-dark-mode

AE2 Darkened 1.21.1-1.0.0 by Floppos, CC BY-NC-SA 4.0,
based on AE2 Dark Mode by Ridanisaurus.
https://modrinth.com/resourcepack/ae2-darkened
https://modrinth.com/resourcepack/ae2-dark-mode

EREZCRAFT removed the legacy AE2 texture overrides and selected the
AE2 GUI assets that match the installed version. Other mod assets in
Default Dark Mode and the selected AE2 Darkened assets are unmodified.
https://creativecommons.org/licenses/by-nc-sa/4.0/
"""


def compatible_overrides(vanilla, darkened):
    overrides = {}
    for name in sorted(set(vanilla.namelist()) & set(darkened.namelist())):
        if name == PALETTE or name.startswith((TEXTURES + "gui/", TEXTURES + "guis/")):
            if name.endswith((".png", ".png.mcmeta", ".json")):
                data = darkened.read(name)
                if name.endswith(".png") and data[16:24] != vanilla.read(name)[16:24]:
                    raise ValueError(f"AE2 texture dimensions differ for {name}")
                overrides[name] = data
    if missing := REQUIRED - overrides.keys():
        raise ValueError(f"Missing required AE2 overrides: {sorted(missing)}")
    return overrides


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("default_dark_mode", type=Path)
    parser.add_argument("ae2_darkened", type=Path)
    parser.add_argument("ae2_jar", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()

    if hashlib.sha512(args.ae2_darkened.read_bytes()).hexdigest() != DARKENED_SHA512:
        raise ValueError("Expected the pinned AE2 Darkened 1.21.1-1.0.0 archive")

    with (
        ZipFile(args.default_dark_mode) as base,
        ZipFile(args.ae2_darkened) as darkened,
        ZipFile(args.ae2_jar) as vanilla,
    ):
        overrides = compatible_overrides(vanilla, darkened)
        with ZipFile(args.output, "x", ZIP_DEFLATED) as output:
            for entry in base.infolist():
                if not entry.filename.startswith((TEXTURES, AE2 + "screens/")):
                    output.writestr(entry, base.read(entry))
            for name, data in overrides.items():
                output.writestr(darkened.getinfo(name), data)
            output.writestr("EREZCRAFT-AE2-CREDITS.txt", CREDITS)


if __name__ == "__main__":
    main()
