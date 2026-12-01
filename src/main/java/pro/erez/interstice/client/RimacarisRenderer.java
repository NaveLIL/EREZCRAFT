package pro.erez.interstice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.fauna.LowerSeaFauna;
import pro.erez.interstice.fauna.Rimacaris;

@EventBusSubscriber(modid = Interstice.ID, value = Dist.CLIENT)
public final class RimacarisRenderer extends EntityRenderer<Rimacaris> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Interstice.ID, "textures/entity/rimacaris.png");
    private static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(Interstice.ID, "rimacaris"), "main");

    private final ModelPart body;
    private final List<ModelPart> legs;
    private final ModelPart leftClaw;
    private final ModelPart rightClaw;

    private RimacarisRenderer(EntityRendererProvider.Context context) {
        super(context);
        body = context.bakeLayer(LAYER).getChild("body");
        var walkingLegs = new ArrayList<ModelPart>(8);
        for (int i = 0; i < 8; i++) walkingLegs.add(body.getChild("leg" + i));
        legs = List.copyOf(walkingLegs);
        leftClaw = body.getChild("left_claw");
        rightClaw = body.getChild("right_claw");
        shadowRadius = .24F;
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, RimacarisRenderer::model);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LowerSeaFauna.RIMACARIS.get(), RimacarisRenderer::new);
    }

    private static LayerDefinition model() {
        var mesh = new MeshDefinition();
        var shell = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.9F, -3.4F, -3.1F, 7.8F, 2.9F, 6.2F)
                .texOffs(29, 0).addBox(-3.2F, -4.35F, -2.6F, 6.4F, 1.15F, 5.2F)
                .texOffs(51, 1).addBox(-2.5F, -4.2F, -3.25F, .8F, 1.5F, .9F)
                .texOffs(51, 1).addBox(1.7F, -4.2F, -3.25F, .8F, 1.5F, .9F), PartPose.offset(0, -1, 0));
        for (int i = 0; i < 8; i++) {
            float side = i < 4 ? -1 : 1;
            float innerX = side < 0 ? -2.35F : 0;
            shell.addOrReplaceChild("leg" + i, CubeListBuilder.create()
                    .texOffs(0, 15).addBox(innerX, -.1F, -.35F, 2.35F, .8F, .7F)
                    .texOffs(9, 15).addBox(side * 1.9F - .5F, .25F, -.35F, 1.05F, .92F, .7F),
                    PartPose.offset(side * 3.25F, -.85F, -2.2F + (i % 4) * 1.45F));
        }
        shell.addOrReplaceChild("left_claw", claw(2.45F), PartPose.offset(-2.75F, -.85F, -2.6F));
        shell.addOrReplaceChild("right_claw", claw(2.0F), PartPose.offset(2.75F, -.85F, -2.6F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    private static CubeListBuilder claw(float width) {
        return CubeListBuilder.create()
                .texOffs(0, 21).addBox(-.5F, -.25F, -2.0F, 1, 1, 2.4F)
                .texOffs(11, 21).addBox(-width / 2, -.65F, -3.0F, width, 1.5F, 1.65F)
                .texOffs(22, 21).addBox(-width / 2, -.55F, -4.05F, .64F, 1.1F, 1.15F)
                .texOffs(22, 21).addBox(width / 2 - .64F, -.55F, -3.85F, .64F, 1.1F, .95F);
    }

    @Override
    public void render(Rimacaris crab, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (crab.isSheltered()) return;
        float age = crab.tickCount + partial;
        float movement = (float) Math.hypot(crab.getX() - crab.xOld, crab.getZ() - crab.zOld);
        float stride = Math.min(1, movement * 36);
        float speed = crab.isFleeing() ? .89F : .47F;
        for (int i = 0; i < legs.size(); i++) {
            var leg = legs.get(i);
            float side = i < 4 ? -1 : 1;
            float rhythm = Mth.sin(age * speed + i * 1.8F);
            leg.yRot = side * ((i % 4 - 1.5F) * .25F + .25F * stride * rhythm);
            leg.zRot = side * (.22F + .24F * stride * Math.max(0, rhythm));
        }
        leftClaw.yRot = .34F + .19F * Mth.sin(age * .12F);
        rightClaw.yRot = -.34F + .19F * Mth.sin(age * .14F + 1);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(1, -1, 1);
        // The mineral film on the shell remains faintly visible in the shadows under the piers.
        int shellLight = LightTexture.pack(Math.max(8, LightTexture.block(light)), LightTexture.sky(light));
        body.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), shellLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(crab, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Rimacaris crab) {
        return TEXTURE;
    }
}
