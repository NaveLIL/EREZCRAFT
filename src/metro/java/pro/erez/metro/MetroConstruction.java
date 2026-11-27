package pro.erez.metro;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Seals the shell before replacing the sea inside and updates the graph only after the bore is dry. */
final class MetroConstruction {
    private static final int SCAN_PER_TICK = 1800;
    private static final int PLACE_PER_TICK = 280;
    private static final int SEAL_UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Cell(BlockPos at, BlockState state, boolean track) {}

    private final ServerLevel level;
    private final MetroData data;
    private final String version;
    private final List<Cell> cells;
    private final Map<BlockPos, List<String>> signs;
    private final BiPredicate<BlockPos, BlockState> available;
    private boolean surveying;
    private int surveyCursor;
    private String problem;

    MetroConstruction(ServerLevel level, MetroData data, String version, Map<BlockPos, BlockState> blocks,
                      Map<BlockPos, BlockState> tracks, Map<BlockPos, List<String>> signs,
                      BiPredicate<BlockPos, BlockState> available) {
        this.level = level;
        this.data = data;
        this.version = version;
        this.signs = signs;
        this.available = available;
        List<Cell> layout = new ArrayList<>(blocks.size() + tracks.size());
        // A cell may be marked as clear in the bore before a track is inserted there.
        blocks.forEach((pos, state) -> {
            if (tracks.containsKey(pos) && !state.isAir()) {
                throw new IllegalArgumentException("Track intersects the metro structure at " + pos.toShortString());
            }
            if (!tracks.containsKey(pos)) layout.add(new Cell(pos, state, false));
        });
        tracks.forEach((pos, state) -> layout.add(new Cell(pos, state, true)));
        layout.sort(Comparator.comparingInt(MetroConstruction::phase)
                .thenComparingInt(cell -> cell.at.getY())
                .thenComparingInt(cell -> cell.at.getZ())
                .thenComparingInt(cell -> cell.at.getX()));
        cells = List.copyOf(layout);
    }

    private static int phase(Cell cell) {
        if (cell.track) return 2;
        return cell.state.isAir() ? 1 : 0;
    }

    void queue() {
        if (data.started() || surveying) throw new IllegalStateException("The surveyed metro build is already reserved");
        problem = null;
        surveyCursor = 0;
        surveying = true;
    }

    void tick() {
        if (surveying) {
            survey();
        } else if (data.started() && !data.built()) {
            if (!version.equals(data.planVersion())) {
                problem = "The saved plan does not match this build";
                return;
            }
            place();
        }
    }

    String state() {
        if (problem != null) return problem;
        if (surveying) return "survey " + surveyCursor + "/" + cells.size();
        if (data.built()) return "complete";
        return data.started() ? "build " + data.cursor() + "/" + cells.size() : "none";
    }

    private void survey() {
        problem = null;
        int end = Math.min(surveyCursor + SCAN_PER_TICK, cells.size());
        while (surveyCursor < end) {
            Cell cell = cells.get(surveyCursor);
            if (!checkLoaded(cell.at)) return;
            if (level.getBlockEntity(cell.at) != null || !available.test(cell.at, level.getBlockState(cell.at))) {
                problem = "Blocked planned cell " + cell.at.toShortString();
                surveying = false;
                return;
            }
            surveyCursor++;
        }
        if (surveyCursor == cells.size()) {
            data.reserve(version);
            surveying = false;
        }
    }

    private void place() {
        problem = null;
        int cursor = data.cursor();
        int end = Math.min(cursor + PLACE_PER_TICK, cells.size());
        while (cursor < end) {
            Cell cell = cells.get(cursor);
            if (!checkLoaded(cell.at) || !apply(cell)) break;
            cursor++;
        }
        data.advance(cursor);
        if (cursor != cells.size()) return;

        for (var entry : signs.entrySet()) {
            if (!checkLoaded(entry.getKey())) return;
            if (!(level.getBlockEntity(entry.getKey()) instanceof SignBlockEntity sign)) {
                problem = "Missing sign at " + entry.getKey().toShortString();
                return;
            }
            var text = sign.getFrontText();
            for (int i = 0; i < entry.getValue().size(); i++) {
                text = text.setMessage(i, Component.literal(entry.getValue().get(i)));
            }
            sign.setText(text, true);
            sign.setWaxed(true);
            level.sendBlockUpdated(entry.getKey(), sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
        }
        data.finish();
    }

    private boolean apply(Cell cell) {
        BlockState current = level.getBlockState(cell.at);
        if (current == cell.state || cell.state.isAir() && current.isAir()) return true;
        if (level.getBlockEntity(cell.at) != null || !available.test(cell.at, current)) {
            problem = "Changed planned cell " + cell.at.toShortString();
            return false;
        }
        int flags = cell.track ? Block.UPDATE_ALL : SEAL_UPDATE;
        if (!level.setBlock(cell.at, cell.state, flags)) {
            problem = "Could not place metro cell " + cell.at.toShortString();
            return false;
        }
        return true;
    }

    private boolean checkLoaded(BlockPos at) {
        if (level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at)) {
            problem = "Outside the build area at " + at.toShortString();
            surveying = false;
            return false;
        }
        if (!level.hasChunkAt(at)) {
            problem = "Waiting for chunk at " + at.toShortString();
            return false;
        }
        return true;
    }
}
