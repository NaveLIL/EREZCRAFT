package pro.erez.homedefense;

import com.hbm.blockentity.bomb.BlockEntityLaunchPadBase;
import com.hbm.blockentity.machine.BlockEntityMachineRadar;
import com.hbm.entity.missile.EntityMissileBaseNT;
import com.hbm.entity.missile.EntityMissileStealth;
import com.hbm.items.ModItems;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("erez_home_defense")
public final class HomeDefense {
    private static final int TICKET_RADIUS = 2;
    private static final TicketType<ChunkPos> SITE_TICKET =
            TicketType.create("erez_home_defense", Comparator.comparingLong(ChunkPos::toLong), 100);

    private Site home;
    private Site bunker;
    private Site dacha;

    public HomeDefense() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::started);
        bus.addListener(this::stopping);
        bus.addListener(this::tick);
        bus.addListener(this::registerCommands);
        bus.addListener(this::useLever);
        ManagedInterceptor.register();
    }

    private void started(ServerStartedEvent event) {
        var level = event.getServer().overworld();
        home = loadSite(level, "erez_home_defense");
        bunker = loadSite(level, "erez_home_defense_bunker");
        dacha = loadSite(level, "erez_home_defense_dacha");
    }

    private static Site loadSite(ServerLevel level, String name) {
        var plan = level.getServer().getWorldPath(LevelResource.ROOT).resolve(name + ".json");
        if (!Files.isRegularFile(plan)) return null;
        try {
            var site = new Site(level, HomeDefenseConfig.read(plan), name);
            site.refreshTickets();
            return site;
        } catch (IOException failure) {
            LogUtils.getLogger().error("Cannot initialize EREZ defense site {}", name, failure);
            return null;
        }
    }

    private void stopping(ServerStoppingEvent event) {
        if (home != null) home.stop();
        if (bunker != null) bunker.stop();
        if (dacha != null) dacha.stop();
        home = null;
        bunker = null;
        dacha = null;
    }

    private void tick(ServerTickEvent.Post event) {
        if (home != null) home.tick();
        if (bunker != null) bunker.tick();
        if (dacha != null) dacha.tick();
    }

    private void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezpro")
                .requires(source -> canOperate(source, home) || canOperate(source, bunker) || canOperate(source, dacha))
                .executes(context -> report(context.getSource(), home))
                .then(Commands.literal("status").requires(source -> canOperate(source, home))
                        .executes(context -> report(context.getSource(), home)))
                .then(Commands.literal("arm").requires(source -> canOperate(source, home))
                        .executes(context -> setMode(context.getSource(), home, true)))
                .then(Commands.literal("disarm").requires(source -> canOperate(source, home))
                        .executes(context -> setMode(context.getSource(), home, false)))
                .then(Commands.literal("bunker").requires(source -> canOperate(source, bunker))
                        .executes(context -> report(context.getSource(), bunker))
                        .then(Commands.literal("status").executes(context -> report(context.getSource(), bunker)))
                        .then(Commands.literal("arm").executes(context -> setMode(context.getSource(), bunker, true)))
                        .then(Commands.literal("disarm").executes(context -> setMode(context.getSource(), bunker, false))))
                .then(Commands.literal("dacha").requires(source -> canOperate(source, dacha))
                        .executes(context -> report(context.getSource(), dacha))
                        .then(Commands.literal("status").executes(context -> report(context.getSource(), dacha)))
                        .then(Commands.literal("arm").executes(context -> setMode(context.getSource(), dacha, true)))
                        .then(Commands.literal("disarm").executes(context -> setMode(context.getSource(), dacha, false)))));
    }

    private static boolean canOperate(CommandSourceStack source, Site site) {
        return source.hasPermission(4) || site != null && source.getEntity() instanceof ServerPlayer player
                && site.config.owner().equals(player.getUUID());
    }

    private static int report(CommandSourceStack source, Site site) {
        if (!canOperate(source, site)) {
            source.sendFailure(Component.literal("Нет доступа к этой батарее ПВО."));
            return 0;
        }
        if (site == null) {
            source.sendFailure(Component.literal("ПРО Семейного дома ещё не настроена."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(site.status()), false);
        return 1;
    }

    private static int setMode(CommandSourceStack source, Site site, boolean armed) {
        if (site != null) site.setArmed(armed);
        return report(source, site);
    }

    private void useLever(PlayerInteractEvent.RightClickBlock event) {
        useSiteLever(event, home);
        if (!event.isCanceled()) useSiteLever(event, bunker);
        if (!event.isCanceled()) useSiteLever(event, dacha);
    }

    private static void useSiteLever(PlayerInteractEvent.RightClickBlock event, Site site) {
        if (site == null || event.getLevel() != site.level || event.getHand() != InteractionHand.MAIN_HAND
                || !event.getPos().equals(site.config.armLever())
                || !(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || !site.level.getBlockState(event.getPos()).is(Blocks.LEVER)) return;
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
        if (site.config.owner().equals(player.getUUID()) && site.level.mayInteract(player, event.getPos())
                && player.canInteractWithBlock(event.getPos(), 0)) {
            site.setArmed(!site.state.armed);
            player.displayClientMessage(Component.literal(site.state.armed ? "ПРО включена" : "ПРО в режиме наблюдения"), true);
        }
    }

    private static final class Setting extends SavedData {
        private boolean armed;

        Setting(boolean armed) { this.armed = armed; }

        static Setting load(CompoundTag tag, HolderLookup.Provider registries) {
            return new Setting(tag.getBoolean("Armed"));
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("Armed", armed);
            return tag;
        }
    }

    private static final class Site {
        private final ServerLevel level;
        private final HomeDefenseConfig config;
        private final Setting state;
        private final HomeDefenseSupply supply = new HomeDefenseSupply();
        private final Set<ChunkPos> tickets;
        private final TicketType<ChunkPos> ticketType;
        private int currentThreats;

        Site(ServerLevel level, HomeDefenseConfig config, String name) {
            this.level = level;
            this.config = config;
            ticketType = name.equals("erez_home_defense") ? SITE_TICKET
                    : TicketType.create(name, Comparator.comparingLong(ChunkPos::toLong), 100);
            state = level.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(() -> new Setting(config.armed()), Setting::load), name);
            tickets = config.keepLoaded() ? Stream.concat(config.pads().stream(),
                    Stream.of(config.radar(), config.buffer(), config.relay(), config.network())
                            .filter(java.util.Objects::nonNull)).map(ChunkPos::new)
                    .collect(Collectors.toUnmodifiableSet()) : Set.of();
        }

        void tick() {
            long now = level.getGameTime();
            if (now % 40 == 0) refreshTickets();
            if (now % 5 != 0) return;
            var radar = radar();
            List<EntityMissileBaseNT> threats = threats(radar);
            currentThreats = threats.size();
            updateRelay(currentThreats > 0);
            if (now % 20 == 0) restock();
            if (state.armed) launchOne(threats);
        }

        void refreshTickets() {
            for (ChunkPos chunk : tickets) level.getChunkSource().addRegionTicket(ticketType, chunk, TICKET_RADIUS, chunk);
        }

        void stop() {
            supply.stop();
            for (ChunkPos chunk : tickets) level.getChunkSource().removeRegionTicket(ticketType, chunk, TICKET_RADIUS, chunk);
        }

        void setArmed(boolean armed) {
            state.armed = armed;
            state.setDirty();
            syncLever();
        }

        private void syncLever() {
            var at = config.armLever();
            if (at == null || !level.hasChunkAt(at)) return;
            var lever = level.getBlockState(at);
            if (lever.is(Blocks.LEVER) && lever.getValue(BlockStateProperties.POWERED) != state.armed)
                level.setBlockAndUpdate(at, lever.setValue(BlockStateProperties.POWERED, state.armed));
        }

        private void updateRelay(boolean alarm) {
            var at = config.relay();
            if (!level.hasChunkAt(at)) return;
            var block = level.getBlockState(at);
            if (alarm && block.isAir()) level.setBlockAndUpdate(at, Blocks.REDSTONE_BLOCK.defaultBlockState());
            else if (!alarm && block.is(Blocks.REDSTONE_BLOCK)) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        }

        private BlockEntityMachineRadar radar() {
            var at = config.radar();
            return level.hasChunkAt(at) && level.getBlockEntity(at) instanceof BlockEntityMachineRadar radar ? radar : null;
        }

        private BlockEntityLaunchPadBase pad(BlockPos at) {
            return level.hasChunkAt(at) && level.getBlockEntity(at) instanceof BlockEntityLaunchPadBase pad ? pad : null;
        }

        private BarrelBlockEntity barrel() {
            var at = config.buffer();
            return level.hasChunkAt(at) && level.getBlockEntity(at) instanceof BarrelBlockEntity barrel ? barrel : null;
        }

        private List<EntityMissileBaseNT> threats(BlockEntityMachineRadar radar) {
            if (radar == null || radar.isRemoved() || radar.getPower() <= 0 || radar.jammed) return List.of();
            var matches = new ArrayList<EntityMissileBaseNT>();
            for (var entry : radar.entries) {
                if (entry.entityID < 0 || !(level.getEntity(entry.entityID) instanceof EntityMissileBaseNT missile)
                        || missile instanceof EntityMissileStealth || !missile.isAlive()
                        || !missile.canBeSeenBy(radar) || !ImpactEnvelope.reaches(config, missile)
                        || friendly(missile)) continue;
                matches.add(missile);
            }
            matches.sort(Comparator.comparingDouble(missile -> missile.distanceToSqr(
                    config.radar().getX(), missile.getY(), config.radar().getZ())));
            return matches;
        }

        private boolean friendly(EntityMissileBaseNT missile) {
            var owner = missile.getOwner();
            if (owner != null) return trusted(owner.getUUID());
            return config.trustedLaunch(missile.startX, missile.startZ);
        }

        private boolean trusted(UUID id) {
            return config.owner().equals(id) || config.trustedOwners().contains(id);
        }

        private void launchOne(List<EntityMissileBaseNT> threats) {
            for (var missile : threats) {
                if (missile.getY() < config.minInterceptY() || ManagedInterceptor.isEngaged(level, missile.getUUID()))
                    continue;
                for (BlockPos at : config.pads()) {
                    var pad = pad(at);
                    if (pad != null && ManagedInterceptor.launch(level, pad, missile, config.minInterceptY())) return;
                }
            }
        }

        private void restock() {
            syncLever();
            var barrel = barrel();
            if (barrel == null) return;
            for (var at : config.pads()) {
                var pad = pad(at);
                if (pad == null || !pad.getItem(BlockEntityLaunchPadBase.SLOT_MISSILE).isEmpty()) continue;
                for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                    if (!barrel.getItem(slot).is(ModItems.MISSILE_ANTI_BALLISTIC.get())) continue;
                    pad.setItem(BlockEntityLaunchPadBase.SLOT_MISSILE, barrel.removeItem(slot, 1));
                    pad.setChanged();
                    break;
                }
            }
            supply.refill(level, config.network(), barrel, config.reserve());
        }

        private String status() {
            var radar = radar();
            var barrel = barrel();
            int rounds = 0;
            if (barrel != null)
                for (int i = 0; i < barrel.getContainerSize(); i++)
                    if (barrel.getItem(i).is(ModItems.MISSILE_ANTI_BALLISTIC.get())) rounds += barrel.getItem(i).getCount();
            int ready = 0;
            for (var at : config.pads()) {
                var pad = pad(at);
                if (pad != null && pad.getItem(BlockEntityLaunchPadBase.SLOT_MISSILE)
                        .is(ModItems.MISSILE_ANTI_BALLISTIC.get()) && pad.canLaunch()) ready++;
            }
            return "armed=" + state.armed + " radarPowered=" + (radar != null && radar.getPower() > 0)
                    + " radarJammed=" + (radar != null && radar.jammed) + " readyPads=" + ready
                    + " rounds=" + rounds + " threats=" + currentThreats + " " + supply.status(level, config.network());
        }
    }
}
