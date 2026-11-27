package pro.erez.familyplanning.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import pro.erez.familyplanning.FamilyCradle;
import pro.erez.familyplanning.FamilyPlanning;

@EventBusSubscriber(modid = FamilyPlanning.ID, value = Dist.CLIENT)
public final class FamilyCradleClient {
    private static final long VIEW_TTL = 60;
    private static final ModelResourceLocation BUNDLE = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "block/cradle_bundle"));
    private static final Map<Long, Long> visibleUntil = new HashMap<>();
    private static ClientLevel previewLevel;
    private static ClientPacketListener previewConnection;

    private FamilyCradleClient() {}

    @SubscribeEvent
    public static void registerModel(ModelEvent.RegisterAdditional event) {
        event.register(BUNDLE);
    }

    @SubscribeEvent
    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FamilyCradle.entityType(), context -> new BundleRenderer());
    }

    /** Handles a private server update for one cradle in the viewer's current level. */
    public static void accept(long pos, boolean occupied) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        ClientPacketListener connection = minecraft.getConnection();
        if (level != previewLevel || connection != previewConnection) {
            clear();
            previewLevel = level;
            previewConnection = connection;
        }
        if (level == null || connection == null) {
            return;
        }
        long now = level.getGameTime();
        visibleUntil.values().removeIf(expires -> now >= expires);
        if (occupied) {
            visibleUntil.put(pos, now + VIEW_TTL);
        } else {
            visibleUntil.remove(pos);
        }
    }

    private static boolean isVisible(FamilyCradle.CradleIdentity cradle, Minecraft minecraft) {
        if (previewLevel == null || cradle.getLevel() != previewLevel || minecraft.level != previewLevel
                || minecraft.getConnection() != previewConnection) {
            return false;
        }
        long pos = cradle.getBlockPos().asLong();
        Long expires = visibleUntil.get(pos);
        if (expires == null) {
            return false;
        }
        if (previewLevel.getGameTime() >= expires) {
            visibleUntil.remove(pos);
            return false;
        }
        return true;
    }

    private static void clear() {
        visibleUntil.clear();
        previewLevel = null;
        previewConnection = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (previewLevel != null && (minecraft.level != previewLevel
                || minecraft.getConnection() != previewConnection)) {
            clear();
        }
    }

    private static final class BundleRenderer implements BlockEntityRenderer<FamilyCradle.CradleIdentity> {
        @Override
        public void render(FamilyCradle.CradleIdentity cradle, float partialTick, PoseStack poses,
                           MultiBufferSource buffers, int light, int overlay) {
            Minecraft minecraft = Minecraft.getInstance();
            if (!isVisible(cradle, minecraft)) {
                return;
            }
            var direction = cradle.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
            var model = minecraft.getModelManager().getModel(BUNDLE);
            poses.pushPose();
            poses.translate(0.5, 0, 0.5);
            poses.mulPose(Axis.YP.rotationDegrees(180 - direction.toYRot()));
            poses.translate(-0.5, 0, -0.5);
            minecraft.getBlockRenderer().getModelRenderer().renderModel(poses.last(),
                    buffers.getBuffer(RenderType.solid()), null, model, 1, 1, 1, light, overlay);
            poses.popPose();
        }
    }
}
