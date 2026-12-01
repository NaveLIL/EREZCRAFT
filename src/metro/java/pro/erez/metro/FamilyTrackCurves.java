package pro.erez.metro;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Commissions the two native 45-degree transitions in the family metro. */
final class FamilyTrackCurves {
    private static final GameProfile BUILDER = new GameProfile(
            UUID.fromString("f5f714bc-2130-4cd1-a082-da4e9679647c"), "ErezMetroCurve");
    private static final List<BlockPos> STRAIGHT_TO_DIAGONAL = List.of(
            new BlockPos(0, 0, -9), new BlockPos(0, 0, -10), new BlockPos(0, 0, -11),
            new BlockPos(1, 0, -12), new BlockPos(1, 0, -13), new BlockPos(2, 0, -14));
    private static final List<BlockPos> DIAGONAL_TO_STRAIGHT = List.of(
            new BlockPos(6, 0, -6), new BlockPos(7, 0, -7), new BlockPos(7, 0, -8),
            new BlockPos(8, 0, -9), new BlockPos(8, 0, -10), new BlockPos(8, 0, -11));

    private FamilyTrackCurves() {}

    /** The supplied straight anchors flank a turn with offset (+8, 0, -20). */
    static void join(ServerLevel level, BlockPos start, BlockPos end) {
        int side = Integer.signum(end.getX() - start.getX());
        if (side == 0 || !start.offset(side * 8, 0, -20).equals(end)) {
            throw new IllegalArgumentException("Unexpected family metro turn offset: " + start.toShortString()
                    + " to " + end.toShortString());
        }
        BlockState source = requireTrack(level, start);
        BlockState target = requireTrack(level, end);
        TrackShape firstShape = source.getValue(TrackBlock.SHAPE);
        TrackShape lastShape = target.getValue(TrackBlock.SHAPE);
        TrackShape diagonal = side > 0 ? TrackShape.ND : source.setValue(TrackBlock.SHAPE, TrackShape.ND)
                .mirror(Mirror.FRONT_BACK).getValue(TrackBlock.SHAPE);
        boolean straightFirst = firstShape == TrackShape.ZO && lastShape == diagonal;
        if (source.getBlock() != target.getBlock()
                || !straightFirst && (firstShape != diagonal || lastShape != TrackShape.ZO)) {
            throw new IllegalStateException("Family metro turn needs matching ZO and ND tracks at "
                    + start.toShortString() + " and " + end.toShortString());
        }

        BlockPos first = straightFirst ? start.north(8) : start.offset(side * 5, 0, -5);
        BlockPos last = straightFirst ? end.offset(-side * 5, 0, 5) : end.south(8);
        if (!level.hasChunkAt(first) || !level.hasChunkAt(last)) {
            throw new IllegalStateException("Family metro turn connections are outside loaded chunks");
        }
        if (paired(level, first, last, firstShape, lastShape)) return;

        for (int i = 0; i <= (straightFirst ? 8 : 5); i++) {
            checkStraightCell(level, start.offset(straightFirst ? 0 : side * i, 0, -i), source);
        }
        for (int i = 0; i <= (straightFirst ? 5 : 8); i++) {
            checkStraightCell(level, end.offset(straightFirst ? -side * i : 0, 0, i), target);
        }
        for (BlockPos offset : straightFirst ? STRAIGHT_TO_DIAGONAL : DIAGONAL_TO_STRAIGHT) {
            BlockPos at = start.offset(side * offset.getX(), offset.getY(), offset.getZ());
            checkAvailable(level, at);
            if (!level.isEmptyBlock(at)) {
                throw new IllegalStateException("Occupied family metro curve cell " + at.toShortString());
            }
        }

        var track = (TrackBlock) source.getBlock();
        var builder = FakePlayerFactory.get(level, BUILDER);
        var inventory = builder.getInventory();
        ItemStack previousFirst = inventory.getItem(0);
        ItemStack previousSecond = inventory.getItem(1);
        Vec3 previousPosition = builder.position();
        float previousYaw = builder.getYRot();
        float previousPitch = builder.getXRot();
        float previousHeadYaw = builder.getYHeadRot();
        float yaw = straightFirst ? -side * 135 : 180;
        Vec3 axis = new Vec3(straightFirst ? 0 : side, 0, -1);
        var stack = new ItemStack(track.asItem(), 64);
        stack.set(AllDataComponents.TRACK_CONNECTING_FROM, new TrackPlacement.ConnectingFrom(start, axis,
                track.getUpNormal(level, start, source).normalize(), track.getCurveStart(level, start, source, axis)));
        try {
            builder.moveTo(Vec3.atCenterOf(end).add(0, 1, 0));
            builder.setXRot(0);
            builder.setYRot(yaw);
            builder.setYHeadRot(yaw);
            inventory.setItem(0, stack);
            inventory.setItem(1, new ItemStack(track.asItem(), 64));
            TrackPlacement.tryConnect(level, builder, end, target, stack, false, false);
        } finally {
            inventory.setItem(0, previousFirst);
            inventory.setItem(1, previousSecond);
            builder.moveTo(previousPosition);
            builder.setYRot(previousYaw);
            builder.setXRot(previousPitch);
            builder.setYHeadRot(previousHeadYaw);
        }
        if (!paired(level, first, last, firstShape, lastShape)) {
            throw new IllegalStateException("Create did not install the paired family metro turn at "
                    + first.toShortString() + " and " + last.toShortString());
        }
    }

    private static BlockState requireTrack(ServerLevel level, BlockPos at) {
        if (level.hasChunkAt(at)) {
            BlockState state = level.getBlockState(at);
            if (state.getBlock() instanceof TrackBlock) return state;
        }
        throw new IllegalStateException("Missing loaded family metro track at " + at.toShortString());
    }

    private static void checkStraightCell(ServerLevel level, BlockPos at, BlockState expected) {
        checkAvailable(level, at);
        BlockState state = level.getBlockState(at);
        if (!state.isAir() && (state != expected || level.getBlockEntity(at) != null)) {
            throw new IllegalStateException("Occupied family metro turn cell " + at.toShortString());
        }
    }

    private static void checkAvailable(ServerLevel level, BlockPos at) {
        if (!level.hasChunkAt(at) || level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at)) {
            throw new IllegalStateException("Unavailable family metro turn cell " + at.toShortString());
        }
    }

    private static boolean paired(ServerLevel level, BlockPos first, BlockPos last, TrackShape firstShape,
                                  TrackShape lastShape) {
        if (!(level.getBlockEntity(first) instanceof TrackBlockEntity firstTrack)
                || !(level.getBlockEntity(last) instanceof TrackBlockEntity lastTrack)) return false;
        if (firstTrack.getBlockState().getValue(TrackBlock.SHAPE) != firstShape
                || lastTrack.getBlockState().getValue(TrackBlock.SHAPE) != lastShape
                || firstTrack.getConnections().size() != 1 || lastTrack.getConnections().size() != 1) return false;

        BezierConnection forward = firstTrack.getConnections().get(last);
        BezierConnection reverse = lastTrack.getConnections().get(first);
        return forward != null && reverse != null && forward.isPrimary() && !reverse.isPrimary()
                && forward.getMaterial() == reverse.getMaterial() && reverse.equalsSansMaterial(forward.secondary());
    }
}
