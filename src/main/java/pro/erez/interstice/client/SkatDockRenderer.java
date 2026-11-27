package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.SkatDock;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatShips;

@EventBusSubscriber(modid = Interstice.ID, value = Dist.CLIENT)
public final class SkatDockRenderer {
    private static final Map<BlockPos, Deployment> ACTIVE = new HashMap<>();
    private static final RenderType METAL = RenderType.entityCutoutNoCull(
        ResourceLocation.withDefaultNamespace("textures/block/iron_block.png"));
    private static final RenderType LINE = RenderType.entityCutoutNoCull(
        ResourceLocation.withDefaultNamespace("textures/entity/lead_knot.png"));
    private static final int STEEL = 0x768b94;
    private static final int TREAD = 0x56636a;
    private static final int MARK = 0xddaa54;

    public static void observe(SkatHelmEntity helm) {
        var at = helm.getBlockPos();
        var deployment = ACTIVE.get(at);
        if (deployment == null || deployment.helm != helm) {
            if (helm.dock.bollard() == null && !helm.dock.ladder()) return;
            deployment = new Deployment(helm);
            ACTIVE.put(at, deployment);
        }
        deployment.animate();
        if (helm.dock.bollard() == null && deployment.ladder == 0 && deployment.previousLadder == 0
            && deployment.gangway == 0 && deployment.previousGangway == 0) ACTIVE.remove(at);
    }

    private static final class Deployment {
        private final SkatHelmEntity helm;
        private BlockPos shore;
        private float ladder, previousLadder, gangway, previousGangway;

        private Deployment(SkatHelmEntity helm) { this.helm = helm; }

        private void animate() {
            previousLadder = ladder;
            previousGangway = gangway;
            ladder = net.minecraft.util.Mth.approach(ladder, helm.dock.ladder() ? 1 : 0, 1f / 8);
            var landing = helm.dock.landing();
            if (landing != null) shore = landing;
            gangway = net.minecraft.util.Mth.approach(gangway, landing == null ? 0 : 1, 1f / 9);
        }
    }
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ACTIVE.clear(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ACTIVE.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        ACTIVE.values().removeIf(d -> d.helm.isRemoved() || d.helm.getLevel() != mc.level);
        if (ACTIVE.isEmpty()) return;

        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var source = mc.renderBuffers().bufferSource();
        float dt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean drewMetal = false;
        boolean drewLine = false;
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (var deployment : ACTIVE.values()) {
            var helm = deployment.helm;
            if (!(Sable.HELPER.getContaining(helm) instanceof ClientSubLevel body) || body.isRemoved()) continue;
            var origin = helm.origin();
            var transform = body.renderPose(dt);
            var cleat = toWorld(transform, origin, SkatDock.CLEAT);
            if (cleat.distanceToSqr(camera) > 96 * 96) continue;
            var lightAt = BlockPos.containing(cleat);
            int light = LightTexture.pack(mc.level.getBrightness(LightLayer.BLOCK, lightAt),
                mc.level.getBrightness(LightLayer.SKY, lightAt));
            float ladderProgress = net.minecraft.util.Mth.lerp(dt, deployment.previousLadder, deployment.ladder);
            if (ladderProgress > .04) {
                var top = toWorld(transform, origin, SkatDock.LADDER_TOP);
                ladder(source.getBuffer(METAL), pose.last(), top,
                    top.lerp(toWorld(transform, origin, SkatDock.LADDER_BOTTOM), ladderProgress), light);
                var hinge = toWorld(transform, origin, SkatDock.HINGE);
                var width = horizontalSide(top.subtract(hinge)).scale(.38);
                beam(source.getBuffer(METAL), pose.last(), hinge.add(width), top.add(width), .036, STEEL, light);
                beam(source.getBuffer(METAL), pose.last(), hinge.subtract(width), top.subtract(width), .036, STEEL, light);
                drewMetal = true;
            }
            var bollard = helm.dock.bollard();
            if (bollard != null && mc.level.hasChunkAt(bollard) && mc.level.getBlockState(bollard).is(SkatShips.BOLLARD.get())) {
                var tie = SkatDock.eye(bollard);
                if (tie.distanceToSqr(cleat) < 100) {
                    var support = toWorld(transform, origin, SkatDock.CLEAT.add(0, -.20, 0));
                    var width = toWorld(transform, origin, SkatDock.CLEAT.add(.16, 0, 0)).subtract(cleat);
                    beam(source.getBuffer(METAL), pose.last(), support, cleat, .056, STEEL, light);
                    beam(source.getBuffer(METAL), pose.last(), cleat.subtract(width), cleat.add(width), .045, STEEL, light);
                    drewMetal = true;
                    rope(source.getBuffer(LINE), pose.last(), cleat, tie, light);
                    drewLine = true;
                }
            }
            float gangwayProgress = net.minecraft.util.Mth.lerp(dt, deployment.previousGangway, deployment.gangway);
            if (deployment.shore != null && gangwayProgress > .04) {
                var hinge = toWorld(transform, origin, SkatDock.HINGE);
                var shore = SkatDock.shore(deployment.shore).add(0, -.07, 0);
                var axis = shore.subtract(hinge);
                double swing = Math.toRadians(64 * (1 - gangwayProgress));
                double flatter = Math.cos(swing);
                var end = hinge.add(axis.x * flatter, axis.y * flatter + axis.horizontalDistance() * Math.sin(swing),
                    axis.z * flatter);
                gangway(source.getBuffer(METAL), pose.last(), hinge, end, light);
                drewMetal = true;
            }
        }
        pose.popPose();
        if (drewMetal) source.endBatch(METAL);
        if (drewLine) source.endBatch(LINE);
    }

