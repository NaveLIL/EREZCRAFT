"""Author the first pumping station as a sparse 1.21.1 structure template."""

import gzip
import hashlib
import struct
import sys
from collections import deque
from pathlib import Path

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from build_realm_structures_v5 import DATA_VERSION, compound, compounds, ints, string, tag

DESTINATION = (TOOLS.parent / "src/seaRelay/resources/data/interstice/structure"
               / "sea_relay/first_pump.nbt")
SIZE = (15, 10, 19)
DECK = "polished_deepslate"
FRAME = "deepslate_tiles"
FOOTING = "polished_blackstone_bricks"
STEEL = "smooth_stone"
PANEL = "waxed_weathered_cut_copper"
EDGE = "waxed_oxidized_cut_copper"
SIGNAL = "yellow_terracotta"


class Station:
    def __init__(self):
        self.cells = {}

    def put(self, x, y, z, block, **properties):
        position = (x, y, z)
        assert all(0 <= coordinate < size for coordinate, size in zip(position, SIZE)), position
        self.cells[position] = (f"minecraft:{block}", tuple(sorted(properties.items())))

    def fill(self, start, end, block, **properties):
        x0, y0, z0 = start
        x1, y1, z1 = end
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.put(x, y, z, block, **properties)

    def compressed_template(self):
        states = sorted(set(self.cells.values()))
        palette = []
        for name, properties in states:
            attributes = [tag(8, "Name", string(name))]
            if properties:
                attributes.append(tag(10, "Properties", compound(
                    tag(8, key, string(value)) for key, value in properties)))
            palette.append(compound(attributes))
        indices = {state: index for index, state in enumerate(states)}
        blocks = [compound((tag(9, "pos", ints(position)),
                            tag(3, "state", struct.pack(">i", indices[state]))))
                  for position, state in sorted(self.cells.items())]
        body = compound((tag(3, "DataVersion", struct.pack(">i", DATA_VERSION)),
                         tag(9, "size", ints(SIZE)),
                         tag(9, "palette", compounds(palette)),
                         tag(9, "blocks", compounds(blocks)),
                         tag(9, "entities", compounds([]))))
        return gzip.compress(tag(10, "", body), mtime=0)


def platform(station):
    station.fill((3, 1, 0), (11, 1, 8), DECK)
    station.fill((1, 1, 8), (13, 1, 17), DECK)
    station.fill((2, 1, 18), (12, 1, 18), FRAME)
    for x in (3, 5, 9, 11):
        for z in (0, 4, 8):
            station.put(x, 0, z, FOOTING)
    for x in (1, 13):
        station.fill((x, 0, 9), (x, 0, 17), FOOTING)
        station.fill((x, 1, 8), (x, 1, 17), EDGE)
        for z in (9, 12, 15, 17):
            station.put(x, 2, z, FRAME)
    for z in (0, 3, 6, 7):
        for x in (6, 8):
            station.put(x, 1, z, SIGNAL)
    station.fill((7, 1, 0), (7, 1, 9), STEEL)
    station.fill((4, 1, 2), (4, 1, 8), "waxed_weathered_copper_grate", waterlogged="false")
    station.fill((3, 2, 1), (3, 2, 7), EDGE)
    station.fill((11, 2, 1), (11, 2, 7), EDGE)
    for x in (5, 9):
        station.put(x, 2, 0, FRAME)
        station.put(x, 3, 0, "chain", axis="y", waterlogged="false")


def portcullis(station):
    for x in (5, 9):
        station.fill((x, 2, 4), (x, 4, 4), FOOTING)
        station.put(x, 5, 4, SIGNAL)
        station.put(x, 6, 4, EDGE)
        station.put(x, 2, 5, FRAME)
    station.fill((6, 5, 4), (8, 5, 4), "polished_andesite")
    station.put(7, 6, 4, "lightning_rod", facing="up", powered="false", waterlogged="false")
    station.fill((6, 2, 4), (8, 4, 4), "iron_bars", east="true", west="true",
                 north="false", south="false", waterlogged="false")
    # The grated western walkway remains open during the repair.
    station.fill((10, 2, 4), (10, 3, 4), PANEL)


