package pro.erez.portmarket;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class PortSitesPlaza {
    static final int MIN_X = -14;
    static final int MAX_X = 14;
    static final int MIN_Z = -10;
    static final int MAX_Z = 12;
    static final int BATCH = 90;
    private final BlockPos origin;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, List<String>> signs = new LinkedHashMap<>();

    PortSitesPlaza(BlockPos origin) {
        this.origin = origin;
        for (int z = MIN_Z; z <= MAX_Z; z++) {
            for (int x = MIN_X; x <= MAX_X; x++) {
                boolean edge = x == MIN_X || x == MAX_X || z == MIN_Z || z == MAX_Z;
                boolean road = Math.abs(x) <= 2 || z >= -1 && z <= 2;
                Block material = edge ? Blocks.DEEPSLATE_TILES : road ? Blocks.STONE_BRICKS : Blocks.POLISHED_ANDESITE;
                put(x, -1, z, material);
            }
        }
        stall(1, Blocks.CYAN_WOOL);
        stall(2, Blocks.ORANGE_WOOL);
        for (int x = -3; x <= 3; x++) {
            put(x, 3, -7, Blocks.DARK_OAK_PLANKS);
            put(x, 4, -7, Blocks.WAXED_COPPER_BLOCK);
        }
        for (int x : new int[]{-3, 3}) {
            for (int y = 0; y <= 2; y++) put(x, y, -7, Blocks.STRIPPED_SPRUCE_LOG);
        }
        sign(-1, 0, -6, "ПОРТОВЫЕ ЗАКАЗЫ", "ПКМ по табличке", "Меню «Сервер»", "или /hub");
        sign(1, 0, -6, "СНАБЖЕНИЕ", "Лавки слева", "и справа", "/warp — каталог");
        for (int z : new int[]{-8, 5, 10}) {
            for (int x : new int[]{-12, 12}) {
                put(x, 0, z, Blocks.STONE_BRICK_WALL);
                put(x, 1, z, Blocks.LANTERN);
            }
        }
        for (int x : new int[]{-3, 3}) {
            for (int y = 0; y < 3; y++) put(x, y, 10, Blocks.STRIPPED_SPRUCE_LOG);
            put(x, 3, 10, Blocks.LANTERN);
        }
        sign(4, 0, 10, "ПОРТОВЫЙ РЫНОК", "Заказы · Лавки", "Прямо по дороге", "/spawn");
    }

    private void stall(int number, Block canopy) {
        int x = stallX(number);
        for (int dx = -3; dx <= 3; dx++) {
            for (int z = -6; z <= -3; z++) {
                put(x + dx, -1, z, Blocks.SPRUCE_PLANKS);
                put(x + dx, 3, z, Math.abs(dx) % 2 == 0 ? canopy : Blocks.WHITE_WOOL);
            }
            if (Math.abs(dx) != 3) put(x + dx, 0, -6, Blocks.STRIPPED_SPRUCE_WOOD);
            put(x + dx, 4, -6, Blocks.SPRUCE_SLAB);
        }
        for (int dx : new int[]{-3, 3}) {
            for (int z : new int[]{-6, -3}) {
                for (int y = 0; y < 3; y++) put(x + dx, y, z, Blocks.STRIPPED_SPRUCE_LOG);
            }
        }
        for (int dx : new int[]{-2, 2}) put(x + dx, 0, -4, Blocks.BARREL);
        for (int dx : new int[]{-2, 2}) put(x + dx, 1, -4, Blocks.LANTERN);
        sign(x - 3, 0, -2, "ЛАВКА №" + number, "Портовый рынок", "Торговый автомат", "под навесом");
    }

    private void put(int x, int y, int z, Block block) {
        blocks.put(origin.offset(x, y, z), block.defaultBlockState());
    }

    private void sign(int x, int y, int z, String first, String second, String third, String fourth) {
        BlockPos pos = origin.offset(x, y, z);
        blocks.put(pos, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 0));
        signs.put(pos, List.of(first, second, third, fourth));
    }

    List<Map.Entry<BlockPos, BlockState>> placements() {
        return List.copyOf(blocks.entrySet());
    }

    boolean writeSigns(ServerLevel level) {
        for (BlockPos pos : signs.keySet()) {
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                    || !(level.getBlockEntity(pos) instanceof SignBlockEntity)) return false;
        }
        for (var entry : signs.entrySet()) {
            var sign = (SignBlockEntity) level.getBlockEntity(entry.getKey());
            var text = sign.getFrontText();
            for (int i = 0; i < entry.getValue().size(); i++) {
                text = text.setMessage(i, Component.literal(entry.getValue().get(i)));
            }
            sign.setText(text, true);
            sign.setWaxed(true);
            level.sendBlockUpdated(entry.getKey(), sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    static int stallX(int number) {
        return number == 1 ? -9 : 9;
    }

    static BlockPos arrival(BlockPos origin) {
        return origin.offset(0, 0, 7);
    }

    static BlockPos stall(BlockPos origin, int number) {
        return origin.offset(stallX(number), 0, -4);
    }

    static BlockPos stallArrival(BlockPos origin, int number) {
        return origin.offset(stallX(number), 0, 1);
    }

    static int stallInterior(BlockPos origin, BlockPos pos) {
        int y = pos.getY() - origin.getY();
        int z = pos.getZ() - origin.getZ();
        if (y < 0 || y > 2 || z < -5 || z > -4) return 0;
        int x = pos.getX() - origin.getX();
        // Keep the built-in side counters and lamps outside the editable floor.
        for (int number = 1; number <= 2; number++) {
            if (Math.abs(x - stallX(number)) <= 1) return number;
        }
        return 0;
    }

    static boolean contains(BlockPos origin, BlockPos pos) {
        int x = pos.getX() - origin.getX(), z = pos.getZ() - origin.getZ(), y = pos.getY() - origin.getY();
        return x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z && y >= -2 && y <= 6;
    }

    static boolean footprint(BlockPos origin, int chunkX, int chunkZ) {
        return chunkX >= (origin.getX() + MIN_X >> 4) && chunkX <= (origin.getX() + MAX_X >> 4)
                && chunkZ >= (origin.getZ() + MIN_Z >> 4) && chunkZ <= (origin.getZ() + MAX_Z >> 4);
    }

    static boolean replaceableFloor(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.STONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
                || state.is(Blocks.GRANITE);
    }
}
