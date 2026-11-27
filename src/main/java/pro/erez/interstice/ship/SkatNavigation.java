package pro.erez.interstice.ship;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;
import pro.erez.interstice.vehicle.VehicleAccess;

/** The right bridge seat sets the route. Both bridge seats receive world-space telemetry. */
public final class SkatNavigation {
    static final int UPDATE_TICKS = 5;
    public static final int UNKNOWN = -1;
    public static final int ARRIVAL_RADIUS = 4;
    public static final int WORLD_LIMIT = 29_999_984;

    record Waypoint(ResourceLocation dimension, int x, int z) {
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("Dimension", dimension.toString());
            tag.putInt("X", x);
            tag.putInt("Z", z);
            return tag;
        }

        static Waypoint load(CompoundTag tag) {
            if (!tag.contains("Dimension", Tag.TAG_STRING) || !tag.contains("X", Tag.TAG_INT) || !tag.contains("Z", Tag.TAG_INT)) return null;
            var dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (dimension == null || dimension.getPath().isEmpty()) return null;
            int x = tag.getInt("X"), z = tag.getInt("Z");
            return validCoordinates(x, z) ? new Waypoint(dimension, x, z) : null;
        }
    }

    public static boolean validCoordinates(int x, int z) {
        return x >= -WORLD_LIMIT && x < WORLD_LIMIT && z >= -WORLD_LIMIT && z < WORLD_LIMIT;
    }

    static int bearing(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || x * x + z * z < 1e-8) return UNKNOWN;
        return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(x, -z))), 360);
    }

    static boolean open(ServerPlayer player, SkatHelmEntity helm) {
        if (!(player.getVehicle() instanceof SkatSeatEntity seat) || !usable(player, helm)
                || !seat.navigates(helm)) return false;
        var body = seat.ship();
        if (body == null || body.isRemoved()) return false;
        send(player, seat, body, helm, true, true);
        return true;
    }

    static void receive(ServerPlayer player, SkatNavigationNetwork.Action packet) {
        if (!(player.getVehicle() instanceof SkatSeatEntity seat) || seat.getId() != packet.seat()) return;
        var body = seat.ship();
        if (body == null || body.isRemoved()) return;
        var helm = seat.bridgeHelm(body);
        if (!usable(player, helm) || !seat.navigates(helm) || !seat.acceptNavigationAction()) return;

        var level = player.serverLevel();
        switch (packet.action()) {
            case SkatNavigationNetwork.OPEN -> send(player, seat, body, helm, true, true);
            case SkatNavigationNetwork.MARK -> {
                if (!validCoordinates(packet.x(), packet.z())
                        || !level.getWorldBorder().isWithinBounds(new BlockPos(packet.x(), 0, packet.z()))) {
                    player.displayClientMessage(Component.translatable("interstice.skat.nav.invalid_waypoint"), false);
                    return;
                }
                helm.setWaypoint(new Waypoint(level.dimension().location(), packet.x(), packet.z()));
            }
            case SkatNavigationNetwork.CLEAR -> helm.setWaypoint(null);
            case SkatNavigationNetwork.SEARCHLIGHT_ON -> helm.setLighting(player, SkatLighting.HEADLIGHTS, true);
            case SkatNavigationNetwork.SEARCHLIGHT_OFF -> helm.setLighting(player, SkatLighting.HEADLIGHTS, false);
            default -> { }
        }
    }

    static void tick(ServerPlayer player, SkatSeatEntity seat, SubLevel body) {
        var helm = seat.bridgeHelm(body);
        if (usable(player, helm)) send(player, seat, body, helm, seat.navigates(helm), false);
    }

    private static boolean usable(ServerPlayer player, SkatHelmEntity helm) {
        return helm != null && !helm.isRemoved() && player.level() == helm.getLevel()
                && player.connection.hasChannel(SkatNavigationNetwork.Status.TYPE) && VehicleAccess.allowed(player, helm);
    }

    private static void send(ServerPlayer player, SkatSeatEntity seat, SubLevel body, SkatHelmEntity helm,
                             boolean navigator, boolean open) {
        var pose = body.logicalPose();
        var ahead = pose.transformNormal(new Vector3d(0, 0, -1));
        int heading = bearing(ahead.x, ahead.z);
        var waypoint = helm.waypoint();
        boolean marked = waypoint != null && waypoint.dimension().equals(player.serverLevel().dimension().location());
        int x = 0, z = 0, bearing = UNKNOWN, distance = UNKNOWN;
        var origin = helm.origin();
        if (marked) {
            x = waypoint.x();
            z = waypoint.z();
            var center = pose.transformPosition(new Vector3d(origin.getX() + .5, origin.getY() + 2.5, origin.getZ() + .5));
            double dx = x + .5 - center.x, dz = z + .5 - center.z;
            distance = (int) Math.ceil(Math.hypot(dx, dz));
            bearing = bearing(dx, dz);
        }

        int leftFuel = navigator ? fuel(helm, origin.offset(-3, 6, 9)) : UNKNOWN;
        int rightFuel = navigator ? fuel(helm, origin.offset(3, 6, 9)) : UNKNOWN;
        boolean searchlight = navigator && (helm.lighting() & SkatLighting.HEADLIGHTS) != 0;
        PacketDistributor.sendToPlayer(player, new SkatNavigationNetwork.Status(seat.getId(), navigator, open,
                heading, marked, x, z, bearing, distance, leftFuel, rightFuel, searchlight));
    }

    private static int fuel(SkatHelmEntity helm, BlockPos pos) {
        var level = helm.getLevel();
        return level != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof SkatEngineEntity engine
                ? engine.fuelTicks() : UNKNOWN;
    }

    private SkatNavigation() { }
}
