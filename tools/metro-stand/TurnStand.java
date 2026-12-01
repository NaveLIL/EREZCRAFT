package pro.erez.metro;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

final class TurnStand {
    private static final GameProfile BUILDER = new GameProfile(
            UUID.fromString("4fc5079d-9761-4c50-9a3a-17743906d464"), "M2JunctionBuilder");
    static final int HOLD_SECONDS = 20;
    static final int ENTRY_Z = 65;
    static final int EXIT_Z = 54;
    static final int BRANCH_START_Z = 60;
    static final BlockPos ENTRY_SIGNAL = Stand.p(-3, 64, ENTRY_Z);
    static final BlockPos EXIT_SIGNAL = Stand.p(13, 64, EXIT_Z);
    static final BlockPos PLATFORM_EXIT_SIGNAL = Stand.p(13, 64, -9);
    static final MetroTrain.Stop APPROACH = FleetStand.SOUTH.getFirst();
    static final MetroTrain.Stop POCKET = new MetroTrain.Stop(
            Stand.p(-5, 64, 158), Stand.p(0, 64, 158), false, "М2 Оборот");
    static final MetroTrain.Stop OUT = new MetroTrain.Stop(
            Stand.p(15, 64, 5), Stand.p(10, 64, 5), true, "М2 Отправление");
    static final MetroTrain.Stop PARK = FleetStand.NORTH.getLast();

    private TurnStand() {}

    static void build(ServerLevel level) {
        Stand.initializeWorld(level);
        Stand.tracks(level, -146, 60);
        junction(level, Stand.p(0, 64, 90), Stand.p(10, 64, BRANCH_START_Z), 174);
        Stand.platform(level, -12, -3, -5, 54, -3);
        Stand.platform(level, 13, 21, -5, 54, 13);
        Stand.platform(level, 45, 53, -141, -82, 45);
        Stand.stationHall(level, -3, 53);
        Stand.box(level, Blocks.POLISHED_DEEPSLATE, -5, 66, 71, -3, 66, 167);
        for (int z = 75; z < 166; z += 8) {
            Stand.box(level, Blocks.YELLOW_CONCRETE, -3, 66, z, -3, 66, z + 1);
        }
        for (var stop : List.of(APPROACH, POCKET, OUT, PARK)) Stand.stop(level, stop);
        MetroTrain.setDoors(level, POCKET, false);
        signal(level, ENTRY_SIGNAL, Stand.p(0, 64, ENTRY_Z), false);
        signal(level, EXIT_SIGNAL, Stand.p(10, 64, EXIT_Z), true);
        signal(level, PLATFORM_EXIT_SIGNAL, Stand.p(10, 64, -9), true);
        Stand.buildLift(level);
    }

    static void junction(ServerLevel level, BlockPos common, BlockPos branchEnd, int bufferZ) {
        int direction = Integer.signum(bufferZ - branchEnd.getZ());
        int x = common.getX();
        for (int z = branchEnd.getZ() + direction; z != bufferZ + direction; z += direction) {
            Stand.track(level, x, z, TrackShape.ZO);
        }
        Stand.box(level, Blocks.POLISHED_DEEPSLATE, x - 2, 62, branchEnd.getZ(), x + 2, 63, bufferZ);
        buildBranch(level, common, branchEnd);
    }

    static void buildBranch(ServerLevel level, BlockPos common, BlockPos branchEnd) {
        var branch = connect(level, common, branchEnd);
        int samples = branch.getSegmentCount() * 2;
        for (int sample = 0; sample <= samples; sample++) {
            var at = BlockPos.containing(branch.getPosition((double) sample / samples));
            Stand.box(level, Blocks.GRAY_CONCRETE, at.getX() - 2, 62, at.getZ(), at.getX() + 2, 62, at.getZ());
            Stand.box(level, Blocks.ANDESITE, at.getX() - 2, 63, at.getZ(), at.getX() + 2, 63, at.getZ());
        }
    }

