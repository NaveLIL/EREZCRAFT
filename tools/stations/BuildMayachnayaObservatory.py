"""Build the guarded, sparse Minecraft datapack for the Mayachnaya observatory."""

import argparse
import json
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


NAMESPACE = "erez_observatory"
DIMENSION = "interstice:islands_v6"
AIR = ("minecraft:air", "minecraft:cave_air")
STONE = "interstice:vaultstone_bricks"
PALESTONE = "interstice:palestone_bricks"
WOOD = "interstice:paleheart_planks"
POST = "interstice:stripped_paleheart_log[axis=y]"
LANTERN = "interstice:bioluminescent_lantern"
COPPER_SLAB = "minecraft:waxed_weathered_cut_copper_slab[type=bottom]"
DYNAMIC_STATES = ("interstice:tide_sprout", "interstice:paleheart_fence")


@dataclass(frozen=True)
class Cell:
    state: str
    before: tuple[str, ...]
    nbt: str = ""


def component(message):
    return json.dumps({"text": message}, ensure_ascii=False, separators=(",", ":"))


def snbt_string(value):
    return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"


def sign(*lines):
    padded = (*lines, *([""] * (4 - len(lines))))
    messages = ",".join(snbt_string(component(line)) for line in padded)
    face = f'{{messages:[{messages}],color:"black",has_glowing_text:1b}}'
    return f'{{is_waxed:1b,front_text:{face},back_text:{face}}}'


def journal():
    pages = [
        "Журнал Маячной\n\nОтсюда наблюдаем за Нижним океаном. Красный отблеск идёт от тяжёлого токсина. Открытый причал оставляем для швартовки.",
        "Приливный пост\n\nПрилив меняет подъёмную силу. Перед выходом осмотри индикатор и светящиеся побеги. Если начинается подъём, задержись под сплошной кровлей.",
        "Полевой маршрут\n\nМорская проба — на нижнем причале. Вторая — на верхней набережной. На НС-01 ведёт М1. До «Якоря» можно дойти на «Скате».",
    ]
    content = ",".join(f'{{raw:{snbt_string(component(page))}}}' for page in pages)
    return ('{Book:{id:"minecraft:written_book",count:1,components:{"minecraft:written_book_content":'
            f'{{title:{{raw:"Журнал Маячной"}},author:"Смотритель Маячной",pages:[{content}],resolved:1b}}'
            '}},Page:0}')


