package pro.erez.familyperimeter;

import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(FamilyPerimeter.ID)
public final class FamilyPerimeter {
    public static final String ID = "erez_family_perimeter";
    private static Site site;

    public FamilyPerimeter() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::start);
        bus.addListener(this::stop);
        bus.addListener(this::commands);
        bus.addListener(this::useButton);
        bus.addListener(this::supplyTauon);
    }

    private void start(ServerStartedEvent event) {
        var server = event.getServer();
        QuarryDefense.start(server);
        var file = server.getWorldPath(LevelResource.ROOT).resolve(ID + ".json");
        if (!Files.isRegularFile(file)) return;
        try {
            site = new Site(server.overworld(), PerimeterPlan.read(file));
        } catch (Exception failure) {
            LogUtils.getLogger().error("Could not load Minecraft family perimeter", failure);
        }
    }

    private void stop(ServerStoppingEvent event) {
        QuarryDefense.stop(event.getServer());
        if (site != null && site.level.getServer() == event.getServer()) site = null;
    }

    private void supplyTauon(ServerTickEvent.Post event) {
        QuarryDefense.supply(event.getServer());
        if (site != null && site.level.getGameTime() % 20 == 0) FamilyArtillery.activate(site.level);
        if (site != null && site.plan.tauonReserves() && event.getServer() == site.level.getServer()
                && site.level.getGameTime() % 5 == 0) {
            TauonSupply.refill(site.level, site.plan, access());
        }
    }

    public static boolean manages(BlockEntityTurretBaseNT turret) {
        return turret.getLevel() instanceof ServerLevel
                && (turret.getPersistentData().getBoolean("erez_family_turret")
                    || turret.getPersistentData().hasUUID("erez_cottage_owner") || configured(turret));
    }

    private static boolean configured(BlockEntityTurretBaseNT turret) {
        return site != null && turret.getLevel() == site.level && site.plan.turrets().contains(turret.getBlockPos());
    }

    public static boolean permits(BlockEntityTurretBaseNT turret, Entity entity) {
        if (turret.getPersistentData().hasUUID("erez_cottage_owner")) {
            if (site == null || !site.mode.armed || turret.getLevel() != site.level || !turret.isOn
                    || !(entity instanceof LivingEntity living) || !living.isAlive() || living.level() != site.level) return false;
            var family = access();
            var owner = turret.getPersistentData().getUUID("erez_cottage_owner");
            var cottage = FamilyClaim.at(site.level, owner, turret.getBlockPos());
            return family != null && cottage != null && cottage.contains(living.blockPosition(), cottage.profileIndex())
                    && eligible(family, living) && eligible(cottage, living);
        }
        if (!configured(turret) || !site.mode.armed || !(entity instanceof LivingEntity living) || !living.isAlive()
                || living.level() != site.level || !site.plan.inside(living.blockPosition())) return false;
        var access = access();
        if (access == null || !access.contains(turret.getBlockPos()) || !access.contains(living.blockPosition())) return false;
        return eligible(access, living);
    }

    static boolean eligible(FamilyClaim.Access access, LivingEntity living) {
        if (living instanceof Player player) {
            return !player.isCreative() && !player.isSpectator() && !access.mayPass(player.getUUID());
        }
        return living instanceof Enemy && (!(living instanceof NeutralMob neutral) || neutral.isAngry());
    }

    private static FamilyClaim.Access access() {
        return FamilyClaim.resolve(site.level, site.plan.owner());
    }

    static FamilyClaim.Access artilleryAccess(BlockEntityTurretBaseNT gun) {
        if (site == null || !site.mode.armed || gun.getLevel() != site.level) return null;
        var access = access();
        return access != null && access.contains(gun.getBlockPos()) ? access : null;
    }

    private static boolean owner(CommandSourceStack source) {
        return source.hasPermission(4) || site != null && source.getEntity() instanceof Player player
                && site.plan.owner().equals(player.getUUID());
    }

    private static boolean member(UUID player) {
        var access = access();
        return access != null && access.mayPass(player);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("erezquarrydefense")
                .requires(source -> source.hasPermission(4))
                .then(Commands.literal("status").executes(context -> QuarryDefense.status(context.getSource())))
                .then(Commands.literal("arm").executes(context -> QuarryDefense.arm(context.getSource(), true)))
                .then(Commands.literal("disarm").executes(context -> QuarryDefense.arm(context.getSource(), false))));
        event.getDispatcher().register(Commands.literal("erezwall")
                .requires(FamilyPerimeter::owner)
                .then(Commands.literal("status").executes(context -> status(context.getSource())))
                .then(Commands.literal("ammo").executes(context -> ammunition(context.getSource())))
                .then(Commands.literal("arm").executes(context -> arm(context.getSource(), true)))
                .then(Commands.literal("disarm").executes(context -> arm(context.getSource(), false)))
                .then(Commands.literal("claim").requires(source -> source.hasPermission(4))
                        .then(Commands.literal("preview").executes(context -> claim(context.getSource(), false)))
                        .then(Commands.literal("apply").executes(context -> claim(context.getSource(), true))))
                .then(Commands.literal("gate").then(Commands.argument("id", StringArgumentType.word())
                        .executes(context -> gate(context.getSource(), StringArgumentType.getString(context, "id"))))));
    }

    private static int status(CommandSourceStack source) {
        if (site == null) return unavailable(source);
        long loaded = site.plan.turrets().stream().filter(site.level::hasChunkAt).count();
        long operational = site.plan.turrets().stream().filter(site.level::hasChunkAt)
                .filter(at -> site.level.getBlockEntity(at) instanceof BlockEntityTurretBaseNT turret && turret.isOn)
                .count();
        source.sendSuccess(() -> Component.literal("armed=" + site.mode.armed + " turrets=" + site.plan.turrets().size()
                + " loaded=" + loaded + " operational=" + operational + " gates=" + site.plan.gates().size()), false);
        return 1;
    }

    private static int ammunition(CommandSourceStack source) {
        if (site == null) return unavailable(source);
        source.sendSuccess(() -> Component.literal(TauonSupply.status(site.level, site.plan, access())), false);
        return 1;
    }

    private static int arm(CommandSourceStack source, boolean armed) {
        if (site == null) return unavailable(source);
        if (armed) {
            try {
                if (FamilyClaim.claim(site.level, site.plan.owner(), false).missing() != 0) {
                    source.sendFailure(Component.literal("Периметр должен находиться в защищённом семейном привате."));
                    return 0;
                }
            } catch (IllegalStateException failure) {
                source.sendFailure(Component.literal(failure.getMessage()));
                return 0;
            }
        }
        site.mode.armed = armed;
        site.mode.setDirty();
        return status(source);
    }

    private static int claim(CommandSourceStack source, boolean apply) {
        if (site == null) return unavailable(source);
        try {
            var result = FamilyClaim.claim(site.level, site.plan.owner(), apply);
            source.sendSuccess(() -> Component.literal(result.status()), false);
            return 1;
        } catch (IllegalStateException failure) {
            source.sendFailure(Component.literal(failure.getMessage()));
            return 0;
        }
    }

    private static int gate(CommandSourceStack source, String id) {
        if (site == null) return unavailable(source);
        var gate = site.plan.gates().get(id);
        if (gate == null) {
            source.sendFailure(Component.literal("Ворота не найдены."));
            return 0;
        }
        var response = gate.toggle(site.level, access());
        if (response.changed()) source.sendSuccess(() -> response.message(), false);
        else source.sendFailure(response.message());
        return response.changed() ? 1 : 0;
    }

    private static int unavailable(CommandSourceStack source) {
        source.sendFailure(Component.literal("Семейный периметр ещё не настроен."));
        return 0;
    }

    private void useButton(PlayerInteractEvent.RightClickBlock event) {
        if (site == null || event.getLevel() != site.level || event.getHand() != InteractionHand.MAIN_HAND) return;
        BlockPos point = event.getPos();
        var gate = site.plan.controlAt(point);
        if (gate == null || !(site.level.getBlockState(point).getBlock() instanceof ButtonBlock)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        var player = event.getEntity();
        if (player.isSpectator() || !player.canInteractWithBlock(point, 0)) return;
        if (member(player.getUUID())) player.displayClientMessage(gate.toggle(site.level, access()).message(), true);
        else player.displayClientMessage(Component.literal("Ворота открываются участниками семейного привата."), true);
    }

    private static final class Site {
        final ServerLevel level;
        final PerimeterPlan plan;
        final Mode mode;

        Site(ServerLevel level, PerimeterPlan plan) {
            this.level = level;
            this.plan = plan;
            mode = level.getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Mode::new, Mode::load), ID);
        }
    }

    private static final class Mode extends SavedData {
        private boolean armed;

        static Mode load(CompoundTag tag, HolderLookup.Provider registries) {
            Mode mode = new Mode();
            mode.armed = tag.getBoolean("Armed");
            return mode;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("Armed", armed);
            return tag;
        }
    }
}