    private static BezierConnection connect(ServerLevel level, BlockPos start, BlockPos end) {
        var track = AllBlocks.TRACK.get();
        var startState = level.getBlockState(start);
        var targetState = level.getBlockState(end);
        var builder = FakePlayerFactory.get(level, BUILDER);
        var stack = new ItemStack(track.asItem(), 64);
        var axis = new Vec3(0, 0, Integer.signum(end.getZ() - start.getZ()));
        stack.set(AllDataComponents.TRACK_CONNECTING_FROM, new TrackPlacement.ConnectingFrom(start, axis,
                track.getUpNormal(level, start, startState).normalize(), track.getCurveStart(level, start, startState, axis)));
        builder.moveTo(Vec3.atCenterOf(end).add(0, 1, 0));
        builder.setXRot(0);
        float yaw = axis.z < 0 ? 180 : 0;
        builder.setYRot(yaw);
        builder.setYHeadRot(yaw);
        builder.getInventory().setItem(0, stack);
        builder.getInventory().setItem(1, new ItemStack(track.asItem(), 64));
        TrackPlacement.tryConnect(level, builder, end, targetState, stack, false, true);
        builder.getInventory().clearContent();
        for (int z = Math.min(end.getZ(), start.getZ()); z <= Math.max(end.getZ(), start.getZ()); z++) {
            if (!(level.getBlockEntity(Stand.p(start.getX(), 64, z)) instanceof TrackBlockEntity endpoint)) continue;
            for (var entry : endpoint.getConnections().entrySet()) {
                if (entry.getKey().getX() == end.getX()) return entry.getValue();
            }
        }
        throw new IllegalStateException("Create refused to connect the exit to the shared turnaround");
    }

    static void signal(ServerLevel level, BlockPos post, BlockPos rail, boolean positive) {
        Stand.place(level, post, AllBlocks.TRACK_SIGNAL.getDefaultState());
        var signal = readSignal(level, post);
        var tag = new CompoundTag();
        tag.put("TargetTrack", NbtUtils.writeBlockPos(rail.subtract(post)));
        tag.putBoolean("TargetDirection", positive);
        tag.putBoolean("Ortho", true);
        signal.edgePoint.read(tag, level.registryAccess(), false);
        signal.setChanged();
    }

    static SignalBlockEntity readSignal(ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at) instanceof SignalBlockEntity signal) return signal;
        throw new IllegalStateException("No Create signal at " + at.toShortString());
    }

    static List<FleetStand.Run> assemble(ServerLevel level, ServerPlayer owner) {
        var leader = FleetStand.assemble(level, owner, POCKET, PARK, false, "М2 · 01");
        var follower = FleetStand.assemble(level, owner, APPROACH, OUT, false, "М2 · 02");
        FleetStand.check(leader.train.graph == follower.train.graph, "Approach and exit must be connected in the native railway graph");
        for (var post : List.of(ENTRY_SIGNAL, EXIT_SIGNAL, PLATFORM_EXIT_SIGNAL)) {
            FleetStand.check(readSignal(level, post).getSignal() != null, "Native signal boundary is not attached at " + post);
        }
        MetroTrain.setDoors(level, POCKET, false);
        Stand.lift.pulley().clicked();
        return List.of(leader, follower);
    }

    static void start(ServerLevel level, List<FleetStand.Run> trains) {
        for (var train : trains) FleetStand.seatCrew(level, train);
        trains.getFirst().train.runtime.setSchedule(new Schedule(List.of(FleetStand.entry(POCKET, HOLD_SECONDS),
                FleetStand.entry(OUT), FleetStand.entry(PARK)), false, 0), false);
        trains.getLast().train.runtime.setSchedule(new Schedule(List.of(FleetStand.entry(APPROACH, 3),
                FleetStand.entry(POCKET), FleetStand.entry(OUT)), false, 0), false);
    }
}
