package pro.erez.familyplanning.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Vector3f;

/** A shaped torso front rendered in the already animated player body pose. */
@EventBusSubscriber(modid = "erez_family_planning", value = Dist.CLIENT)
public final class BellyAppearanceLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float BODY_FRONT_Z = -2.0F;
    private static final float JACKET_DEPTH = 0.25F;
    private static final float EDGE_INSET = 0.05F;
    private static final float PIXELS_PER_BLOCK = 16F;
    private static final float SKIN_ATLAS_SIZE = 64F;
    private static final float[] WIDTH_STEPS = {-1F, -0.79F, -0.43F, 0F, 0.43F, 0.79F, 1F};
    private static final float[] WIDTH_DEPTHS = {0F, 0.44F, 0.85F, 1F, 0.85F, 0.44F, 0F};
    private static final float[] HEIGHT_STEPS = {0F, 0.17F, 0.34F, 0.51F, 0.66F, 0.79F, 0.89F, 0.975F, 1F};
    private static final float[] HEIGHT_DEPTHS = {0F, 0.045F, 0.19F, 0.43F, 0.75F, 1F, 0.94F, 0.60F, 0F};
    private static final Vertex[][][] STAGES = {
        torsoFront(4.93F, 11.001F, 3.46F, 0.66F),
        torsoFront(3.79F, 11.244F, 3.78F, 1.84F),
        torsoFront(2.55F, 11.481F, 3.96F, 3.37F)
    };

    private BellyAppearanceLayer(PlayerRenderer parent) {
        super(parent);
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new BellyAppearanceLayer(renderer));
            }
        }
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float swing, float swingAmount, float partialTick, float age, float headYaw, float headPitch) {
        int stage = FamilyPlanningClient.standardAppearanceStage(player);
        var model = getParentModel();
        if (stage == 0 || player.isSpectator() || player.isInvisible() || !model.body.visible || model.body.skipDraw
                || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty()) {
            return;
        }
        // These poses place the torso close to the floor. Keep the stock silhouette until
        // the corresponding mesh clearances have been verified in a real client.
        switch (player.getPose()) {
            case SWIMMING, SLEEPING, FALL_FLYING, SPIN_ATTACK, DYING -> { return; }
            default -> {}
        }

        var skin = player.getSkin().texture();
        var mesh = STAGES[stage - 1];
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0F);
        stack.pushPose();
        try {
            model.body.translateAndRotate(stack);
            drawTorso(mesh, stack.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light, overlay, false);
            if (model.jacket.visible && !model.jacket.skipDraw && player.isModelPartShown(PlayerModelPart.JACKET)) {
                drawTorso(mesh, stack.last(), buffers.getBuffer(RenderType.entityTranslucent(skin)), light, overlay, true);
            }
        } finally {
            stack.popPose();
        }
    }

    private static Vertex[][] torsoFront(float top, float bottom, float halfWidth, float depth) {
        int rows = HEIGHT_STEPS.length;
        int columns = WIDTH_STEPS.length;
        Vertex[][] mesh = new Vertex[rows][columns];
        for (int row = 0; row < rows; row++) {
            float y = top + (bottom - top) * HEIGHT_STEPS[row];
            for (int column = 0; column < columns; column++) {
                float z = BODY_FRONT_Z + EDGE_INSET - depth * HEIGHT_DEPTHS[row] * WIDTH_DEPTHS[column];
                mesh[row][column] = new Vertex(halfWidth * WIDTH_STEPS[column], y, z, new Vector3f(0F, 0F, -1F));
            }
        }
        // Keep stock lighting at the buried perimeter and use the curved surface inside it.
        for (int row = 1; row < rows - 1; row++) {
            for (int column = 1; column < columns - 1; column++) {
                var left = mesh[row][column - 1];
                var right = mesh[row][column + 1];
                var upper = mesh[row - 1][column];
                var lower = mesh[row + 1][column];
                float slopeX = (right.z() - left.z()) / (right.x() - left.x());
                float slopeY = (lower.z() - upper.z()) / (lower.y() - upper.y());
                mesh[row][column].normal().set(slopeX, slopeY, -1F).normalize();
            }
        }
        return mesh;
    }

    private static void drawTorso(Vertex[][] mesh, PoseStack.Pose pose, VertexConsumer buffer,
            int light, int overlay, boolean jacket) {
        for (int row = 0; row < mesh.length - 1; row++) {
            for (int column = 0; column < mesh[row].length - 1; column++) {
                emit(mesh[row][column + 1], pose, buffer, light, overlay, jacket);
                emit(mesh[row][column], pose, buffer, light, overlay, jacket);
                emit(mesh[row + 1][column], pose, buffer, light, overlay, jacket);
                emit(mesh[row + 1][column + 1], pose, buffer, light, overlay, jacket);
            }
        }
    }

    private static void emit(Vertex vertex, PoseStack.Pose pose, VertexConsumer buffer,
            int light, int overlay, boolean jacket) {
        // Minecraft's torso front spans U=20..28 and V=20..32 (or V=36..48 for the jacket).
        // Match the enlarged jacket's UV scale so both patch edges follow the existing pixels.
        float textureScale = jacket ? 8F / (8F + 2F * JACKET_DEPTH) : 1F;
        float u = (24F + vertex.x() * textureScale) / SKIN_ATLAS_SIZE;
        float y = 6F + (vertex.y() - 6F) * (jacket ? 12F / (12F + 2F * JACKET_DEPTH) : 1F);
        float v = ((jacket ? 36F : 20F) + y) / SKIN_ATLAS_SIZE;
        float z = vertex.z() - (jacket ? JACKET_DEPTH : 0F);
        var normal = vertex.normal();
        buffer.addVertex(pose, vertex.x() / PIXELS_PER_BLOCK, vertex.y() / PIXELS_PER_BLOCK, z / PIXELS_PER_BLOCK)
                .setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(pose, normal.x(), normal.y(), normal.z());
    }

    private record Vertex(float x, float y, float z, Vector3f normal) {}
}