def pump_house(station):
    for x in (3, 11):
        station.fill((x, 2, 10), (x, 4, 17), PANEL)
        station.fill((x, 5, 10), (x, 5, 17), FRAME)
        for z in (10, 13, 17):
            station.fill((x, 2, z), (x, 4, z), FRAME)
        for low, high in ((11, 12), (14, 16)):
            station.fill((x, 3, low), (x, 4, high), "gray_stained_glass")
        # Low side windows show the pump's moving head as well as the pipework.
        station.fill((x, 2, 14), (x, 2, 15), "gray_stained_glass")
    for x in (4, 5, 9, 10):
        station.fill((x, 2, 10), (x, 4, 10), PANEL)
    station.fill((3, 5, 10), (11, 5, 10), FRAME)
    station.fill((6, 1, 10), (8, 1, 11), STEEL)
    station.fill((4, 2, 17), (10, 5, 17), PANEL)
    station.fill((5, 3, 17), (9, 4, 17), "gray_stained_glass")
    station.fill((3, 6, 11), (11, 6, 17), EDGE)
    station.fill((3, 6, 9), (11, 6, 9), "polished_deepslate_slab", type="bottom", waterlogged="false")
    for x in (3, 4, 6, 7, 8, 10, 11):
        station.put(x, 6, 10, EDGE)
    for x in (5, 9):
        station.put(x, 5, 10, "redstone_lamp", lit="false")
    station.fill((5, 7, 12), (9, 7, 16), PANEL)
    station.fill((6, 8, 12), (8, 8, 14), "waxed_weathered_cut_copper_slab", type="bottom", waterlogged="false")
    station.put(7, 7, 15, "redstone_lamp", lit="false")
    station.fill((10, 7, 16), (10, 9, 16), FRAME)
    station.put(10, 9, 16, "polished_blackstone_wall", east="none", north="none", south="none",
                west="none", up="true", waterlogged="false")
    for x in (4, 10):
        station.put(x, 5, 12, "lantern", hanging="true", waterlogged="false")


def plant(station):
    station.put(7, 2, 12, "lever", face="wall", facing="north", powered="false")
    station.put(7, 2, 13, "waxed_weathered_chiseled_copper")
    station.put(7, 3, 13, PANEL)
    station.put(7, 1, 14, "iron_block")
    station.put(6, 1, 14, SIGNAL)
    station.put(7, 1, 15, "iron_block")
    station.put(7, 2, 16, "waxed_oxidized_chiseled_copper")
    station.put(7, 3, 16, "waxed_weathered_copper_grate", waterlogged="false")
    station.put(7, 4, 16, PANEL)
    for x in (5, 9):
        station.fill((x, 2, 13), (x, 2, 16), "polished_andesite")
        station.put(x, 3, 16, "waxed_oxidized_copper_grate", waterlogged="false")
        station.put(x, 3, 13, PANEL)


def verify(station):
    cells = station.cells
    lamps = ((5, 5, 10), (9, 5, 10), (7, 7, 15))
    assert cells[(7, 2, 12)] == ("minecraft:lever", (("face", "wall"),
                                                     ("facing", "north"), ("powered", "false")))
    for x, y, z in lamps:
        assert cells[(x, y, z)][0] == "minecraft:redstone_lamp"
        assert (x, y + 1, z) not in cells
    assert not any(position in cells for position in ((7, 2, 14), (6, 2, 14), (7, 2, 15)))
    gate = {(x, y, 4) for x in range(6, 9) for y in range(2, 5)}
    assert all(cells[position][0] == "minecraft:iron_bars" for position in gate)

    def can_walk(position):
        x, z = position
        return (x, 1, z) in cells and (x, 2, z) not in cells and (x, 3, z) not in cells

    # Validate continuous deck and two blocks of clearance using the closed-gate layout.
    start = (7, 1)
    queue = deque([start])
    reachable = {start}
    assert can_walk(start)
    while queue:
        x, z = queue.popleft()
        for neighbor in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            if neighbor not in reachable and can_walk(neighbor):
                reachable.add(neighbor)
                queue.append(neighbor)
    assert {(7, 11), (8, 14), (8, 15), (6, 14)} <= reachable
    assert all((7, 1, z) in cells for z in range(12))
    assert all((7, y, z) not in cells or (7, y, z) in gate
               for z in range(12) for y in (2, 3))


def main():
    station = Station()
    platform(station)
    portcullis(station)
    pump_house(station)
    plant(station)
    verify(station)
    template = station.compressed_template()
    DESTINATION.parent.mkdir(parents=True, exist_ok=True)
    DESTINATION.write_bytes(template)
    print(f"{len(station.cells)} blocks, {len(template)} bytes, SHA-256 {hashlib.sha256(template).hexdigest()}")


if __name__ == "__main__":
    main()
