package pro.erez.familyplanning;

import java.util.UUID;

public final class FamilyOffersTest {
    private static final UUID INITIATOR = new UUID(0, 1);
    private static final UUID RECIPIENT = new UUID(0, 2);
    private static final UUID OTHER_PLAYER = new UUID(0, 3);

    public static void main(String[] args) {
        recipientConsumesOfferExactlyOnce();
        offerExpiresAtDeadline();
        staleCancellationLeavesNewOffer();
        disconnectCancelsButKeepsCooldown();
        System.out.println("FamilyOffersTest passed");
    }

    private static void recipientConsumesOfferExactlyOnce() {
        var offers = new FamilyOffers();
        long now = 10_000;
        check(offers.create(INITIATOR, INITIATOR, now) == null, "No self-invitation");
        var offer = offers.create(INITIATOR, RECIPIENT, now);
        check(offer != null, "Create invitation to a separate player");
        check(offers.take(OTHER_PLAYER, offer.id(), now) == null, "Third party cannot take the offer");
        check(offers.take(INITIATOR, offer.id(), now) == null, "Sender cannot accept for the recipient");
        check(!offers.cancel(RECIPIENT, offer.id(), now), "Recipient cannot cancel using sender's command");
        check(offers.create(OTHER_PLAYER, RECIPIENT, now) == null, "Recipient cannot receive overlapping invitations");
        check(offer.equals(offers.take(RECIPIENT, offer.id(), now)), "Recipient can take the original offer");
        check(offers.take(RECIPIENT, offer.id(), now) == null, "Taking one offer invalidates its nonce");
    }

    private static void offerExpiresAtDeadline() {
        var offers = new FamilyOffers();
        long now = 20_000;
        var first = offers.create(INITIATOR, RECIPIENT, now);
        check(first != null && first.expires() == now + 1_200, "Offer expires after 1200 ticks");
        check(first.equals(offers.take(RECIPIENT, first.id(), first.expires() - 1)), "Last valid tick is before deadline");

        var second = offers.create(INITIATOR, RECIPIENT, first.expires());
        check(second != null, "The first offer and cooldown have ended");
        check(offers.take(RECIPIENT, second.id(), second.expires()) == null, "Deadline is already expired");
        check(offers.take(RECIPIENT, second.id(), second.expires() + 1) == null, "Expired nonce stays invalid");
        check(offers.create(INITIATOR, RECIPIENT, second.expires()) != null, "Expired offer does not block reissuing");
    }

    private static void staleCancellationLeavesNewOffer() {
        var offers = new FamilyOffers();
        long now = 30_000;
        var first = offers.create(INITIATOR, RECIPIENT, now);
        check(first != null && offers.cancel(INITIATOR, first.id(), now + 1), "Sender can cancel their offer");
        var second = offers.create(INITIATOR, RECIPIENT, now + 600);
        check(second != null && !second.id().equals(first.id()), "New offer has its own nonce");
        check(!offers.cancel(INITIATOR, first.id(), now + 600), "A stale cancellation cannot match a new offer");
        check(second.equals(offers.take(RECIPIENT, second.id(), now + 600)), "New offer can still be accepted");
    }

    private static void disconnectCancelsButKeepsCooldown() {
        var offers = new FamilyOffers();
        long now = 40_000;
        var outgoing = offers.create(INITIATOR, RECIPIENT, now);
        check(outgoing != null, "Create outgoing offer before disconnect");
        offers.cancelFor(INITIATOR);
        check(offers.take(RECIPIENT, outgoing.id(), now + 1) == null, "Sender disconnect cancels the offer");
        check(offers.create(INITIATOR, RECIPIENT, now + 599) == null, "Relogging cannot clear sender cooldown");
        var incoming = offers.create(INITIATOR, RECIPIENT, now + 600);
        check(incoming != null, "Request is permitted at the cooldown boundary");

        offers.cancelFor(RECIPIENT);
        check(offers.take(RECIPIENT, incoming.id(), now + 601) == null, "Recipient disconnect cancels the offer");
        check(offers.create(INITIATOR, RECIPIENT, now + 1_199) == null, "Recipient disconnect keeps sender cooldown");
        check(offers.create(INITIATOR, RECIPIENT, now + 1_200) != null, "A new offer is available after cooldown");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
