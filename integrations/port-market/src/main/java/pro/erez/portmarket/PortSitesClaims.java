package pro.erez.portmarket;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import xaero.pac.common.claims.action.api.ClaimingAction;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.claims.action.listener.api.IClaimActionListenerAPI;
import xaero.pac.common.server.claims.action.listener.override.api.ClaimActionPermissionOverride;
import xaero.pac.common.server.claims.action.listener.override.api.ClaimActionPermissionOverrideType;
import xaero.pac.common.server.claims.api.IServerClaimsManagerAPI;

final class PortSitesClaims {
    private PortSitesClaims() {}

    static boolean isClaimed(ServerLevel level, BlockPos pos) {
        return OpenPACServerAPI.get(level.getServer()).getServerClaimsManager()
                .get(level.dimension().location(), pos) != null;
    }

    static boolean owns(ServerLevel level, List<ChunkPos> chunks, UUID owner) {
        var manager = OpenPACServerAPI.get(level.getServer()).getServerClaimsManager();
        for (ChunkPos chunk : chunks) {
            var claim = manager.get(level.dimension().location(), chunk);
            if (claim == null || !owner.equals(claim.getPlayerId())) return false;
        }
        return true;
    }

    static void protectMarket(MinecraftServer server) {
        var api = OpenPACServerAPI.get(server);
        UUID serverClaimOwner = api.getPlayerConfigManager().getServerClaimConfig().getPlayerId();
        api.getServerClaimsManager().getActionListenerManager().register(new IClaimActionListenerAPI() {
            @Override
            public String getName() {
                return "erez_port_market";
            }

            @Override
            public ClaimActionPermissionOverride overrideClaimingActionPermission(UUID party, ResourceLocation dimension,
                    int x, int z, ClaimingAction action, IServerClaimsManagerAPI manager,
                    ClaimActionPermissionOverride current, MinecraftServer worldServer) {
                if (dimension.equals(Level.OVERWORLD.location()) && (action == ClaimingAction.CLAIM || action == ClaimingAction.ANCHOR)) {
                    var site = PortSitesSavedData.get(worldServer);
                    BlockPos origin = site.origin;
                    if (origin != null && PortSitesPlaza.footprint(origin, x, z)) {
                        if (action == ClaimingAction.CLAIM && site.built && site.previewOnly && serverClaimOwner.equals(party)) {
                            return current;
                        }
                        return new ClaimActionPermissionOverride(ClaimActionPermissionOverrideType.FORBID,
                                Component.literal("Эта территория относится к общественному рынку."));
                    }
                }
                return current;
            }

            @Override
            public void handleSuccessfulClaimingAction(UUID party, ResourceLocation dimension, int x, int z,
                    ClaimingAction action, IServerClaimsManagerAPI manager, MinecraftServer worldServer) {
                // The permission hook owns the protection. Shop listings revalidate the owner's claim on access.
            }
        });
    }
}
