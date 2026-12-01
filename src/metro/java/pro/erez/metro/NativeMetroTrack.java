package pro.erez.metro;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Shared geometry for surveying and installing flat and graded Create metro curves. */
final class NativeMetroTrack {
    record Curve(BlockPos first, BlockPos second, Vec3 firstAxis, Vec3 secondAxis) {
        Curve {
            if (first.equals(second) || firstAxis.y != 0 || secondAxis.y != 0
                    || firstAxis.lengthSqr() < 1 || secondAxis.lengthSqr() < 1) {
                throw new IllegalArgumentException("Invalid metro curve between " + first + " and " + second);
            }
        }

        BezierConnection connection() {
            var track = AllBlocks.TRACK.get();
            var start = track.getCurveStart(null, first, straight(firstAxis), firstAxis);
            var end = track.getCurveStart(null, second, straight(secondAxis), secondAxis);
            var up = new Vec3(0, 1, 0);
            return new BezierConnection(Couple.create(first, second), Couple.create(start, end),
                    Couple.create(firstAxis.normalize(), secondAxis.normalize()), Couple.create(up, up),
                    true, false, TrackMaterial.ANDESITE);
        }

        void place(ServerLevel level) {
            var forward = connection();
            var reverse = forward.secondary();
            var start = anchor(level, first, firstAxis);
            var end = anchor(level, second, secondAxis);
            validate(start, forward);
            validate(end, reverse);
            start.addConnection(forward);
            end.addConnection(reverse);
            start.setChanged();
            end.setChanged();
        }
    }

    private NativeMetroTrack() {}

    static BlockState straight(Vec3 axis) {
        TrackShape shape;
        if (axis.x == 0) shape = TrackShape.ZO;
        else if (axis.z == 0) shape = TrackShape.XO;
        else shape = axis.x * axis.z > 0 ? TrackShape.PD : TrackShape.ND;
        return AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, shape);
    }

    private static TrackBlockEntity anchor(ServerLevel level, BlockPos position, Vec3 axis) {
        var state = level.getBlockState(position);
        if (!level.hasChunkAt(position) || !AllBlocks.TRACK.has(state)
                || state.getValue(TrackBlock.SHAPE) != straight(axis).getValue(TrackBlock.SHAPE)) {
            throw new IllegalStateException("Wrong metro anchor at " + position.toShortString());
        }
        if (!state.getValue(TrackBlock.HAS_BE)) {
            level.setBlock(position, state.setValue(TrackBlock.HAS_BE, true), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(position) instanceof TrackBlockEntity anchor) return anchor;
        throw new IllegalStateException("Missing native metro anchor at " + position.toShortString());
    }

    private static void validate(TrackBlockEntity anchor, BezierConnection next) {
        var existing = anchor.getConnections().get(next.getKey());
        if (existing != null && (!existing.equalsSansMaterial(next) || existing.getMaterial() != next.getMaterial())) {
            throw new IllegalStateException("Unrelated curve at " + anchor.getBlockPos().toShortString());
        }
    }
}
