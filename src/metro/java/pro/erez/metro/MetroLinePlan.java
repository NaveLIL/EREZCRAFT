package pro.erez.metro;

import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class MetroLinePlan {
    static final String VERSION = "m1-v6-1";
    static final MetroArchitecture.Plan ARCHITECTURE = new MetroArchitecture.Plan(16, 23, 52, 206, 98, 168);
    static final BlockPos VESTIBULE = new BlockPos(11, 138, 47);
    static final BlockPos PIER_ENTRANCE = new BlockPos(22, 36, 226);
    static final Map<MetroData.Stop, MetroTrain.Stop> STOPS = Map.of(
            MetroData.Stop.NS01, new MetroTrain.Stop(ARCHITECTURE.station(ARCHITECTURE.north()),
                    ARCHITECTURE.rail(ARCHITECTURE.north()), true, "М1 · НС-01"),
            MetroData.Stop.COAST, new MetroTrain.Stop(ARCHITECTURE.station(ARCHITECTURE.south()),
                    ARCHITECTURE.rail(ARCHITECTURE.south()), false, "М1 · Маячная"));
    static final Map<BlockPos, MetroData.Stop> CONTROLS = Map.of(
            ARCHITECTURE.call(ARCHITECTURE.north()), MetroData.Stop.NS01,
            ARCHITECTURE.call(ARCHITECTURE.south()), MetroData.Stop.COAST);
    private static final Set<String> SHORE_ROCK = Set.of(
            "interstice:riftstone", "interstice:weathered_vaultstone", "interstice:abyssal_turf",
            "interstice:glow_bloom", "interstice:hanging_glow_bloom", "interstice:ash_spire", "interstice:clingweed",
            "interstice:riftsilver_seam", "interstice:umbral_coal_ore", "modern_industrialization:tin_ore",
            "minecraft:copper_ore", "minecraft:iron_ore", "create:zinc_ore");

    private MetroLinePlan() {}

    static Map<BlockPos, BlockState> blocks() {
        return Layout.BLOCKS;
    }

    static Map<BlockPos, BlockState> tracks() {
        return Layout.TRACKS;
    }

    static MetroConstruction construction(ServerLevel level, MetroData data) {
        return new MetroConstruction(level, data, VERSION, blocks(), tracks(),
                MetroArchitecture.signs(ARCHITECTURE), MetroLinePlan::approvedTerrain);
    }

    static boolean approvedTerrain(BlockPos at, BlockState state) {
        if (state.isAir()) return true;
        String current = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (current.equals("interstice:heavy_toxin")) return true;
        if (at.getZ() == 48 && at.getX() >= 10 && at.getX() <= 12
                && at.getY() >= 138 && at.getY() <= 140) return state.is(Blocks.POLISHED_DEEPSLATE);
        return Math.abs(at.getX() - 15) <= 3 && Math.abs(at.getZ() - 198) <= 3
                && at.getY() >= 120 && at.getY() <= 141 && SHORE_ROCK.contains(current);
    }

    private static Block create(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", path));
    }

    private static final class Layout {
        static final Map<BlockPos, BlockState> BLOCKS = blocks();
        static final Map<BlockPos, BlockState> TRACKS = tracks();

        private static Map<BlockPos, BlockState> blocks() {
            var blocks = new LinkedHashMap<>(MetroArchitecture.layout(ARCHITECTURE));
            var station = create("track_station").defaultBlockState();
            for (var stop : STOPS.values()) blocks.put(stop.station(), station);
            return Map.copyOf(blocks);
        }

        private static Map<BlockPos, BlockState> tracks() {
            var result = new LinkedHashMap<BlockPos, BlockState>();
            var track = create("track").defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO);
            for (int z = ARCHITECTURE.firstTrack(); z <= ARCHITECTURE.lastTrack(); z++) {
                result.put(ARCHITECTURE.rail(z), track);
            }
            return Map.copyOf(result);
        }
    }
}
