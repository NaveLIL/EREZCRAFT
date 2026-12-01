package pro.erez.interstice.fauna;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.gear.ExpeditionTrials;
import pro.erez.interstice.geometry.GeometryProfiles;
import pro.erez.interstice.ocean.ToxinHullOcclusion;
import pro.erez.interstice.tide.TideManager;
import pro.erez.interstice.tide.TideState;
import pro.erez.interstice.worldgen.IslandWorld;

public final class LowerSeaFauna {
    public static final String MAYACHNAYA_LOG = "observations/lumenella_mayachnaya";
    public static final String ANCHOR_LOG = "observations/lumenella_anchor";
    public static final String OBSERVED = "observed";
    static final double SCHOOL_RADIUS = 1.9;
    static final double SCHOOL_HEIGHT = 1.05;
    static final double OBSERVER_DISTANCE = 56;
    private static final double JOURNAL_DISTANCE = 28;
    private static final ResourceLocation FRAMED_GLASS = ResourceLocation.fromNamespaceAndPath("create", "framed_glass");
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Interstice.ID);
    public static final DeferredHolder<EntityType<?>, EntityType<LumenellaSchool>> LUMENELLA =
            ENTITIES.register("lumenella_school", () -> EntityType.Builder
                    .<LumenellaSchool>of(LumenellaSchool::new, MobCategory.MISC)
                    .sized((float) (2 * SCHOOL_RADIUS), (float) SCHOOL_HEIGHT)
                    .clientTrackingRange(7).updateInterval(3).build("interstice:lumenella_school"));
    public static final DeferredHolder<EntityType<?>, EntityType<Rimacaris>> RIMACARIS =
            ENTITIES.register("rimacaris", () -> EntityType.Builder.<Rimacaris>of(Rimacaris::new, MobCategory.MISC)
                    .sized(.65F, .30F).clientTrackingRange(5).updateInterval(3).build("interstice:rimacaris"));
    public static final DeferredHolder<EntityType<?>, EntityType<Veloraja>> VELORAJA =
            ENTITIES.register("veloraja", () -> EntityType.Builder.<Veloraja>of(Veloraja::new, MobCategory.MISC)
                    .sized(6.3F, .8F).clientTrackingRange(9).updateInterval(2).build("interstice:veloraja"));

    enum Habitat {
        GALLERY(new Vec3(30.5, 24.8, 136.5), new Vec3(30.5, 28.3, 152.5), MAYACHNAYA_LOG, null),
        MAYACHNAYA(new Vec3(41.5, 25.0, 237.5), new Vec3(35.5, 32.0, 225.5), MAYACHNAYA_LOG, new BlockPos(24, 36, 225)),
        ANCHOR(new Vec3(251.5, 25.0, 1296.5), new Vec3(231.5, 32.0, 1294.5), ANCHOR_LOG, new BlockPos(213, 39, 1289));

        final Vec3 refuge;
        final Vec3 feedingGround;
        final AABB envelope;
        final String journalEntry;
        final BlockPos scaleLedge;

        Habitat(Vec3 refuge, Vec3 feedingGround, String journalEntry, BlockPos scaleLedge) {
            this.refuge = refuge;
            this.feedingGround = feedingGround;
            this.envelope = new AABB(refuge, feedingGround).inflate(5, 4, 5);
            this.journalEntry = journalEntry;
            this.scaleLedge = scaleLedge;
        }

        Vec3 destination(TideState tide) {
            double migration = switch (tide.phase()) {
                case CALM -> 0;
                case WARNING -> .35 * tide.progress();
                case SURGE -> .35 + .65 * Math.min(1, 2 * tide.progress());
                case EBB -> 1 - tide.progress();
            };
            return refuge.lerp(feedingGround, migration);
        }

        boolean hasObserver(ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && player.isAlive() &&
                        player.distanceToSqr(feedingGround) <= OBSERVER_DISTANCE * OBSERVER_DISTANCE) return true;
            }
            return false;
        }
    }

    private LowerSeaFauna() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        NeoForge.EVENT_BUS.addListener(LowerSeaFauna::tick);
    }

    private static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().getLevel(IslandWorld.TENSION_WORLD);
        if (level == null || level.getGameTime() % 80 != 0 || !StrongRealmFauna.isV6(level)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;

        TideState tide = TideManager.getState(event.getServer());
        Rimacaris.spawnAtOccupiedShores(level);
        Veloraja.approach(level, tide);
        for (Habitat habitat : Habitat.values()) {
            if (!habitat.hasObserver(level) || !StrongRealmFauna.loadedBox(level, habitat.envelope)
                    || !level.getEntitiesOfClass(LumenellaSchool.class, habitat.envelope,
                            school -> school.isAlive() && school.habitat() == habitat).isEmpty()) continue;
            Vec3 start = habitat.destination(tide);
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && player.distanceToSqr(start) < 36) {
                    start = habitat.refuge;
                    break;
                }
            }
            if (!isSwimmable(level, start)) continue;
            var school = LUMENELLA.get().create(level);
            if (school == null) continue;
            school.assign(habitat, start);
            level.addFreshEntity(school);
        }
    }

    static boolean isSwimmable(ServerLevel level, Vec3 at) {
        var bounds = new AABB(at.x - SCHOOL_RADIUS, at.y, at.z - SCHOOL_RADIUS,
                at.x + SCHOOL_RADIUS, at.y + SCHOOL_HEIGHT, at.z + SCHOOL_RADIUS);
        if (!level.getWorldBorder().isWithinBounds(bounds) || !StrongRealmFauna.loadedBox(level, bounds)) return false;
        if (at.y >= GeometryProfiles.get(level).lowerSeaTop() - 6
                && ToxinHullOcclusion.dry(level, at.x, at.y + .4, at.z)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (!chunk.getBlockState(pos).is(Interstice.HEAVY_BLOCK.get()) || !chunk.getFluidState(pos).isSource()) return false;
        }
        return true;
    }

    /** Record only a nearby school that the reader is actually looking at. */
    public static void observe(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!StrongRealmFauna.isV6(level) || player.isSpectator() || !player.isAlive()) return;
        var start = player.getEyePosition();
        var look = player.getViewVector(1);
        var candidates = level.getEntitiesOfClass(LumenellaSchool.class, player.getBoundingBox().inflate(JOURNAL_DISTANCE),
                school -> school.isAlive() && school.habitat() != null);
        for (LumenellaSchool school : candidates.stream().sorted(Comparator.comparingDouble(player::distanceToSqr)).toList()) {
            var target = school.position().add(0, .4, 0);
            var offset = target.subtract(start);
            String entry = school.habitat().journalEntry;
            if (offset.lengthSqr() > JOURNAL_DISTANCE * JOURNAL_DISTANCE || offset.normalize().dot(look) < .88
                    || ExpeditionTrials.completed(player, entry) || !visible(level, start, target)) continue;
            ExpeditionTrials.award(player, entry, OBSERVED);
            player.displayClientMessage(Component.translatable("message.interstice.lumenella_observed"), true);
            return;
        }
    }

    static boolean visible(ServerLevel level, Vec3 start, Vec3 end) {
        return BlockGetter.traverseBlocks(start, end, level, (world, pos) -> {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return false;
            return blocksSight(world, pos, chunk.getBlockState(pos), start, end) ? false : null;
        }, ignored -> true);
    }

    public static boolean blocksSight(BlockGetter world, BlockPos pos, BlockState state, Vec3 start, Vec3 end) {
        // These are the transparent materials already used on M1. Tinted glass stays opaque.
        return !state.isAir() && !state.is(Blocks.GLASS) && !state.is(Blocks.GLASS_PANE)
                && !BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(FRAMED_GLASS)
                && state.getCollisionShape(world, pos).clip(start, end, pos) != null;
    }
}
