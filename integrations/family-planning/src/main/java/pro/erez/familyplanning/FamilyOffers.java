package pro.erez.familyplanning;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Requests are transient, addressed to one player and consumed exactly once. */
final class FamilyOffers {
    private static final long LIFETIME = 1200;
    private static final long INTERVAL = 600;
    private final Map<UUID, Offer> pending = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    enum Mode { CYCLE, PLANNED }

    record Offer(UUID id, UUID initiator, UUID recipient, long expires, Mode mode) {
        boolean involves(UUID player) {
            return initiator.equals(player) || recipient.equals(player);
        }
    }

    Offer create(UUID initiator, UUID recipient, long now) {
        return create(initiator, recipient, now, Mode.CYCLE);
    }

    Offer create(UUID initiator, UUID recipient, long now, Mode mode) {
        pending.values().removeIf(offer -> now >= offer.expires());
        cooldowns.values().removeIf(deadline -> now >= deadline);
        if (initiator.equals(recipient) || cooldowns.containsKey(initiator) ||
                pending.values().stream().anyMatch(offer -> offer.involves(initiator) || offer.involves(recipient))) {
            return null;
        }
        Offer offer = new Offer(UUID.randomUUID(), initiator, recipient, now + LIFETIME, mode);
        pending.put(offer.id(), offer);
        cooldowns.put(initiator, now + INTERVAL);
        return offer;
    }

    Offer current(UUID player, long now) {
        return pending.values().stream().filter(offer -> now < offer.expires() && offer.involves(player))
            .findFirst().orElse(null);
    }

    Offer take(UUID recipient, UUID id, long now) {
        Offer offer = pending.get(id);
        if (offer == null || !offer.recipient().equals(recipient)) return null;
        pending.remove(id);
        return now < offer.expires() ? offer : null;
    }

    boolean cancel(UUID initiator, UUID id, long now) {
        Offer offer = pending.get(id);
        if (offer == null || !offer.initiator().equals(initiator)) return false;
        pending.remove(id);
        return now < offer.expires();
    }

    void cancelFor(UUID participant) {
        pending.values().removeIf(offer -> offer.involves(participant));
    }

    void clear() {
        pending.clear();
        cooldowns.clear();
    }
}
