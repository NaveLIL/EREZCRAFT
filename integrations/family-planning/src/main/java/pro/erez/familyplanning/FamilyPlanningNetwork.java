package pro.erez.familyplanning;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import pro.erez.familyplanning.client.FamilyCradleClient;
import pro.erez.familyplanning.client.FamilyPlanningClient;
import pro.erez.familyplanning.client.FamilyChildScreen;
import pro.erez.familyplanning.client.FamilyStatusScreen;

final class FamilyPlanningNetwork {
    private FamilyPlanningNetwork() {}

    record Appearance(int stage) implements CustomPacketPayload {
        private static final Type<Appearance> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "appearance"));
        private static final StreamCodec<FriendlyByteBuf, Appearance> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, Appearance::stage, Appearance::new);

        @Override
        public Type<Appearance> type() {
            return TYPE;
        }
    }

    record CradleView(long position, boolean occupied) implements CustomPacketPayload {
        private static final Type<CradleView> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "cradle_view"));
        private static final StreamCodec<FriendlyByteBuf, CradleView> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, CradleView::position, ByteBufCodecs.BOOL, CradleView::occupied, CradleView::new);

        @Override
        public Type<CradleView> type() {
            return TYPE;
        }
    }

    record PartnerAppearance(UUID subject, int stage) implements CustomPacketPayload {
        private static final Type<PartnerAppearance> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "partner_appearance"));
        private static final StreamCodec<FriendlyByteBuf, PartnerAppearance> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PartnerAppearance::subject, ByteBufCodecs.VAR_INT, PartnerAppearance::stage,
            PartnerAppearance::new);

        @Override
        public Type<PartnerAppearance> type() {
            return TYPE;
        }
    }

    record PartnerName(UUID id, String name) implements CustomPacketPayload {
        private static final Type<PartnerName> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(FamilyPlanning.ID, "partner_name"));
        private static final StreamCodec<FriendlyByteBuf, PartnerName> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PartnerName::id, ByteBufCodecs.STRING_UTF8, PartnerName::name, PartnerName::new);

        @Override
        public Type<PartnerName> type() {
            return TYPE;
        }
    }

    record ChildSkin(int entity, UUID child, ChildPanel.Skin skin) implements CustomPacketPayload {
        private static final Type<ChildSkin> TYPE = new Type<>(ChildPanel.Skin.CUSTOM_CHANNEL);
        private static final StreamCodec<FriendlyByteBuf, ChildSkin> CODEC = StreamCodec.of((buffer, packet) -> {
            buffer.writeVarInt(packet.entity());
            buffer.writeUUID(packet.child());
            buffer.writeEnum(packet.skin());
        }, buffer -> new ChildSkin(buffer.readVarInt(), buffer.readUUID(), buffer.readEnum(ChildPanel.Skin.class)));

        @Override public Type<ChildSkin> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional()
            .playToClient(Appearance.TYPE, Appearance.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyPlanningClient.accept(packet.stage())))
            .playToClient(PartnerAppearance.TYPE, PartnerAppearance.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyPlanningClient.acceptPartner(packet.subject(), packet.stage())))
            .playToClient(PartnerName.TYPE, PartnerName.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyPlanningClient.acceptPartnerName(packet.id(), packet.name())))
            .playToClient(ChildPanel.View.TYPE, ChildPanel.View.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyChildScreen.accept(packet)))
            .playToClient(ChildSkin.TYPE, ChildSkin.CODEC,
                (packet, context) -> context.enqueueWork(() ->
                    FamilyPlanningClient.acceptChildSkin(packet.entity(), packet.child(), packet.skin())))
            .playToClient(FamilyStatusView.TYPE, FamilyStatusView.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyStatusScreen.accept(packet)))
            .playToServer(ChildPanel.Input.TYPE, ChildPanel.Input.CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) FamilyPlanning.panelInput(player, packet);
                }))
            .playToClient(CradleView.TYPE, CradleView.CODEC,
                (packet, context) -> context.enqueueWork(() -> FamilyCradleClient.accept(packet.position(), packet.occupied())));
    }

    static void send(ServerPlayer player, int stage) {
        if (player.connection.hasChannel(Appearance.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Appearance(stage));
        }
    }

    static boolean sendPartner(ServerPlayer player, UUID subject, int stage) {
        if (!player.connection.hasChannel(PartnerAppearance.TYPE)) return false;
        PacketDistributor.sendToPlayer(player, new PartnerAppearance(subject, stage));
        return true;
    }

    static boolean knowsPartnerName(ServerPlayer player) {
        return player.connection.hasChannel(PartnerName.TYPE);
    }

    static void sendPartnerName(ServerPlayer player, PartnerName name) {
        PacketDistributor.sendToPlayer(player, name);
    }

    static void sendCradle(ServerPlayer player, long position, boolean occupied) {
        if (player.connection.hasChannel(CradleView.TYPE)) {
            PacketDistributor.sendToPlayer(player, new CradleView(position, occupied));
        }
    }

    static boolean hasChildPanel(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(ChildPanel.View.TYPE);
    }

    static void sendChildPanel(ServerPlayer player, ChildPanel.View view) {
        if (hasChildPanel(player)) {
            PacketDistributor.sendToPlayer(player, knowsChildSkins(player) ? view : view.withSkin(view.skin().legacy()));
        }
    }

    private static boolean knowsChildSkins(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(ChildSkin.TYPE);
    }

    static void sendChildSkin(ServerPlayer player, FamilyChild child) {
        if (knowsChildSkins(player)) {
            PacketDistributor.sendToPlayer(player, new ChildSkin(child.getId(), child.getUUID(), child.skin()));
        }
    }

    static boolean hasFamilyStatus(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(FamilyStatusView.TYPE);
    }

    static void sendFamilyStatus(ServerPlayer player, FamilyStatusView view) {
        if (hasFamilyStatus(player)) PacketDistributor.sendToPlayer(player, view);
    }
}
