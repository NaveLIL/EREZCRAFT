package pro.erez.social;

import com.linceros.couplesmod.CouplesModConfig;
import com.linceros.couplesmod.attachment.RelationshipData;
import com.linceros.couplesmod.init.CouplesAttachments;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import pro.erez.social.mixin.CouplesInteractionAccess;

final class CouplesSleep {
    private CouplesSleep() {}

    static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || Math.floorMod(level.getDayTime(), 24000L) < 12000L) {
            return;
        }

        // NeoForge posts this before vanilla wakes either player or updates the skylight.
        for (ServerPlayer player : level.players()) {
            if (!player.isSleeping() || player.isFakePlayer()) continue;

            var relationship = player.getData(CouplesAttachments.RELATIONSHIP);
            UUID partnerId = relationship.partnerUuid().orElse(null);
            if (relationship.status() == RelationshipData.Status.NONE
                    || partnerId == null || player.getUUID().compareTo(partnerId) >= 0) {
                continue;
            }

            ServerPlayer partner = level.getServer().getPlayerList().getPlayer(partnerId);
            if (partner == null || partner.serverLevel() != level || !partner.isSleeping()
                    || partner.isFakePlayer() || player.distanceToSqr(partner) > 100.0) {
                continue;
            }

            var partnerRelationship = partner.getData(CouplesAttachments.RELATIONSHIP);
            if (partnerRelationship.status() == RelationshipData.Status.NONE
                    || partnerRelationship.partnerUuid().filter(player.getUUID()::equals).isEmpty()) {
                continue;
            }

            creditNight(player, relationship);
            creditNight(partner, partnerRelationship);
        }
    }

    private static void creditNight(ServerPlayer player, RelationshipData relationship) {
        player.setData(CouplesAttachments.RELATIONSHIP, relationship.withSharedBeds(relationship.sharedBeds() + 1));
        CouplesInteractionAccess.erez$syncRelationship(player);
        CouplesInteractionAccess.erez$applyConfigEffects(player, CouplesModConfig.SHARED_BED_EFFECTS.get());
        player.sendSystemMessage(Component.translatableWithFallback(
                "message.erez_social.couples.shared_night", "You spent the night together."));
    }
}
