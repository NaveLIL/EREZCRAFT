package pro.erez.vanish;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import xaero.pac.OpenPartiesAndClaims;
import xaero.pac.common.parties.party.PartyMemberDynamicInfoSyncable;
import xaero.pac.common.server.IOpenPACMinecraftServer;
import xaero.pac.common.server.ServerData;

public final class VanishOpac {
    private VanishOpac() {}

    public static void refreshPair(ServerPlayer target, ServerPlayer viewer, boolean visible) {
        if (target == viewer || !ModList.get().isLoaded("openpartiesandclaims")
            || OpenPartiesAndClaims.INSTANCE == null) {
            return;
        }
        if (!visible) {
            var removal = new PartyMemberDynamicInfoSyncable(target.getUUID(), false);
            OpenPartiesAndClaims.INSTANCE.getPacketHandler().sendToPlayer(viewer, removal);
            return;
        }
        if (viewer.server instanceof IOpenPACMinecraftServer opacServer
            && opacServer.getXaero_OPAC_ServerData() instanceof ServerData data) {
            var manager = data.getPartyManager();
            var party = manager.getPartyByMember(viewer.getUUID());
            if (party != null) {
                var sync = manager.getPartySynchronizer().getOftenSyncedInfoSync();
                sync.syncToClientAllDynamicInfo(viewer, party, true);
                sync.syncToClientMutualAlliesDynamicInfo(viewer, party, true);
            }
        }
    }
}
