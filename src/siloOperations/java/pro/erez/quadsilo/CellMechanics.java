package pro.erez.quadsilo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display.BlockDisplay;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

/** Native moving displays and solid parked assemblies for one Minecraft cell. */
final class CellMechanics {
    static final int HATCH_Y = 64;
    static final int HATCH_TRAVEL = 10;
    static final int HATCH_STEPS = 60;
    static final int LIFT_UNITS_PER_BLOCK = 4;
    static final int[] LIFT_STOPS = {41, 51, 64};
    private static final int SET_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int NETWORK_INTERVAL = 3;
    private static final String DISPLAY_TAG = "erez_silo_preview_moving";
    private static final String SAVE_NAME = "erez_silo_preview_mechanics";

    private record Part(BlockPos relative, BlockState blockState, UUID display) {}

    private final ServerLevel level;
    private final BlockPos origin;
    private final BlockPos hatchOrigin;
    private final BlockPos liftOrigin;
    private final MotionState state;
    private final List<Part> hatch;
    private final List<Part> lift;
    private boolean hatchBlocked;
    private boolean liftBlocked;
    private boolean installed;

    CellMechanics(ServerLevel level) {
        this(level, null, BlockPos.ZERO);
    }

    CellMechanics(ServerLevel level, String cellId, BlockPos offset) {
        if (offset.getY() != 0) throw new IllegalArgumentException("The module requires the surveyed floor levels");
        this.level = level;
        this.origin = offset.immutable();
        this.hatchOrigin = origin.above(HATCH_Y);
        this.liftOrigin = origin.west(11);
        String namespace = cellId == null ? "" : "/" + cellId;
        String dataKey = cellId == null ? SAVE_NAME : "erez_silo_mechanics_" + cellId;
        this.state = level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(MotionState::new, MotionState::read), dataKey);
        this.hatch = hatchParts(namespace);
        this.lift = liftParts(namespace);
    }

    void install() {
        requireServerThread();
        if (installed) return;
        restore(hatch, hatchOrigin, true, hatchMoving(), hatchOffset());
        restore(lift, liftOrigin, false, liftMoving(), liftProgress());
        if (!state.initialized) {
            state.initialized = true;
            state.setDirty();
        }
        installed = true;
    }

    void tick() {
        requireServerThread();
        if (!installed) throw new IllegalStateException("Install the sealed preview mechanisms before ticking them");
        tickHatch();
        tickLift();
    }

    boolean requestHatch(boolean open) {
        requireServerThread();
        int target = open ? HATCH_STEPS : 0;
        if (!installed || (hatchMoving() && target != state.hatchTarget)) return false;
        if (state.hatchTarget == target) return true;
        if (!hatchSolid() || !sweepClear(hatch, hatchOrigin, true, hatchOffset(), open ? HATCH_TRAVEL : 0)) {
            hatchBlocked = true;
            return false;
        }
        hatchBlocked = false;
        removeParked(hatch, hatchOrigin, true, (int) hatchOffset());
        state.hatchTarget = target;
        state.setDirty();
        show(hatch, hatchOrigin, true, hatchOffset());
        return true;
    }

    boolean requestLift(int floor) {
        requireServerThread();
        if (!installed || floor < 0 || floor >= LIFT_STOPS.length) return false;
        int destination = LIFT_STOPS[floor] * LIFT_UNITS_PER_BLOCK;
        if (liftMoving()) return destination == state.liftTarget;
        if (destination == state.liftTarget) return true;
        if (!liftSolid() || !sweepClear(lift, liftOrigin, false, liftProgress(), LIFT_STOPS[floor])) {
            liftBlocked = true;
            return false;
        }
        liftBlocked = false;
        removeParked(lift, liftOrigin, false, (int) liftProgress());
        state.liftTarget = destination;
        state.setDirty();
        show(lift, liftOrigin, false, liftProgress());
        return true;
    }

    double hatchProgress() { return (double) state.hatchPosition / HATCH_STEPS; }

    double liftProgress() { return (double) state.liftPosition / LIFT_UNITS_PER_BLOCK; }

    boolean hatchMoving() { return state.hatchPosition != state.hatchTarget; }

    boolean liftMoving() { return state.liftPosition != state.liftTarget; }

    boolean hatchBlocked() { return hatchBlocked; }

    boolean liftBlocked() { return liftBlocked; }

    int liftFloor() {
        if (liftMoving()) return -1;
        for (int i = 0; i < LIFT_STOPS.length; i++) {
            if (state.liftPosition == LIFT_STOPS[i] * LIFT_UNITS_PER_BLOCK) return i;
        }
        return -1;
    }

    boolean hatchSolid() { return !hatchMoving() && sameBlocks(hatch, hatchOrigin, true, (int) hatchOffset()); }

    boolean liftSolid() { return !liftMoving() && sameBlocks(lift, liftOrigin, false, (int) liftProgress()); }

    int movingDisplayCount() {
        int total = 0;
        for (var part : hatch) if (level.getEntity(part.display()) instanceof BlockDisplay display && display.isAlive()) total++;
        for (var part : lift) if (level.getEntity(part.display()) instanceof BlockDisplay display && display.isAlive()) total++;
        return total;
    }

    private double hatchOffset() { return hatchProgress() * HATCH_TRAVEL; }

    private void tickHatch() {
        if (!hatchMoving()) return;
        int before = state.hatchPosition;
        int next = before + Integer.signum(state.hatchTarget - before);
        double offset = (double) next * HATCH_TRAVEL / HATCH_STEPS;
        hatchBlocked = !clearPose(hatch, hatchOrigin, true, offset)
                || occupied(new AABB(-4 + offset, HATCH_Y, -4, 5 + offset, HATCH_Y + 2, 5));
        if (hatchBlocked) return;
        state.hatchPosition = next;
        state.setDirty();
        if (!hatchMoving()) park(hatch, hatchOrigin, true, (int) offset);
        else if (next % NETWORK_INTERVAL == 0) show(hatch, hatchOrigin, true, offset);
    }

    private void tickLift() {
        if (!liftMoving()) return;
        int next = state.liftPosition + Integer.signum(state.liftTarget - state.liftPosition);
        double offset = (double) next / LIFT_UNITS_PER_BLOCK;
        liftBlocked = !clearPose(lift, liftOrigin, false, offset)
                || occupied(new AABB(-12, offset, -1, -9, offset + 3, 2));
        if (liftBlocked) return;
        state.liftPosition = next;
        state.setDirty();
        if (!liftMoving()) park(lift, liftOrigin, false, (int) offset);
        else if (next % NETWORK_INTERVAL == 0) show(lift, liftOrigin, false, offset);
    }

    private boolean occupied(AABB volume) {
        return !level.getEntitiesOfClass(ServerPlayer.class, volume.move(origin.getX(), 0, origin.getZ()),
                player -> !player.isSpectator()).isEmpty();
    }

    private void restore(List<Part> parts, BlockPos origin, boolean horizontal, boolean moving, double offset) {
        if (moving) {
            if (!clearPose(parts, origin, horizontal, offset)) {
                throw new IllegalStateException("The saved moving mechanism intersects a block");
            }
            show(parts, origin, horizontal, offset);
            return;
        }
        if (sameBlocks(parts, origin, horizontal, (int) offset)) {
            hide(parts);
        } else {
            park(parts, origin, horizontal, (int) offset);
        }
    }

    private boolean sweepClear(List<Part> parts, BlockPos origin, boolean horizontal, double from, int to) {
        int start = (int) from;
        for (int at = Math.min(start, to); at <= Math.max(start, to); at++) {
            for (Part part : parts) {
                BlockPos pos = at(part, origin, horizontal, at);
                if (!level.hasChunkAt(pos)) return false;
                var block = level.getBlockState(pos);
                if (block.isAir()) continue;
                if (!belongsToParkedAssembly(parts, origin, horizontal, start, pos, block)) return false;
            }
        }
        if (horizontal) return !occupied(new AABB(-4 + Math.min(start, to), HATCH_Y, -4,
                5 + Math.max(start, to), HATCH_Y + 2, 5));
        return !occupied(new AABB(-12, Math.min(start, to), -1, -9, Math.max(start, to) + 3, 2));
    }

    private static boolean belongsToParkedAssembly(List<Part> parts, BlockPos origin, boolean horizontal,
                                                   int offset, BlockPos pos, BlockState state) {
        for (Part part : parts) {
            if (part.blockState() == state && at(part, origin, horizontal, offset).equals(pos)) return true;
        }
        return false;
    }

    private boolean clearPose(List<Part> parts, BlockPos origin, boolean horizontal, double offset) {
        int lower = (int) Math.floor(offset);
        int upper = (int) Math.ceil(offset);
        for (Part part : parts) {
            if (!free(at(part, origin, horizontal, lower)) || upper != lower && !free(at(part, origin, horizontal, upper))) {
                return false;
            }
        }
        return true;
    }

    private boolean free(BlockPos position) {
        return level.hasChunkAt(position) && level.getBlockState(position).isAir();
    }

    private boolean sameBlocks(List<Part> parts, BlockPos origin, boolean horizontal, int offset) {
        for (Part part : parts) {
            BlockPos position = at(part, origin, horizontal, offset);
            if (!level.hasChunkAt(position) || level.getBlockState(position) != part.blockState()) return false;
        }
        return true;
    }

    private void removeParked(List<Part> parts, BlockPos origin, boolean horizontal, int offset) {
        if (!sameBlocks(parts, origin, horizontal, offset)) {
            throw new IllegalStateException("The parked mechanism has been changed");
        }
        for (Part part : parts) level.setBlock(at(part, origin, horizontal, offset), Blocks.AIR.defaultBlockState(), SET_BLOCK_FLAGS);
    }

    private void park(List<Part> parts, BlockPos origin, boolean horizontal, int offset) {
        for (Part part : parts) {
            BlockPos position = at(part, origin, horizontal, offset);
            if (!level.hasChunkAt(position)) throw new IllegalStateException("The landing is not loaded");
            var existing = level.getBlockState(position);
            if (!existing.isAir() && existing != part.blockState()) {
                throw new IllegalStateException("Obstructed mechanism landing at " + position.toShortString());
            }
        }
        for (Part part : parts) level.setBlock(at(part, origin, horizontal, offset), part.blockState(), SET_BLOCK_FLAGS);
        hide(parts);
    }

    private static BlockPos at(Part part, BlockPos origin, boolean horizontal, int offset) {
        BlockPos base = origin.offset(part.relative());
        return horizontal ? base.offset(offset, 0, 0) : base.offset(0, offset, 0);
    }

    private void show(List<Part> parts, BlockPos origin, boolean horizontal, double offset) {
        for (Part part : parts) {
            BlockPos base = origin.offset(part.relative());
            double x = base.getX() + (horizontal ? offset : 0);
            double y = base.getY() + (horizontal ? 0 : offset);
            if (level.getEntity(part.display()) instanceof BlockDisplay display) {
                display.moveTo(x, y, base.getZ(), 0, 0);
            } else {
                BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level);
                if (display == null) throw new IllegalStateException("Cannot create moving block for the preview");
                display.setUUID(part.display());
                display.addTag(DISPLAY_TAG);
                display.moveTo(x, y, base.getZ(), 0, 0);
                display.setNoGravity(true);
                display.setInvulnerable(true);
                CompoundTag data = display.saveWithoutId(new CompoundTag());
                data.put("block_state", NbtUtils.writeBlockState(part.blockState()));
                data.putInt("teleport_duration", NETWORK_INTERVAL);
                data.putFloat("view_range", 1.5F);
                data.putFloat("width", 1.04F);
                data.putFloat("height", 1.2F);
                display.load(data);
                level.addFreshEntity(display);
            }
        }
    }

    private void hide(List<Part> parts) {
        for (Part part : parts) {
            if (level.getEntity(part.display()) instanceof BlockDisplay display && display.getTags().contains(DISPLAY_TAG)) {
                display.discard();
            }
        }
    }

    private void requireServerThread() {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("Preview mechanisms must run on the server thread");
    }

    private static List<Part> hatchParts(String namespace) {
        var iron = block("create:industrial_iron_block");
        var marked = block("hbm:concrete_ext_hazard");
        var ribs = block("hbm:concrete_pillar");
        var plate = block("hbm:concrete_ext_machine");
        List<Part> parts = new ArrayList<>();
        for (int z = -4; z <= 4; z++) {
            for (int x = -4; x <= 4; x++) {
                var state = Math.abs(x) == 4 || Math.abs(z) == 4 ? iron
                        : Math.abs(x) == 3 && Math.abs(z) < 3 ? marked : z % 3 == 0 ? ribs : plate;
                parts.add(part(namespace, "hatch", x, 0, z, state));
            }
        }
        return List.copyOf(parts);
    }

    private static List<Part> liftParts(String namespace) {
        var iron = block("create:industrial_iron_block");
        var marked = block("hbm:concrete_ext_hazard");
        List<Part> parts = new ArrayList<>();
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                parts.add(part(namespace, "lift", x, 0, z, Math.abs(z) == 1 && x == 0 ? marked : iron));
            }
        }
        parts.add(part(namespace, "lift", 0, 1, 0, block("create:railway_casing")));
        parts.add(part(namespace, "lift", 0, 2, 0, Blocks.ORANGE_CONCRETE.defaultBlockState()));
        return List.copyOf(parts);
    }

    private static BlockState block(String id) {
        var key = ResourceLocation.parse(id);
        if (!BuiltInRegistries.BLOCK.containsKey(key)) throw new IllegalStateException("Missing pinned preview block " + id);
        return BuiltInRegistries.BLOCK.get(key).defaultBlockState();
    }

    private static Part part(String namespace, String assembly, int x, int y, int z, BlockState state) {
        String key = "erez.silo.preview" + namespace + "/" + assembly + "/" + x + "/" + y + "/" + z;
        return new Part(new BlockPos(x, y, z), state, UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)));
    }

    private static final class MotionState extends SavedData {
        private boolean initialized;
        private int hatchPosition;
        private int hatchTarget;
        private int liftPosition = LIFT_STOPS[0] * LIFT_UNITS_PER_BLOCK;
        private int liftTarget = liftPosition;

        private static MotionState read(CompoundTag tag, HolderLookup.Provider lookup) {
            var state = new MotionState();
            state.initialized = tag.getBoolean("Initialized");
            state.hatchPosition = tag.getInt("HatchPosition");
            state.hatchTarget = tag.getInt("HatchTarget");
            state.liftPosition = tag.getInt("LiftPosition");
            state.liftTarget = tag.getInt("LiftTarget");
            return state;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
            tag.putBoolean("Initialized", initialized);
            tag.putInt("HatchPosition", hatchPosition);
            tag.putInt("HatchTarget", hatchTarget);
            tag.putInt("LiftPosition", liftPosition);
            tag.putInt("LiftTarget", liftTarget);
            return tag;
        }
    }
}
