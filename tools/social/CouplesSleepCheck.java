package pro.erez.social.check;

import com.linceros.couplesmod.attachment.RelationshipData;
import com.linceros.couplesmod.init.CouplesAttachments;
import com.linceros.couplesmod.network.SyncRelationshipPacket;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("erez_couples_sleep_check")
@EventBusSubscriber(modid = "erez_couples_sleep_check")
public final class CouplesSleepCheck {
    private static final Path REPORT = Path.of("couples-sleep-result.txt");
    private static final Map<UUID, Integer> packets = new HashMap<>();
    private static ServerPlayer alice;
    private static ServerPlayer bob;
    private static BlockPos firstBed;
    private static BlockPos nearBed;
    private static BlockPos farBed;
    private static int phase;

    @SubscribeEvent
    public static void beforeTick(ServerTickEvent.Pre event) throws Exception {
        var server = event.getServer();
        var level = server.overworld();
        if (phase == 0) {
            check(Files.exists(Path.of(".owned-couples-sleep")), "Isolated world");
            level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE).set(50, server);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            var spawn = level.getSharedSpawnPos();
            firstBed = bed(level, spawn.offset(0, 2, 0));
            nearBed = bed(level, firstBed.offset(3, 0, 0));
            farBed = bed(level, firstBed.offset(14, 0, 0));
            alice = player(level, firstBed, new UUID(1, 0), "SleepAlice");
            bob = player(level, nearBed, new UUID(2, 0), "SleepBob");
            link(alice, bob, 4);
            link(bob, alice, 7);
            night(level);
            sleep(alice, firstBed);
            sleep(bob, nearBed);
        } else if (phase == 1) {
            if (Files.exists(Path.of(".baseline"))) {
                check(!alice.isSleeping() && !bob.isSleeping(), "Vanilla woke both players");
                check(count(alice) == 4 && count(bob) == 7, "Original handler misses the night");
                Files.writeString(REPORT, "PASS baseline reproduced\n");
                server.halt(false);
                phase = 99;
                return;
            }
            verifyMorning(level, 5, 8);
            check(packets.getOrDefault(alice.getUUID(), 0) == 1 && packets.getOrDefault(bob.getUUID(), 0) == 1,
                    "One relationship sync per player");
            night(level);
            sleep(alice, firstBed);
        } else if (phase == 2) {
            verifyMorning(level, 5, 8);
            night(level);
            sleep(alice, firstBed);
            sleep(bob, farBed);
        } else if (phase == 3) {
            verifyMorning(level, 5, 8);
            night(level);
            sleep(alice, firstBed);
            sleep(bob, nearBed);
            alice.stopSleepInBed(true, true);
            bob.stopSleepInBed(true, true);
            check(count(alice) == 5 && count(bob) == 8, "Leaving beds early does not count");
            sleep(bob, nearBed);
            sleep(alice, firstBed);
        } else if (phase == 4) {
            verifyMorning(level, 6, 9);
            check(packets.getOrDefault(alice.getUUID(), 0) == 2 && packets.getOrDefault(bob.getUUID(), 0) == 2,
                    "Exactly one additional sync per player the next night");
            Files.writeString(REPORT, "PASS adjacent beds, actual dawn, single sleeper, distant partner, early exit, second night, packet sync\n");
            server.halt(false);
        }
        phase++;
    }

    private static void night(ServerLevel level) {
        level.setDayTime((level.getDayTime() / 24000) * 24000 + 16000);
        level.updateSkyBrightness();
        check(!level.isDay(), "Night skylight cached");
    }

    private static BlockPos bed(ServerLevel level, BlockPos pos) {
        for (BlockPos part : new BlockPos[]{pos, pos.north()}) {
            level.setBlockAndUpdate(part.below(), Blocks.STONE.defaultBlockState());
        }
        var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        level.setBlockAndUpdate(pos, state.setValue(BedBlock.PART, BedPart.FOOT));
        level.setBlockAndUpdate(pos.north(), state.setValue(BedBlock.PART, BedPart.HEAD));
        return pos.north();
    }

    @SuppressWarnings("unchecked")
    private static ServerPlayer player(ServerLevel level, BlockPos bed, UUID id, String name) throws Exception {
        var server = level.getServer();
        var profile = new GameProfile(id, name);
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        player.connection = new ServerGamePacketListenerImpl(server, connection, player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {
                if (packet instanceof ClientboundCustomPayloadPacket payload
                        && payload.payload() instanceof SyncRelationshipPacket) {
                    packets.merge(id, 1, Integer::sum);
                }
            }

            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                send(packet);
            }
        };
        player.setPos(bed.getX() + 0.5, bed.getY() + 0.5, bed.getZ() + 0.5);
        level.addNewPlayer(player);
        Field records = PlayerList.class.getDeclaredField("playersByUUID");
        records.setAccessible(true);
        ((Map<UUID, ServerPlayer>) records.get(server.getPlayerList())).put(id, player);
        return player;
    }

    private static void sleep(ServerPlayer player, BlockPos bed) throws Exception {
        player.setPos(bed.getX() + 0.5, bed.getY() + 0.5, bed.getZ() + 0.5);
        player.startSleeping(bed);
        Field counter = Player.class.getDeclaredField("sleepCounter");
        counter.setAccessible(true);
        counter.setInt(player, 100);
        player.serverLevel().updateSleepingPlayerList();
    }

    private static void link(ServerPlayer player, ServerPlayer partner, int nights) {
        player.setData(CouplesAttachments.RELATIONSHIP, new RelationshipData(
                RelationshipData.Status.MARRIED, java.util.Optional.of(partner.getUUID()),
                3, 25, 0, 0, 0, 2, 1, nights));
    }

    private static int count(ServerPlayer player) {
        var data = player.getData(CouplesAttachments.RELATIONSHIP);
        check(data.xp() == 25 && data.level() == 3 && data.kisses() == 2 && data.gifts() == 1,
                "Other relationship statistics preserved");
        return data.sharedBeds();
    }

    private static void verifyMorning(ServerLevel level, int expectedAlice, int expectedBob) {
        check(!alice.isSleeping() && !bob.isSleeping() && level.isDay(), "Actual vanilla morning");
        check(count(alice) == expectedAlice && count(bob) == expectedBob, "Expected counters on both players");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Couples sleep case " + phase + ": " + message);
    }
}
