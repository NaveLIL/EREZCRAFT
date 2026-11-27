package pro.erez.homedefense;

import com.hbm.blockentity.bomb.BlockEntityLaunchPadBase;
import com.hbm.entity.missile.EntityMissileAntiBallistic;
import com.hbm.entity.missile.EntityMissileBaseNT;
import com.hbm.entity.missile.EntityMissileStealth;
import com.hbm.entity.projectile.EntityShrapnel;
import com.hbm.items.ModItems;
import com.mojang.logging.LogUtils;
import net.minecraft.core.particles.ParticleTypes;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Keeps a launcher-issued NTM interceptor bound to its one authorized in-game target. */
final class ManagedInterceptor {
    static final String TARGET_ID = "erez_home_defense_target";
    private static final String MIN_TARGET_Y = "erez_home_defense_min_target_y";
    private static final int MAX_ACTIVE_PER_LEVEL = 64;
    private static final ThreadLocal<Launch> LAUNCH = new ThreadLocal<>();
    private static final ThreadLocal<Tick> TICK = new ThreadLocal<>();
    private static final Map<ServerLevel, Map<UUID, ActiveShot>> ACTIVE = new IdentityHashMap<>();

    private static final class Launch {
        final ServerLevel level;
        final EntityMissileBaseNT target;
        final int minTargetY;
        EntityMissileAntiBallistic interceptor;

        Launch(ServerLevel level, EntityMissileBaseNT target, int minTargetY) {
            this.level = level;
            this.target = target;
            this.minTargetY = minTargetY;
        }
    }

    private record Tick(EntityMissileAntiBallistic interceptor, EntityMissileBaseNT target, boolean targetShotDown) {}

    private record ActiveShot(EntityMissileAntiBallistic interceptor, UUID targetId) {}