    private static Vec3 toWorld(dev.ryanhcode.sable.companion.math.Pose3dc pose, BlockPos origin, Vec3 local) {
        var p = pose.transformPosition(new Vector3d(origin.getX() + local.x, origin.getY() + local.y, origin.getZ() + local.z));
        return new Vec3(p.x, p.y, p.z);
    }

    private static void ladder(VertexConsumer v, PoseStack.Pose pose, Vec3 top, Vec3 bottom, int light) {
        var axis = bottom.subtract(top);
        var side = horizontalSide(axis).scale(.38);
        double count = Math.ceil(axis.length() / .32);
        for (int i = 1; i < count; i++) {
            var center = top.lerp(bottom, i / count);
            beam(v, pose, center.subtract(side), center.add(side), .026, i == 1 ? MARK : STEEL, light);
        }
        beam(v, pose, top.add(side), bottom.add(side), .036, STEEL, light);
        beam(v, pose, top.subtract(side), bottom.subtract(side), .036, STEEL, light);
    }

    private static void gangway(VertexConsumer v, PoseStack.Pose pose, Vec3 start, Vec3 finish, int light) {
        var axis = finish.subtract(start);
        if (axis.lengthSqr() < .25 || axis.lengthSqr() > 49) return;
        var side = horizontalSide(axis).scale(.52);
        var down = new Vec3(0, -.085, 0);
        var a = start.subtract(side);
        var b = start.add(side);
        var c = finish.add(side);
        var d = finish.subtract(side);
        quad(v, pose, a, b, c, d, TREAD, light);
        quad(v, pose, a.add(down), d.add(down), c.add(down), b.add(down), STEEL, light);
        quad(v, pose, a, d, d.add(down), a.add(down), STEEL, light);
        quad(v, pose, b, b.add(down), c.add(down), c, STEEL, light);
        int count = Math.max(4, (int)Math.ceil(axis.length() / .32));
        for (int i = 0; i <= count; i++) {
            var middle = start.lerp(finish, (double)i / count);
            beam(v, pose, middle.subtract(side), middle.add(side), .014, i == 0 || i == count ? MARK : STEEL, light);
        }
        for (int sign : new int[]{-1, 1}) {
            Vec3 lowStart = start.add(side.scale(sign));
            Vec3 lowFinish = finish.add(side.scale(sign));
            Vec3 high = new Vec3(0, .87, 0);
            beam(v, pose, lowStart.add(high), lowFinish.add(high), .027, STEEL, light);
            for (int i = 0; i <= 3; i++) {
                Vec3 base = lowStart.lerp(lowFinish, i / 3.0);
                beam(v, pose, base, base.add(high), .027, STEEL, light);
            }
        }
    }

    private static void rope(VertexConsumer v, PoseStack.Pose pose, Vec3 from, Vec3 to, int light) {
        Vec3 axis = to.subtract(from);
        Vec3 side = horizontalSide(axis).scale(.028);
        Vec3 cross = axis.normalize().cross(side).normalize().scale(.028);
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0;
            double b = (i + 1) / 16.0;
            var start = from.lerp(to, a).add(0, -.74 * a * (1 - a), 0);
            var finish = from.lerp(to, b).add(0, -.74 * b * (1 - b), 0);
            ribbon(v, pose, start, finish, side, 0xc8b08a, light);
            ribbon(v, pose, start, finish, cross, 0xc8b08a, light);
        }
    }

    private static Vec3 horizontalSide(Vec3 axis) {
        var side = new Vec3(axis.z, 0, -axis.x);
        return side.lengthSqr() < .001 ? new Vec3(1, 0, 0) : side.normalize();
    }

    private static void beam(VertexConsumer v, PoseStack.Pose pose, Vec3 from, Vec3 to, double width, int color, int light) {
        Vec3 axis = to.subtract(from);
        Vec3 side = horizontalSide(axis).scale(width);
        Vec3 cross = axis.normalize().cross(side).normalize().scale(width);
        for (int s : new int[]{-1, 1}) {
            Vec3 offset = cross.scale(s);
            ribbon(v, pose, from.add(offset), to.add(offset), side, color, light);
            offset = side.scale(s);
            ribbon(v, pose, from.add(offset), to.add(offset), cross, color, light);
        }
    }

    private static void ribbon(VertexConsumer v, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 half, int color, int light) {
        quad(v, pose, from.subtract(half), from.add(half), to.add(half), to.subtract(half), color, light);
    }

    private static void quad(VertexConsumer v, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int light) {
        var normal = b.subtract(a).cross(d.subtract(a)).normalize();
        point(v, pose, a, 0, 0, normal, color, light);
        point(v, pose, b, 1, 0, normal, color, light);
        point(v, pose, c, 1, 1, normal, color, light);
        point(v, pose, d, 0, 1, normal, color, light);
    }

    private static void point(VertexConsumer v, PoseStack.Pose pose, Vec3 p, float u, float w, Vec3 normal, int color, int light) {
        v.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color | 0xff000000)
            .setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
    }

    private SkatDockRenderer() {}
}
