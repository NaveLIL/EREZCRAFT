package pro.erez.social.check;

import com.mojang.authlib.GameProfile;
import com.seristic.embrace.network.PlayAnimationPacket;
import com.seristic.embrace.util.InteractionRequests;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("erez_paired_check")
@EventBusSubscriber(modid = "erez_paired_check")
public final class PairedInteractionsCheck {
    private static boolean ran;

    @SubscribeEvent
    public static void verify(ServerTickEvent.Pre event) throws Exception {
        if (ran) return;
        ran = true;
        check(Files.exists(Path.of(".owned-paired-social-test")), "isolated profile");
        ServerLevel level = event.getServer().overworld();
        var floor = level.getSharedSpawnPos().offset(0, 3, 0);
        for (int x = -2; x <= 5; x++) {
            level.setBlockAndUpdate(floor.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
        }
        var corner = Vec3.atBottomCenterOf(floor.above());
        var alice = new TestPlayer(level, "HugAlice", corner);
        var bob = new TestPlayer(level, "HugBob", corner.add(2, 0, 0));
        try {
            check(alice.run("hug HugBob") == 1, "registered shortcut and invitation");
            check(bob.animationTargets.isEmpty() && alice.animationTargets.isEmpty(), "consent required");
            check(bob.messages.stream().flatMap(message -> message.getSiblings().stream())
                .map(button -> button.getStyle().getClickEvent())
                .anyMatch(click -> click != null && click.getAction() == ClickEvent.Action.RUN_COMMAND
                    && click.getValue().equals("/embrace accept hug HugAlice")), "clickable accept");
            check(alice.run("hug HugBob") == 0, "pending request is preserved");
            check(bob.run("embrace accept kiss HugAlice") == 0, "only requested action is accepted");
            check(bob.run("embrace deny HugAlice") == 1, "explicit denial");
            check(bob.run("embrace accept hug HugAlice") == 0, "denial consumes invitation");

            check(alice.run("hug HugBob") == 1, "repeat invitation");
            InteractionRequests.addRequest(alice.getUUID(), bob.getUUID(),
                ResourceLocation.fromNamespaceAndPath("embrace", "hug"), -1);
            check(bob.run("embrace accept hug HugAlice") == 0, "expiration enforced");
            check(alice.run("hug HugBob") == 1, "invitation after expiration");
            check(bob.run("embrace accept hug HugAlice") == 1, "accept on clear ground");
            check(Math.abs(alice.distanceTo(bob) - 1) < 0.01, "staging distance");
            check(alice.animationTargets.contains(alice.getUUID()) && bob.animationTargets.contains(bob.getUUID()),
                "both players receive an animation packet");
            check(bob.run("embrace accept hug HugAlice") == 0, "accept cannot replay");

            alice.place(corner);
            bob.place(corner.add(2, 0, 0));
            check(alice.run("hug HugBob") == 1, "new invitation for obstruction case");
            level.setBlockAndUpdate(floor.offset(1, 1, 0), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(floor.offset(1, 2, 0), Blocks.STONE.defaultBlockState());
            check(bob.run("embrace accept hug HugAlice") == 0, "obstructed pair rejected");
            check(alice.position().equals(corner) && bob.position().equals(corner.add(2, 0, 0)),
                "failure leaves both poses in place");
            Files.writeString(Path.of("paired-social-result.txt"),
                "PASS invitation, buttons, mismatch, denial, expiration, accept, packet, replay, obstruction\n");
        } finally {
            alice.close();
            bob.close();
            event.getServer().halt(false);
        }
    }

    private static final class TestPlayer extends ServerPlayer {
        private final List<Component> messages = new ArrayList<>();
        private final List<UUID> animationTargets = new ArrayList<>();
        private final List<ServerPlayer> registeredPlayers;

        @SuppressWarnings("unchecked")
        TestPlayer(ServerLevel level, String name, Vec3 point) throws Exception {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            connection = new ServerGamePacketListenerImpl(getServer(), new Connection(PacketFlow.SERVERBOUND), this,
                CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundSystemChatPacket chat) messages.add(chat.content());
                    if (packet instanceof ClientboundCustomPayloadPacket payload
                        && payload.payload() instanceof PlayAnimationPacket animation) {
                        animationTargets.add(animation.targetPlayer());
                    }
                }

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    send(packet);
                }
            };
            place(point);
            level.addNewPlayer(this);
            var players = PlayerList.class.getDeclaredField("players");
            players.setAccessible(true);
            registeredPlayers = (List<ServerPlayer>) players.get(getServer().getPlayerList());
            registeredPlayers.add(this);
        }

        void place(Vec3 position) {
            setPos(position.x, position.y, position.z);
            setOnGround(true);
        }

        int run(String command) throws Exception {
            return getServer().getCommands().getDispatcher().execute(command, createCommandSourceStack());
        }

        void close() {
            serverLevel().removePlayerImmediately(this, RemovalReason.DISCARDED);
            registeredPlayers.remove(this);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Paired interaction check failed: " + message);
    }
}