    private ManagedInterceptor() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ManagedInterceptor::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(ManagedInterceptor::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ManagedInterceptor::beforeTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManagedInterceptor::afterTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ManagedInterceptor::protectAgainstInterceptionBlast);
        NeoForge.EVENT_BUS.addListener(ManagedInterceptor::expireFailedJoins);
        NeoForge.EVENT_BUS.addListener(ManagedInterceptor::serverStopping);
    }

    static boolean isEngaged(ServerLevel level, UUID targetId) {
        var active = ACTIVE.get(level);
        if (active == null) return false;
        for (var shot : active.values()) {
            if (shot.targetId().equals(targetId) && live(level, shot.interceptor())) return true;
        }
        return false;
    }

    static boolean launch(ServerLevel level, BlockEntityLaunchPadBase pad, EntityMissileBaseNT target, int minTargetY) {
        if (!level.getServer().isSameThread() || pad.getLevel() != level || pad.isRemoved()
                || target.level() != level || !target.isAlive() || target instanceof EntityMissileStealth
                || target.getY() < minTargetY
                || !pad.getItem(BlockEntityLaunchPadBase.SLOT_MISSILE).is(ModItems.MISSILE_ANTI_BALLISTIC.get())
                || !pad.canLaunch() || LAUNCH.get() != null) return false;
        var active = ACTIVE.get(level);
        if ((active != null && active.size() >= MAX_ACTIVE_PER_LEVEL) || isEngaged(level, target.getUUID())) return false;
        var launch = new Launch(level, target, minTargetY);
        LAUNCH.set(launch);
        try {
            return pad.sendCommandEntity(target) && launch.interceptor != null
                    && live(level, launch.interceptor);
        } finally {
            if (launch.interceptor != null && !live(level, launch.interceptor)) untrack(level, launch.interceptor);
            LAUNCH.remove();
        }
    }

    private static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof EntityShrapnel shrapnel) {
            Tick tick = TICK.get();
            if (!event.loadedFromDisk() && tick != null && tick.targetShotDown() && level == tick.target().level()
                    && shrapnel.position().distanceToSqr(tick.target().position()) <= 4.0) event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof EntityMissileAntiBallistic interceptor)) return;
        var saved = interceptor.getPersistentData();
        Launch launch = LAUNCH.get();
        if (!event.loadedFromDisk() && launch != null && launch.interceptor == null && level == launch.level
                && interceptor.tracking == launch.target) {
            saved.putUUID(TARGET_ID, launch.target.getUUID());
            saved.putInt(MIN_TARGET_Y, launch.minTargetY);
            launch.interceptor = interceptor;
        }
        if (!saved.hasUUID(TARGET_ID)) return;
        var active = ACTIVE.computeIfAbsent(level, ignored -> new HashMap<>());
        if (active.size() >= MAX_ACTIVE_PER_LEVEL || active.containsKey(interceptor.getUUID())) {
            event.setCanceled(true);
            return;
        }
        active.put(interceptor.getUUID(), new ActiveShot(interceptor, saved.getUUID(TARGET_ID)));
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof EntityMissileAntiBallistic interceptor) untrack(level, interceptor);
    }

    private static void untrack(ServerLevel level, EntityMissileAntiBallistic interceptor) {
        var active = ACTIVE.get(level);
        if (active == null) return;
        var shot = active.get(interceptor.getUUID());
        if (shot != null && shot.interceptor() == interceptor) active.remove(interceptor.getUUID());
        if (active.isEmpty()) ACTIVE.remove(level);
    }

    private static boolean live(ServerLevel level, EntityMissileAntiBallistic interceptor) {
        return interceptor.isAlive() && level.getEntity(interceptor.getUUID()) == interceptor;
    }

    private static void expireFailedJoins(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        ACTIVE.entrySet().removeIf(entry -> {
            ServerLevel level = entry.getKey();
            if (level.getServer() != event.getServer()) return false;
            entry.getValue().values().removeIf(shot -> !live(level, shot.interceptor()));
            return entry.getValue().isEmpty();
        });
    }

    private static void serverStopping(ServerStoppingEvent event) {
        ACTIVE.keySet().removeIf(level -> level.getServer() == event.getServer());
    }

    private static void beforeTick(EntityTickEvent.Pre event) {
        // A later listener can cancel Pre, in which case Minecraft never fires Post.
        if (TICK.get() != null) TICK.remove();
        if (!(event.getEntity() instanceof EntityMissileAntiBallistic interceptor)
                || !(interceptor.level() instanceof ServerLevel level)) return;
        var saved = interceptor.getPersistentData();
        if (!saved.hasUUID(TARGET_ID)) return;

        if (!(level.getEntity(saved.getUUID(TARGET_ID)) instanceof EntityMissileBaseNT target)
                || target instanceof EntityMissileStealth || !target.isAlive()
                || !saved.contains(MIN_TARGET_Y, Tag.TAG_INT) || target.getY() < saved.getInt(MIN_TARGET_Y)) {
            interceptor.discard();
            event.setCanceled(true);
            return;
        }

        // NTM does not save the runtime tracking reference. Its default fallback acquires arbitrary missiles.
        interceptor.tracking = target;
        if (interceptor.tickCount >= 8 && interceptor.velocity < 7.5D) {
            interceptor.velocity = Math.min(7.5D, interceptor.velocity + 0.35D);
        }
        TICK.set(new Tick(interceptor, target, false));
        if (interceptor.tickCount >= 8 && interceptor.distanceToSqr(target) <= 100.0D) {
            interceptor.discard();
            try {
                target.hurt(level.damageSources().generic(), 128F);
                level.sendParticles(ParticleTypes.FLASH, target.getX(), target.getY(), target.getZ(), 1, 0, 0, 0, 0);
            } finally {
                TICK.remove();
            }
            event.setCanceled(true);
        }
    }

    private static void afterTick(EntityTickEvent.Post event) {
        Tick tick = TICK.get();
        if (tick != null && event.getEntity() == tick.interceptor()) {
            var interceptor = tick.interceptor();
            if (interceptor.isAlive() && interceptor.tickCount >= 8 && interceptor.tickCount <= 41) {
                interceptor.setDeltaMovement(tick.target().position().subtract(interceptor.position()).normalize().scale(1.5D));
            }
            TICK.remove();
        }
    }

    private static void protectAgainstInterceptionBlast(ExplosionEvent.Detonate event) {
        Tick tick = TICK.get();
        if (tick == null) return;
        var interceptor = tick.interceptor();
        var explosion = event.getExplosion();
        // NTM discards the entity immediately before a source-less explosion at its exact location.
        if (event.getLevel() != interceptor.level() || !interceptor.isRemoved()
                || explosion.getDirectSourceEntity() != null) return;
        if (tick.target().isRemoved() && explosion.radius() == 5.0F
                && explosion.center().equals(tick.target().position())) {
            // Destruction of the assigned missile creates a second blast and then spawns live shrapnel.
            TICK.set(new Tick(interceptor, tick.target(), true));
            LogUtils.getLogger().info("EREZ PVO confirmed intercept: target={} pos={} interceptor={}",
                    tick.target().getUUID(), tick.target().position(), interceptor.getUUID());
            event.getAffectedBlocks().clear();
            event.getAffectedEntities().clear();
        } else if (explosion.center().equals(interceptor.position())
                && (explosion.radius() == 15.0F || explosion.radius() == 20.0F)) {
            event.getAffectedBlocks().clear();
            event.getAffectedEntities().removeIf(entity -> entity != tick.target());
        }
    }
}
