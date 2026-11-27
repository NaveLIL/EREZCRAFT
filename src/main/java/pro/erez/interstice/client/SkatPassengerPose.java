package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.player.RemotePlayer;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatSeatEntity;

/** Supplies the ship's missing body tilt while leaving vanilla player animation in charge of yaw. */
public final class SkatPassengerPose {
    private static final Map<ClientSubLevel, PlotCheck> SKAT_PLOTS = new WeakHashMap<>();

    private record PlotCheck(long tick, boolean skat) {}

    public static void apply(RemotePlayer player, PoseStack stack, float partialTick) {
        if (player.isSleeping() || player.isFallFlying() || player.isVisuallySwimming()) return;
        // Sable already rotates entities whose own position is stored in the plot.
        if (Sable.HELPER.getContaining(player) != null) return;

        var vehicle = player.getVehicle();
        if (vehicle instanceof SkatSeatEntity seat) {
            if (seat.ship() instanceof ClientSubLevel body && !body.isRemoved()) tilt(stack, body, partialTick);
        } else if (vehicle == null && Sable.HELPER.getTrackingSubLevel(player) instanceof ClientSubLevel body
                && !body.isRemoved() && isSkat(body)) {
            tilt(stack, body, partialTick);
        }
    }

    private static boolean isSkat(ClientSubLevel body) {
        long tick = body.getLevel().getGameTime();
        PlotCheck check = SKAT_PLOTS.get(body);
        if (check != null && check.tick() == tick) return check.skat();

        boolean found = false;
        for (var chunk : body.getPlot().getLoadedChunks()) {
            for (var blockEntity : chunk.getChunk().getBlockEntities().values()) {
                if (blockEntity instanceof SkatHelmEntity helm && !helm.isRemoved()) {
                    found = true;
                    break;
                }
            }
            if (found) break;
        }
        SKAT_PLOTS.put(body, new PlotCheck(tick, found));
        return found;
    }

    private static void tilt(PoseStack stack, ClientSubLevel body, float partialTick) {
        var orientation = body.renderPose(partialTick).orientation();
        if (orientation.isFinite()) stack.mulPose(bodyTilt(orientation));
    }

    static Quaternionf bodyTilt(Quaterniondc orientation) {
        var heading = orientation.transform(0.0, 0.0, -1.0, new Vector3d());
        double counterYaw;
        if (heading.x * heading.x + heading.z * heading.z > 1.0e-8) {
            counterYaw = Math.atan2(heading.x, -heading.z);
        } else {
            // The side axis still has a horizontal projection when the bow points straight up or down.
            orientation.transform(1.0, 0.0, 0.0, heading);
            counterYaw = Math.atan2(heading.z, heading.x);
        }
        return new Quaternionf(orientation).rotateY((float) counterYaw);
    }

    private SkatPassengerPose() {}
}
