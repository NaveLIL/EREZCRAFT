package pro.erez.vanish;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import pro.erez.vanish.mixin.VanishChunkMapAccess;

public final class VanishState {
    private static volatile Visibility current = new Visibility(null, Set.of());

    private VanishState() {}

    static void start(MinecraftServer server) {
        VanishData data = VanishData.get(server);
        for (UUID id : data.snapshot()) {
            if (!isEnabledOperator(server, id)) {
                data.setHidden(id, false);
            }
        }
        current = new Visibility(server, data.snapshot());
        server.invalidateStatus();
    }

    static void stop(MinecraftServer server) {
        if (current.server() == server) {
            current = new Visibility(null, Set.of());
        }
    }

    public static boolean isHidden(MinecraftServer server, UUID id) {
        Visibility view = current;
        return view.server() == server && view.hidden().contains(id);
    }

    public static boolean isHidden(ServerPlayer target) {
        return isHidden(target.server, target.getUUID());
    }

    public static boolean canModerate(ServerPlayer player) {
        return player.hasPermissions(2) && player.server.getPlayerList().isOp(player.getGameProfile());
    }

    private static boolean isEnabledOperator(MinecraftServer server, UUID id) {
        var entry = server.getPlayerList().getOps().get(new GameProfile(id, ""));
        return entry != null && entry.getLevel() >= 2;
    }

    public static boolean canSee(ServerPlayer viewer, ServerPlayer target) {
        return canSee(viewer, target.getUUID());
    }

    public static boolean canSee(ServerPlayer viewer, UUID target) {
        return viewer.getUUID().equals(target) || !isHidden(viewer.server, target) || canModerate(viewer);
    }

    static boolean setHidden(ServerPlayer player, boolean hidden) {
        if (!setHidden(player.server, player.getUUID(), hidden)) {
            return false;
        }
        refresh(player);
        return true;
    }

    private static boolean setHidden(MinecraftServer server, UUID id, boolean hidden) {
        VanishData data = VanishData.get(server);
        if (!data.setHidden(id, hidden)) {
            return false;
        }
        current = new Visibility(server, data.snapshot());
        server.invalidateStatus();
        return true;
    }

    public static void permissionsChanged(MinecraftServer server, UUID id) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null && !canModerate(player) && isHidden(player)) {
            setHidden(player, false);
        } else if (player == null && isHidden(server, id) && !isEnabledOperator(server, id)) {
            setHidden(server, id, false);
        }
        if (player != null) {
            for (ServerPlayer target : server.getPlayerList().getPlayers()) {
                if (isHidden(target) && target != player) {
                    refreshPair(target, player, true);
                }
            }
        }
    }

    private static void refresh(ServerPlayer target) {
        for (ServerPlayer viewer : target.server.getPlayerList().getPlayers()) {
            refreshPair(target, viewer, !canModerate(viewer));
        }
    }

    private static void refreshPair(ServerPlayer target, ServerPlayer viewer, boolean initializeInfo) {
        boolean visible = canSee(viewer, target);
        if (visible) {
            var packet = initializeInfo
                ? ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target))
                : new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, target);
            viewer.connection.send(packet);
        }
        if (target != viewer && target.serverLevel() == viewer.serverLevel()) {
            var chunkMap = (VanishChunkMapAccess) target.serverLevel().getChunkSource().chunkMap;
            Object tracked = chunkMap.erez$trackedEntities().get(target.getId());
            if (tracked instanceof VanishTrackedEntity trackedEntity) {
                trackedEntity.erez$refresh(viewer);
            }
        }
        if (!visible) {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(target.getUUID())));
        }
        VanishVoice.refreshPair(target, viewer, visible);
        VanishOpac.refreshPair(target, viewer, visible);
        VanishPpe.refreshMenu(viewer);
    }

    private record Visibility(MinecraftServer server, Set<UUID> hidden) {}
}
