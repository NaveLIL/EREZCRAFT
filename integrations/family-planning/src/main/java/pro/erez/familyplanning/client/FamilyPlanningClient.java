package pro.erez.familyplanning.client;

import com.mojang.authlib.GameProfile;
import com.tom.cpm.shared.MinecraftClientAccess;
import com.tom.cpm.shared.definition.ModelDefinitionLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import pro.erez.familyplanning.ChildPanel;
import pro.erez.familyplanning.FamilyChild;

/** Private appearance data for the local player and explicitly shared partners. */
@EventBusSubscriber(modid = "erez_family_planning", value = Dist.CLIENT)
public final class FamilyPlanningClient {
    private static final ResourceLocation APPEARANCE_CHANNEL =
            ResourceLocation.fromNamespaceAndPath("erez_family_planning", "appearance");
    private static final float WILDFIRE_MIN_VISIBLE = 0.02F;
    private static final float WILDFIRE_MESH_THRESHOLD = 0.72F;
    private static final float WILDFIRE_MAX_SIZE = 0.80F;
    private static Preview preview;
    private static final Map<UUID, Integer> partnerStages = new HashMap<>();
    private static ClientPacketListener partnerConnection;
    private static PartnerName namedPartner;

    private FamilyPlanningClient() {}

    public static boolean isAvailable(ClientPacketListener connection) {
        return connection != null && connection.hasChannel(APPEARANCE_CHANNEL);
    }

    static boolean hasCustomChildSkins() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(ChildPanel.Skin.CUSTOM_CHANNEL);
    }

    public static void acceptChildSkin(int entityId, UUID uuid, ChildPanel.Skin skin) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof FamilyChild child && child.getUUID().equals(uuid)) {
            child.acceptCustomSkin(skin);
        }
    }

    /** Called by the client payload handler. A zero stage switches off the preview. */
    public static void accept(int stage) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        var connection = minecraft.getConnection();
        preview = stage >= 1 && stage <= 3 && player != null && connection != null
                ? new Preview(connection, player.getUUID(), stage)
                : null;
    }

    public static void acceptPartner(UUID subject, int stage) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != partnerConnection) {
            partnerStages.clear();
            partnerConnection = connection;
        }
        if (connection == null || stage < 1 || stage > 3) partnerStages.remove(subject);
        else partnerStages.put(subject, stage);
    }

    public static void acceptPartnerName(UUID id, String name) {
        var connection = Minecraft.getInstance().getConnection();
        namedPartner = connection == null || name.isBlank() ? null : new PartnerName(connection, id, name);
    }

    public static String partnerName(UUID id, String fallback) {
        var connection = Minecraft.getInstance().getConnection();
        if (id == null || connection == null) return fallback;
        var player = connection.getPlayerInfo(id);
        if (player != null) return player.getProfile().getName();
        var cached = namedPartner;
        return cached != null && cached.connection() == connection && id.equals(cached.id()) ? cached.name() : fallback;
    }

    /** Lets a personal client screen display the opted-in stage even when Wildfire cannot render it. */
    public static int stage() {
        var current = preview;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        return current != null && player != null && minecraft.getConnection() == current.connection()
                && player.getUUID().equals(current.playerId())
                ? current.stage()
                : 0;
    }

    @SubscribeEvent
    public static void disconnected(ClientPlayerNetworkEvent.LoggingOut event) {
        preview = null;
        partnerConnection = null;
        partnerStages.clear();
        namedPartner = null;
    }

    public static float resizeWildfireAppearance(LivingEntity entity, float original) {
        if (!Float.isFinite(original) || original < WILDFIRE_MIN_VISIBLE || original >= WILDFIRE_MAX_SIZE) {
            return original;
        }
        int trimester = standardAppearanceStage(entity);
        if (trimester == 0 || !entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) return original;

        // Keep Wildfire's existing texture mesh variant on either side of its resize threshold.
        float ceiling = original < WILDFIRE_MESH_THRESHOLD
                ? Math.nextDown(WILDFIRE_MESH_THRESHOLD)
                : WILDFIRE_MAX_SIZE;
        return Math.min(ceiling, original + trimester * 0.02F);
    }

    static int standardAppearanceStage(LivingEntity entity) {
        if (!(entity instanceof AbstractClientPlayer player)) return 0;
        var game = Minecraft.getInstance();
        int trimester = player == game.player ? stage()
            : game.getConnection() == partnerConnection ? partnerStages.getOrDefault(player.getUUID(), 0) : 0;
        return trimester == 0 || usesCustomModel(player.getGameProfile()) ? 0 : trimester;
    }

    private static boolean usesCustomModel(GameProfile profile) {
        if (!ModList.get().isLoaded("cpm")) return false;
        try {
            return CpmModel.hasCustomDefinition(profile);
        } catch (LinkageError | ClassCastException incompatibleCpm) {
            // With an unknown CPM interface we cannot establish that the base mesh is in use.
            return true;
        }
    }

    private record Preview(ClientPacketListener connection, UUID playerId, int stage) {}
    private record PartnerName(ClientPacketListener connection, UUID id, String name) {}

    /** Kept separate so clients without CPM never have to load its classes. */
    private static final class CpmModel {
        @SuppressWarnings("unchecked")
        static boolean hasCustomDefinition(GameProfile profile) {
            var access = MinecraftClientAccess.get();
            if (access == null || access.getDefinitionLoader() == null) return true;
            // The NeoForge CPM integration indexes client models by GameProfile.
            var loader = (ModelDefinitionLoader<GameProfile>) access.getDefinitionLoader();
            var player = loader.getLoadedPlayer(profile);
            return player != null && player.getModelDefinition() != null;
        }
    }
}
