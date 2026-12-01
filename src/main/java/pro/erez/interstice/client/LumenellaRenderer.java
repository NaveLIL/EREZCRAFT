package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.fauna.LowerSeaFauna;
import pro.erez.interstice.fauna.LumenellaSchool;

@EventBusSubscriber(modid = Interstice.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LumenellaRenderer extends EntityRenderer<LumenellaSchool> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Interstice.ID, "textures/entity/lumenella.png");
    private static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "lumenella"), "main");
    private static final float[][] FORMATION = {{0, .55F, -.72F}, {-.65F, .35F, -.02F}, {.74F, .44F, .05F},
            {-.43F, .48F, .71F}, {.48F, .29F, .77F}};
    private static final double LIGHT_RANGE = 28;

    private final ModelPart body;
    private final ModelPart tail;
    private final ModelPart lights;

    LumenellaRenderer(EntityRendererProvider.Context context) {
        super(context);
        var root = context.bakeLayer(LAYER);
        body = root.getChild("body");
        tail = body.getChild("tail");
        lights = root.getChild("lights");
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, LumenellaRenderer::model);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LowerSeaFauna.LUMENELLA.get(), LumenellaRenderer::new);
    }

    private static LayerDefinition model() {
        var mesh = new MeshDefinition();
        var body = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-1.75F, -2.25F, -5.8F, 3.5F, 4.5F, 10)
                .texOffs(0, 16).addBox(-1.3F, -1.7F, -7.6F, 2.6F, 3.4F, 1.8F)
                .texOffs(29, 0).addBox(-.25F, -4.4F, -2.4F, .5F, 2.15F, 4.4F), PartPose.ZERO);
        body.addOrReplaceChild("tail", CubeListBuilder.create()
                .texOffs(0, 23).addBox(-.6F, -.85F, 0, 1.2F, 1.7F, 3.6F)
                .texOffs(16, 21).addBox(-.22F, -3.15F, 2.4F, .44F, 2.4F, 3.5F)
                .texOffs(24, 21).addBox(-.22F, .7F, 2.4F, .44F, 2.4F, 3.1F), PartPose.offset(0, 0, 4.15F));
        body.addOrReplaceChild("left_fin", CubeListBuilder.create().texOffs(38, 14)
                .addBox(-2.1F, 0, 0, 2.1F, .3F, 3.1F), PartPose.offsetAndRotation(-1.45F, .7F, -2.3F, 0, -.17F, -.4F));
        body.addOrReplaceChild("right_fin", CubeListBuilder.create().texOffs(38, 14)
                .addBox(0, 0, 0, 2.1F, .3F, 3.1F), PartPose.offsetAndRotation(1.45F, .7F, -2.3F, 0, .17F, .4F));
        mesh.getRoot().addOrReplaceChild("lights", CubeListBuilder.create().texOffs(49, 0)
                .addBox(-1.82F, -.92F, -5, .12F, .5F, 1)
                .addBox(1.70F, -.92F, -5, .12F, .5F, 1)
                .addBox(-1.82F, -.1F, -.35F, .12F, .36F, 2.7F)
                .addBox(1.70F, -.1F, -.35F, .12F, .36F, 2.7F), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void render(LumenellaSchool school, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = school.tickCount + partial;
        Vec3 center = new Vec3(Mth.lerp(partial, school.xOld, school.getX()),
                Mth.lerp(partial, school.yOld, school.getY()), Mth.lerp(partial, school.zOld, school.getZ()));
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var world = school.level();
        boolean scatter = camera.distanceToSqr(center) < LIGHT_RANGE * LIGHT_RANGE
                && world.getFluidState(BlockPos.containing(camera)).getFluidType() != Interstice.HEAVY_TYPE.get();
        // The luminous stripe softly lights the body in otherwise completely unlit toxin.
        int bodyLight = LightTexture.pack(Math.max(7, LightTexture.block(light)), LightTexture.sky(light));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        for (int i = 0; i < FORMATION.length; i++) {
            float[] slot = FORMATION[i];
            float phase = time * (school.isInSurge() ? .27F : .20F) + 1.65F * i;
            float scale = .83F + .065F * (i % 4);
            pose.pushPose();
            pose.translate(slot[0] + .12F * Mth.sin(phase * .52F), slot[1] + .06F * Mth.sin(phase), slot[2]);
            pose.mulPose(Axis.YP.rotationDegrees(10 * Mth.sin(phase * .7F)));
            pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial, school.xRotO, school.getXRot())));
            pose.scale(scale, -scale, scale);
            tail.yRot = .43F * Mth.sin(phase);
            body.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), bodyLight, OverlayTexture.NO_OVERLAY);
            lights.render(pose, buffers.getBuffer(RenderType.eyes(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.popPose();
        if (scatter) {
            drawScatteredLights(school, yaw, time, pose, buffers, center, camera);
        }
        super.render(school, yaw, partial, pose, buffers, light);
    }

    /** Light reaches the opaque toxin boundary along an unobstructed sightline. */
    private void drawScatteredLights(LumenellaSchool school, float yaw, float time, PoseStack pose,
                                     MultiBufferSource buffers, Vec3 center, Vec3 camera) {
        var world = school.level();
        for (int i = 0; i < FORMATION.length; i++) {
            float[] slot = FORMATION[i];
            float phase = time * .20F + 1.65F * i;
            Vec3 fish = center.add(new Vec3(slot[0] + .12 * Mth.sin(phase * .52F),
                    slot[1] + .06 * Mth.sin(phase), slot[2]).yRot((180 - yaw) * Mth.DEG_TO_RAD));
            Vec3[] entry = new Vec3[1];
            boolean clear = BlockGetter.traverseBlocks(camera, fish, world, (level, pos) -> {
                if (!level.hasChunkAt(pos)) return false;
                var block = level.getBlockState(pos);
                if (block.getFluidState().getFluidType() == Interstice.HEAVY_TYPE.get()) {
                    if (entry[0] == null) {
                        var hit = Shapes.block().clip(camera, fish, pos);
                        if (hit != null) entry[0] = hit.getLocation();
                    }
                    return null;
                }
                return LowerSeaFauna.blocksSight(level, pos, block, camera, fish) ? false : null;
            }, ignored -> true);
            if (!clear || entry[0] == null) continue;
            double throughToxin = entry[0].distanceTo(fish);
            float transmission = (float) Math.exp(-throughToxin * .07);
            float pulse = .86F + .14F * Mth.sin(phase);
            float radius = (.061F + .016F * pulse) * (.65F + .35F * transmission);
            if (school.isInSurge()) radius *= 1.14F;
            Vec3 spot = entry[0].lerp(camera, Math.min(.4, .12 / entry[0].distanceTo(camera))).subtract(center);
            pose.pushPose();
            pose.translate(spot.x, spot.y, spot.z);
            pose.mulPose(entityRenderDispatcher.cameraOrientation());
            var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            int tint = (int) (255 * pulse * (.68F + .32F * transmission));
            lightVertex(vertices, pose.last(), -radius, -radius, 55F / 64, 31F / 32, tint);
            lightVertex(vertices, pose.last(), radius, -radius, 1, 31F / 32, tint);
            lightVertex(vertices, pose.last(), radius, radius, 1, 22F / 32, tint);
            lightVertex(vertices, pose.last(), -radius, radius, 55F / 64, 22F / 32, tint);
            pose.popPose();
        }
    }

    private static void lightVertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float u, float v, int tint) {
        vertices.addVertex(pose, x, y, 0).setColor(tint, tint, tint, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }

    @Override
    public ResourceLocation getTextureLocation(LumenellaSchool school) {
        return TEXTURE;
    }
}
