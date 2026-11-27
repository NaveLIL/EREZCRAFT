package pro.erez.familyplanning.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import pro.erez.familyplanning.FamilyChild;
import pro.erez.familyplanning.ChildPanel;
import pro.erez.familyplanning.FamilyPlanning;

@EventBusSubscriber(modid = FamilyPlanning.ID, value = Dist.CLIENT)
public final class FamilyChildRenderer extends HumanoidMobRenderer<FamilyChild, HumanoidModel<FamilyChild>> {
    private static final ResourceLocation[] SKINS = java.util.Arrays.stream(ChildPanel.Skin.values())
        .map(skin -> ResourceLocation.withDefaultNamespace("textures/entity/player/wide/" + skin.key() + ".png"))
        .toArray(ResourceLocation[]::new);

    private FamilyChildRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.25F);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
            new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FamilyChild.entityType(), FamilyChildRenderer::new);
    }

    @Override
    public ResourceLocation getTextureLocation(FamilyChild child) {
        return texture(child.skin());
    }

    static ResourceLocation texture(ChildPanel.Skin skin) {
        return SKINS[skin.ordinal()];
    }

    @Override
    protected void scale(FamilyChild child, PoseStack pose, float partialTick) {
        pose.scale(0.59F, 0.59F, 0.59F);
    }
}
