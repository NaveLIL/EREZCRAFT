package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.fauna.LowerSeaFauna;
import pro.erez.interstice.fauna.Veloraja;
import pro.erez.interstice.ocean.LowerToxinSurface;

@EventBusSubscriber(modid = Interstice.ID, value = Dist.CLIENT)
public final class VelorajaRenderer extends EntityRenderer<Veloraja> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Interstice.ID, "textures/entity/veloraja.png");
    private static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "veloraja"), "main");
    private static final float SCALE = 1.8F;

    private final ModelPart root;
    private final ModelPart left;
    private final ModelPart right;
    private final ModelPart leftTip;
    private final ModelPart rightTip;
    private final ModelPart tail;
    private final ModelPart stinger;

    private VelorajaRenderer(EntityRendererProvider.Context context) {
        super(context);
        root = context.bakeLayer(LAYER).getChild("body");
        left = root.getChild("left");
        right = root.getChild("right");
        leftTip = left.getChild("tip");
        rightTip = right.getChild("tip");
        tail = root.getChild("tail");
        stinger = tail.getChild("end");
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, VelorajaRenderer::model);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LowerSeaFauna.VELORAJA.get(), VelorajaRenderer::new);
    }

    private static LayerDefinition model() {
        var mesh = new MeshDefinition();
        var body = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-6.4F, -4.4F, -10.7F, 12.8F, 4.1F, 21.1F)
                .texOffs(0, 31).addBox(-4.5F, -3.8F, -13.2F, 9, 2.9F, 2.5F)
                .texOffs(49, 6).addBox(-4.8F, -5.75F, -7.7F, 2.2F, 1.6F, 2.5F)
                .texOffs(49, 6).addBox(2.6F, -5.75F, -7.7F, 2.2F, 1.6F, 2.5F), PartPose.ZERO);
        wing(body, "left", -1);
        wing(body, "right", 1);
        var tail = body.addOrReplaceChild("tail", CubeListBuilder.create()
                .texOffs(0, 80).addBox(-2, -3F, 0, 4, 2.1F, 11.2F)
                .texOffs(46, 80).addBox(-.45F, -5F, 4, .9F, 2, 4.7F), PartPose.offset(0, 0, 9.5F));
        tail.addOrReplaceChild("end", CubeListBuilder.create()
                .texOffs(35, 96).addBox(-.75F, -2.6F, 0, 1.5F, 1.15F, 15), PartPose.offset(0, 0, 10.8F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static void wing(net.minecraft.client.model.geom.builders.PartDefinition body, String name, int side) {
        float negative = side < 0 ? 1 : 0;
        var wing = body.addOrReplaceChild(name, CubeListBuilder.create()
                .texOffs(0, 42).addBox(-negative * 10.5F, -3.0F, -9.5F, 10.5F, 2.0F, 17.0F)
                .texOffs(62, 42).addBox(-negative * 11.5F, -2.8F, -7.7F, 11.5F, 1.6F, 12.1F),
                PartPose.offset(side * 5.7F, 0, 0));
        wing.addOrReplaceChild("tip", CubeListBuilder.create()
                .texOffs(64, 68).addBox(-negative * 12.5F, -2.65F, -6.0F, 12.5F, 1.35F, 8.4F)
                .texOffs(96, 87).addBox(side * 12.2F - negative * 1.95F, -2.45F, -4.15F, 1.95F, 1.08F, 4.5F),
                PartPose.offset(side * 9.2F, 0, 0));
    }

    @Override
    public void render(Veloraja ray, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = ray.tickCount + partial;
        float wave = age * .10F;
        left.zRot = -.14F + .19F * Mth.sin(wave);
        right.zRot = -left.zRot;
        leftTip.zRot = .20F * Mth.sin(wave - 1);
        rightTip.zRot = -leftTip.zRot;
        tail.yRot = .16F * Mth.sin(wave - .7F);
        stinger.yRot = .22F * Mth.sin(wave - 1.65F);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(SCALE, -SCALE, SCALE);
        int bodyLight = LightTexture.pack(Math.max(9, LightTexture.block(light)), LightTexture.sky(light));
        root.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), bodyLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(ray, yaw, partial, pose, buffers, light);
    }

    /** The opaque sea shader draws the shape at the waterline without changing depth or the fluid itself. */
    static void bindShadow(ShaderInstance shader, Vec3 camera, float partial) {
        var uniform = shader.safeGetUniform("ErezRay");
        var level = Minecraft.getInstance().level;
        double seaY = LowerToxinSurface.base(level);
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof Veloraja ray) || ray.distanceToSqr(camera) > 52 * 52) continue;
            double y = Mth.lerp(partial, ray.yOld, ray.getY());
            float intensity = Veloraja.shadowStrength(seaY - y);
            if (intensity <= 0) continue;
            float x = (float) (Mth.lerp(partial, ray.xOld, ray.getX()) - camera.x);
            float z = (float) (Mth.lerp(partial, ray.zOld, ray.getZ()) - camera.z);
            float heading = Mth.rotLerp(partial, ray.yRotO, ray.getYRot()) * Mth.DEG_TO_RAD;
            uniform.set(x, z, heading, intensity);
            return;
        }
        uniform.set(0.0F, 0.0F, 0.0F, 0.0F);
    }

    @Override
    public ResourceLocation getTextureLocation(Veloraja ray) {
        return TEXTURE;
    }
}
