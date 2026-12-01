package pro.erez.familyplanning;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

final class FamilyBallGame {
    private record Round(UUID player, long expires, long tossAt, BlockPos dropped) {}
    private final Map<UUID, Round> games = new HashMap<>();

    void start(FamilyChild child, ServerPlayer player) {
        if (!child.canPlayBall()) return;
        long now = player.server.overworld().getGameTime();
        games.put(child.getUUID(), new Round(player.getUUID(), now + 1200, now + 10, null));
        player.sendSystemMessage(FamilyPlanning.msg("child.ball.start"));
    }

    void impact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof Snowball ball) || !(ball.getOwner() instanceof ServerPlayer player)) return;
        if (event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof FamilyChild child
                && games.containsKey(child.getUUID()) && child.canPlayBall() && FamilyPlanning.canCare(player, child.getUUID())) {
            receive(child, player, null);
            ball.discard();
            event.setCanceled(true);
        }
        if (event.getRayTraceResult() instanceof BlockHitResult hit) {
            BlockPos drop = hit.getBlockPos().relative(hit.getDirection());
            for (UUID id : games.keySet()) {
                if (player.serverLevel().getEntity(id) instanceof FamilyChild child && child.canPlayBall()
                        && FamilyPlanning.canCare(player, id) && child.distanceToSqr(drop.getCenter()) < 16
                        && child.distanceToSqr(player) <= 100 && child.seekBall(player, drop)) {
                    receive(child, player, drop);
                    break;
                }
            }
        }
    }

    private void receive(FamilyChild child, ServerPlayer player, BlockPos dropped) {
        Round round = games.get(child.getUUID());
        long now = player.server.overworld().getGameTime();
        games.put(child.getUUID(), new Round(player.getUUID(), round.expires(), now + 12, dropped));
    }

    void tick(MinecraftServer server, FamilyChildren children) {
        long now = server.overworld().getGameTime();
        var iterator = games.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            FamilyChild child = children.live(entry.getKey());
            var round = entry.getValue();
            var player = server.getPlayerList().getPlayer(round.player());
            if (child == null || player == null || player.isSpectator() || !player.isAlive() || !child.canPlayBall()
                    || child.level() != player.level() || child.distanceToSqr(player) > 100
                    || !FamilyPlanning.canCare(player, entry.getKey()) || now >= round.expires()) {
                iterator.remove();
                continue;
            }
            if (now < round.tossAt() || round.dropped() != null
                    && child.distanceToSqr(round.dropped().getCenter()) > 2.25) continue;
            var level = (ServerLevel) child.level();
            var ball = new Snowball(level, child);
            ball.setItem(new ItemStack(Items.SLIME_BALL));
            Vec3 point = player.getEyePosition().subtract(ball.position());
            ball.shoot(point.x, point.y + 0.1 * point.horizontalDistance(), point.z, .85F, 0);
            child.swing(InteractionHand.MAIN_HAND);
            level.addFreshEntity(ball);
            entry.setValue(new Round(round.player(), round.expires(), Long.MAX_VALUE, null));
        }
    }

    void clear() { games.clear(); }
}
