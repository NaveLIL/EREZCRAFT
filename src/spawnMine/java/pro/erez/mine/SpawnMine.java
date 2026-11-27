package pro.erez.mine;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.mine.MineCyclePolicy.Deposit;
import pro.erez.mine.MineCyclePolicy.Horizon;
import pro.erez.mine.MineCyclePolicy.Journal;
import pro.erez.mine.MineCyclePolicy.Phase;
import pro.erez.mine.MineCyclePolicy.Window;

@Mod(value = SpawnMine.ID, dist = Dist.DEDICATED_SERVER)
public final class SpawnMine {
    public static final String ID = "erez_spawn_mine";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm z");
    private static final ResourceLocation WRENCH = ResourceLocation.parse("create:wrench");
    private final Map<Horizon, RuntimeLevel> levels = new EnumMap<>(Horizon.class);
    private ServerLevel world;
    private SpawnMinePlan plan;
    private MineSave state;

    public SpawnMine() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::started);
        bus.addListener(this::stopping);
        bus.addListener(this::tick);
        bus.addListener(this::commands);
        bus.addListener(this::breaking);
        bus.addListener(this::placing);
        bus.addListener(this::explosion);
        bus.addListener(this::piston);
        bus.addListener(this::toolUse);
        bus.addListener(this::bucketUse);
    }

    private void started(ServerStartedEvent event) {
        var server = event.getServer();
        var path = server.getWorldPath(LevelResource.ROOT).resolve(ID + ".json");
        if (!Files.isRegularFile(path)) return;
        try {
            var candidate = SpawnMinePlan.load(path);
            var ready = new EnumMap<Horizon, RuntimeLevel>(Horizon.class);
            candidate.levels().forEach((horizon, site) -> ready.put(horizon, new RuntimeLevel(horizon, site)));
            world = server.overworld();
            plan = candidate;
            state = world.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MineSave::new, MineSave::load), ID);
            levels.putAll(ready);
        } catch (Exception failure) {
            LogUtils.getLogger().error("Could not load the spawn mine. No refills are active.", failure);
        }
    }

    private void stopping(ServerStoppingEvent event) {
        if (world == null || world.getServer() != event.getServer()) return;
        levels.clear();
        state = null;
        plan = null;
        world = null;
    }

    private void tick(ServerTickEvent.Post event) {
        if (world == null || state == null || world.getServer() != event.getServer()) return;
        var now = Instant.now();
        boolean reserved = false;
        for (var entry : levels.entrySet()) {
            var horizon = entry.getKey();
            var runtime = entry.getValue();
            try {
                reserved |= advance(horizon, runtime, now, !reserved);
            } catch (Exception failure) {
                if (runtime.phase != Phase.FAULT) {
                    LogUtils.getLogger().error("Spawn mine horizon {} stopped", horizon, failure);
                }
                runtime.phase = Phase.FAULT;
                state.update(horizon, state.journal(horizon).markFault());
            }
        }
    }

    private boolean advance(Horizon horizon, RuntimeLevel runtime, Instant now, boolean canWrite) {
        var active = state.enabled(horizon);
        var site = runtime.site;
        var schedule = runtime.schedule(plan.displayZone(), now);
        var occupied = world.players().stream().anyMatch(player -> player.isAlive() && !player.isSpectator()
            && runtime.withdrawal.intersects(player.getBoundingBox()));
        var step = MineCyclePolicy.next(horizon, schedule, state.journal(horizon), now, active, occupied,
            canWrite && site.deposit().chunksLoaded(world) && site.gateLoaded(world),
            () -> runtime.exhausted(world, schedule.began().getEpochSecond(), plan.seed()));
        state.update(horizon, step.journal());
        var open = step.phase().admitsMining();
        if (!trySetGate(site, open)) {
            runtime.phase = step.hasWrites() ? Phase.CLEARING : step.phase();
            return false;
        }
        runtime.phase = step.phase();
        if (!step.hasWrites()) return false;

        var placements = runtime.placement(step.journal().pendingSession(), plan.seed());
        var position = new BlockPos.MutableBlockPos();
        for (int index = step.from(); index < step.until(); index++) {
            at(site.deposit().low(), placements, index, position);
            var stateHere = world.getBlockState(position);
            if (!stateHere.isAir() && !runtime.allowed.contains(stateHere.getBlock())) {
                throw new IllegalStateException("Unrecognized block in the mine refill volume at " + position);
            }
        }
        for (int index = step.from(); index < step.until(); index++) {
            at(site.deposit().low(), placements, index, position);
            var desired = runtime.blocks.get(placements.block(index)).defaultBlockState();
            if (world.getBlockState(position) != desired && !world.setBlock(position, desired, Block.UPDATE_ALL)) {
                throw new IllegalStateException("Could not restore mine block " + position);
            }
        }
        state.update(horizon, step.applied(horizon));
        return true;
    }

    private static void at(BlockPos base, Deposit stock, int ordinal, BlockPos.MutableBlockPos result) {
        result.set(base.getX() + stock.x(ordinal), base.getY() + stock.y(ordinal), base.getZ() + stock.z(ordinal));
    }

    private boolean trySetGate(SpawnMinePlan.Level site, boolean open) {
        if (!site.gateLoaded(world)) return false;
        var wanted = open ? Blocks.AIR.defaultBlockState() : site.gateMaterial().defaultBlockState();
        boolean needsChange = false;
        for (BlockPos pos : site.gate()) {
            var existing = world.getBlockState(pos);
            if (!existing.isAir() && !existing.is(site.gateMaterial())) {
                throw new IllegalStateException("Mine gate contains an unexpected block at " + pos);
            }
            needsChange |= existing != wanted;
        }
        if (!needsChange) return true;
        if (!open && world.players().stream().anyMatch(player -> !player.isSpectator()
                && site.gate().stream().anyMatch(pos -> new AABB(pos).intersects(player.getBoundingBox())))) return false;
        for (BlockPos pos : site.gate()) {
            if (world.getBlockState(pos) != wanted && !world.setBlock(pos, wanted, Block.UPDATE_ALL)) {
                throw new IllegalStateException("Mine gate could not change at " + pos);
            }
        }
        return true;
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mine").executes(c -> status(c.getSource())));
        var admin = Commands.literal("erezmineadmin").requires(source -> source.hasPermission(4))
            .then(Commands.literal("status").executes(c -> status(c.getSource())));
        for (var horizon : Horizon.values()) {
            admin.then(Commands.literal(horizon.name().toLowerCase(java.util.Locale.ROOT))
                .then(Commands.literal("enable").executes(c -> toggle(c.getSource(), horizon, true)))
                .then(Commands.literal("disable").executes(c -> toggle(c.getSource(), horizon, false))));
        }
        event.getDispatcher().register(admin);
    }

    private int status(CommandSourceStack source) {
        if (state == null) {
            source.sendSystemMessage(Component.literal("Автошахта закрыта."));
            return 0;
        }
        var current = Instant.now();
        levels.forEach((horizon, runtime) -> {
            var window = MineCyclePolicy.window(horizon, plan.displayZone(), current);
            var phase = switch (runtime.phase) {
                case CLOSED -> "закрыт";
                case OPEN -> "открыт";
                case NO_ORE -> "партия исчерпана";
                case CLOSING, CLEARING -> "выход из забоя";
                case WAITING_FOR_CHUNKS -> "ожидает загрузки";
                case REFILLING -> "восстанавливается";
                case FAULT -> "остановлен для проверки";
            };
            var name = switch (horizon) {
                case STARTER -> "Учебный";
                case INDUSTRIAL -> "Промышленный";
                case DEEP -> "Глубокий";
            };
            source.sendSystemMessage(Component.literal(name + " · " + phase
                + " · обновление " + TIME.format(window.nextReset().atZone(plan.displayZone()))));
        });
        return 1;
    }

    private int toggle(CommandSourceStack source, Horizon horizon, boolean enabled) {
        var runtime = levels.get(horizon);
        if (state == null || runtime == null) {
            source.sendFailure(Component.literal("Этот горизонт ещё не настроен."));
            return 0;
        }
        if (enabled && state.journal(horizon).faulted()) {
            source.sendFailure(Component.literal("Горизонт ждёт проверки забоя."));
            return 0;
        }
        state.enable(horizon, enabled);
        return status(source);
    }

    private void breaking(BlockEvent.BreakEvent event) {
        if (event.getLevel() != world) return;
        var pos = event.getPos();
        for (var e : levels.entrySet()) {
            var runtime = e.getValue();
            if (!runtime.site.protects(pos)) continue;
            if (!runtime.phase.admitsMining() || !runtime.site.deposit().contains(pos)
                    || !runtime.allowed.contains(event.getState().getBlock())
                    || event.getPlayer() instanceof FakePlayer || !state.enabled(e.getKey())) {
                event.setCanceled(true);
            }
            return;
        }
        if (plan.protection().stream().anyMatch(box -> box.contains(pos))) event.setCanceled(true);
    }

    private boolean protectedZone(BlockPos pos) {
        return levels.values().stream().anyMatch(runtime -> runtime.site.protects(pos))
            || plan.protection().stream().anyMatch(box -> box.contains(pos));
    }

    private void placing(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() != world) return;
        if (protectedZone(event.getPos()) || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> protectedZone(snapshot.getPos()))) {
            event.setCanceled(true);
        }
    }

    private void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() == world) event.getAffectedBlocks().removeIf(this::protectedZone);
    }

    private void piston(PistonEvent.Pre event) {
        if (event.getLevel() != world) return;
        var pos = event.getPos();
        if (plan.protection().stream().noneMatch(box -> box.within(pos, 13))
                && levels.values().stream().noneMatch(runtime -> runtime.site.withdrawal().within(pos, 13))) return;
        if (protectedZone(pos) || protectedZone(event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var movement = event.getStructureHelper();
        if (movement != null && movement.resolve() && (movement.getToDestroy().stream().anyMatch(this::protectedZone)
                || movement.getToPush().stream().anyMatch(source ->
                    protectedZone(source) || protectedZone(source.relative(movement.getPushDirection()))))) {
            event.setCanceled(true);
        }
    }

    private void toolUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() != world) return;
        var item = event.getItemStack().getItem();
        var bucket = item instanceof BucketItem;
        if (!bucket && !WRENCH.equals(BuiltInRegistries.ITEM.getKey(item))) return;
        var pos = event.getPos();
        if (protectedZone(pos) || bucket && protectedZone(pos.relative(event.getFace()))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    private void bucketUse(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel() != world || !(event.getItemStack().getItem() instanceof BucketItem)) return;
        var player = event.getEntity();
        var hit = player.pick(player.blockInteractionRange(), 1.0F, event.getItemStack().is(Items.BUCKET));
        if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) return;
        if (protectedZone(block.getBlockPos()) || protectedZone(block.getBlockPos().relative(block.getDirection()))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    private static final class RuntimeLevel {
        private final Horizon horizon;
        private final SpawnMinePlan.Level site;
        private final AABB withdrawal;
        private final Map<String, Block> blocks = new HashMap<>();
        private final Set<Block> allowed = new HashSet<>();
        private final Set<Block> ores = new HashSet<>();
        private final MineOreScan oreScan = new MineOreScan();
        private final BlockPos.MutableBlockPos scanPosition = new BlockPos.MutableBlockPos();
        private Phase phase = Phase.CLOSED;
        private Deposit deposit;
        private long session = Long.MIN_VALUE;
        private Window schedule;

        RuntimeLevel(Horizon horizon, SpawnMinePlan.Level site) {
            this.horizon = horizon;
            this.site = site;
            this.withdrawal = site.withdrawal().volume();
            var sample = horizon.deposit(0, 0);
            for (int index = 0; index < sample.size(); index++) {
                blocks.computeIfAbsent(sample.block(index), key -> BuiltInRegistries.BLOCK
                    .getOptional(ResourceLocation.parse(key))
                    .orElseThrow(() -> new IllegalArgumentException("Required mine resource is unavailable: " + key)));
            }
            allowed.addAll(blocks.values());
            blocks.forEach((name, block) -> {
                if (horizon.isOre(name)) ores.add(block);
            });
        }

        boolean exhausted(ServerLevel world, long selected, long seed) {
            var stock = placement(selected, seed);
            var origin = site.deposit().low();
            var chunks = world.getChunkSource();
            return oreScan.observe(selected, world.getGameTime(), stock.size(), ordinal -> {
                at(origin, stock, ordinal, scanPosition);
                var chunk = chunks.getChunkNow(scanPosition.getX() >> 4, scanPosition.getZ() >> 4);
                if (chunk == null) return MineOreScan.Sample.UNLOADED;
                return ores.contains(chunk.getBlockState(scanPosition).getBlock())
                    ? MineOreScan.Sample.ORE : MineOreScan.Sample.OTHER;
            });
        }

        Deposit placement(long selected, long seed) {
            if (deposit == null || selected != session) {
                session = selected;
                deposit = horizon.deposit(seed, selected);
            }
            return deposit;
        }

        Window schedule(java.time.ZoneId zone, Instant now) {
            if (schedule == null || now.isBefore(schedule.began()) || !now.isBefore(schedule.nextReset())) {
                schedule = MineCyclePolicy.window(horizon, zone, now);
            }
            return schedule;
        }
    }

    private static final class MineSave extends SavedData {
        private final Map<Horizon, Journal> journals = new EnumMap<>(Horizon.class);
        private final Set<Horizon> enabled = java.util.EnumSet.noneOf(Horizon.class);

        static MineSave load(CompoundTag root, HolderLookup.Provider registries) {
            var save = new MineSave();
            for (var horizon : Horizon.values()) {
                if (!root.contains(horizon.name(), CompoundTag.TAG_COMPOUND)) continue;
                var tag = root.getCompound(horizon.name());
                // A partial refill may have unsaved chunks, so replay it from the start before reopening.
                save.journals.put(horizon, new Journal(tag.getLong("completed"), tag.getLong("pending"),
                    0, tag.getBoolean("faulted")));
                if (tag.getBoolean("enabled")) save.enabled.add(horizon);
            }
            return save;
        }

        @Override
        public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
            for (var horizon : Horizon.values()) {
                var tag = new CompoundTag();
                var journal = journal(horizon);
                tag.putLong("completed", journal.completedSession());
                tag.putLong("pending", journal.pendingSession());
                tag.putBoolean("faulted", journal.faulted());
                tag.putBoolean("enabled", enabled(horizon));
                root.put(horizon.name(), tag);
            }
            return root;
        }

        Journal journal(Horizon horizon) {
            return journals.getOrDefault(horizon, Journal.empty());
        }

        void update(Horizon horizon, Journal next) {
            if (!journal(horizon).equals(next)) {
                journals.put(horizon, next);
                setDirty();
            }
        }

        boolean enabled(Horizon horizon) {
            return enabled.contains(horizon);
        }

        void enable(Horizon horizon, boolean value) {
            if (value ? enabled.add(horizon) : enabled.remove(horizon)) setDirty();
        }
    }
}