class Observatory:
    def __init__(self):
        self.cells = {}

    def add(self, x, y, z, state, *, before=AIR, nbt=""):
        pos = (x, y, z)
        if pos in self.cells:
            raise ValueError(f"Two blocks at {pos}")
        self.cells[pos] = Cell(state, before, nbt)

    def lower_hall(self):
        # A low workbench faces the south entrance. Leave both sides open for traffic.
        for x, state in ((13, STONE), (14, WOOD), (15, STONE)):
            self.add(x, 38, 204, state)
        self.add(14, 39, 204, "minecraft:lectern[facing=south,has_book=true]", nbt=journal())
        self.add(13, 39, 204, LANTERN)
        self.add(15, 39, 204, "minecraft:spruce_sign[rotation=0]", nbt=sign("Маячная", "Пост прилива", "Журнал на столе"))

        # Two exposed beds show living specimens against the dark glass and copper.
        for z, material in ((203, PALESTONE), (207, STONE)):
            self.add(10, 38, z, material)
            self.add(11, 38, z, "interstice:tide_sprout")
        self.add(9, 38, 205, PALESTONE)
        self.add(9, 39, 205, "minecraft:spruce_sign[rotation=12]", nbt=sign("Живые пробы", "Побеги растут", "в прилив"))

        # The recessed dry bench has a solid overhead shelter and a skylight beside it.
        for z in (203, 207):
            for y in range(38, 41):
                self.add(19, y, z, POST)
        for z in range(203, 208):
            for x in (18, 19, 20):
                self.add(x, 41, z, WOOD if x == 19 else "interstice:paleheart_slab[type=top]")
        for z in (204, 205, 206):
            self.add(19, 38, z, "interstice:paleheart_stairs[facing=east]")
        self.add(19, 40, 205, LANTERN + "[hanging=true]")
        self.add(18, 38, 207, "minecraft:spruce_sign[rotation=4]", nbt=sign("Укрытие", "Под кровлей", "можно переждать", "прилив"))

        # Open display cases let players compare the stones the expedition pays out.
        for x, material in ((13, PALESTONE), (16, STONE)):
            self.add(x, 38, 207, "create:andesite_casing")
            self.add(x, 39, 207, material)
        self.add(14, 38, 207, "minecraft:spruce_sign[rotation=0]", nbt=sign("Образцы", "Светлокамень", "Сводчатый", "камень"))
        self.add(17, 38, 202, "minecraft:spruce_sign[rotation=0]", nbt=sign("М1 и пробы", "К причалу →", "Набережная"))

    def ridge(self):
        deck_rows = {
            188: range(16, 20),
            189: range(14, 21),
            190: range(13, 21),
            191: range(13, 21),
            192: range(13, 19),
            193: range(14, 17),
        }
        deck = {(x, z) for z, xs in deck_rows.items() for x in xs}
        edge = {(x, z) for x, z in deck if any((x + dx, z + dz) not in deck
                for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))} - {(14, 193), (15, 193), (16, 193), (13, 192)}
        columns = {(14, 190), (19, 190), (14, 192), (18, 192)}
        for x, z in sorted(deck):
            self.add(x, 142, z, PALESTONE if (x, z) in edge else WOOD,
                     before=(*AIR, "interstice:abyssal_turf"))
        for x, z in sorted(edge - columns):
            connections = {"east": (x+1, z), "west": (x-1, z), "south": (x, z+1), "north": (x, z-1)}
            state = ",".join(f"{name}={str(other in edge or other in columns).lower()}" for name, other in connections.items())
            self.add(x, 143, z, f"interstice:paleheart_fence[{state}]")
        for x, z in sorted(columns):
            for y in range(143, 146):
                self.add(x, y, z, POST)
        for z in range(190, 193):
            for x in range(14, 20):
                trim = x in (14, 19) or z == 192
                roof = COPPER_SLAB if trim else "interstice:paleheart_slab[type=bottom]"
                self.add(x, 146, z, roof)
        self.add(16, 145, 191, LANTERN + "[hanging=true]")
        for x in (16, 17):
            self.add(x, 143, 189, "interstice:paleheart_stairs[facing=north]")
        self.add(18, 143, 189, "minecraft:lodestone")
        self.add(18, 144, 189, "minecraft:spruce_sign[rotation=0]", nbt=sign("Верхний дозор", "Острова и пролив", "М1 · по лестнице"))
        self.add(15, 143, 191, "minecraft:spruce_sign[rotation=0]", nbt=sign("Верхний дозор", "Смотри на пролив", "М1 · обратно"))


def build(output):
    model = Observatory()
    model.lower_hall()
    model.ridge()
    cells = model.cells
    chunks = sorted({(x // 16, z // 16) for x, _, z in cells})
    survey = [f"execute unless dimension {DIMENSION} run return fail"]
    for x, z in chunks:
        survey += [f"execute unless loaded {x * 16} 142 {z * 16} run return fail"]
    verify = survey.copy()
    placing = [f"execute unless function {NAMESPACE}:survey run return fail"]
    # Leaving matching cells in place protects the journal and live plant growth on a repeat run.
    for (x, y, z), cell in sorted(cells.items(), key=lambda entry: (entry[0][1], entry[0])):
        pos = f"{x} {y} {z}"
        target = cell.state.split("[")[0] if cell.state.startswith(DYNAMIC_STATES) else cell.state
        states = " ".join(f"unless block {pos} {state}" for state in (*cell.before, target))
        survey.append(f"execute {states} run return fail")
        placing.append(f"execute unless block {pos} {target} run setblock {pos} {cell.state}{cell.nbt}")
        verify.append(f"execute unless block {pos} {target} run return fail")
    survey.append("return 1")
    verify.append("return 1")
    placing.append(f"return run function {NAMESPACE}:verify")
    pack = {"pack": {"pack_format": 48, "description": "EREZCRAFT · Mayachnaya observatory"}}
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", ZIP_DEFLATED) as archive:
        archive.writestr(ZipInfo("pack.mcmeta"), json.dumps(pack, ensure_ascii=False), ZIP_DEFLATED)
        for name, commands in (("survey", survey), ("install", placing), ("verify", verify)):
            entry = ZipInfo(f"data/{NAMESPACE}/function/{name}.mcfunction")
            archive.writestr(entry, "\n".join(commands) + "\n", ZIP_DEFLATED)
    material_count = Counter(c.state.split("[")[0] for c in cells.values())
    print(json.dumps({"pack": str(output), "blocks": len(cells), "chunks": chunks, "materials": dict(material_count)}, ensure_ascii=False))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    build(parser.parse_args().output)
