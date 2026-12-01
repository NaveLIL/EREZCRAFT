package pro.erez.familyperimeter;

import com.google.gson.JsonParser;
import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

public final class QuarryDefense {
    private static final String ID = "erez_quarry_defense";
    private static final String MARKER = "erez_quarry_turret";
    public static final String PROJECTILE_ORIGIN = "erez_quarry_origin";
    private static final ResourceLocation BATTERY = item("battery_creative");
    private static QuarryDefense site;

    private final ServerLevel level;
    private final UUID owner;
    private final int claimIndex;
    private final Map<BlockPos, Gun> guns;
    private final Mode mode;

    private QuarryDefense(ServerLevel level, UUID owner, int claimIndex, Map<BlockPos, Gun> guns) {
        this.level = level;
        this.owner = owner;
        this.claimIndex = claimIndex;
        this.guns = Map.copyOf(guns);
        mode = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Mode::new, Mode::load), ID);
    }

    static void start(MinecraftServer server) {
        var path = server.getWorldPath(LevelResource.ROOT).resolve(ID + ".json");
        if (!Files.isRegularFile(path)) return;
        try (var reader = Files.newBufferedReader(path)) {
            var config = JsonParser.parseReader(reader).getAsJsonObject();
            var owner = UUID.fromString(config.get("owner").getAsString());
            int claimIndex = config.get("claimIndex").getAsInt();
            var entries = config.getAsJsonArray("turrets");
            if (claimIndex < 0 || entries.isEmpty() || entries.size() > 9) {
                throw new IllegalArgumentException("Invalid quarry claim or turret count");
            }
            var guns = new HashMap<BlockPos, Gun>();
            for (var element : entries) {
                var entry = element.getAsJsonObject();
                var at = entry.getAsJsonArray("at");
                if (at.size() != 3) throw new IllegalArgumentException("Expected three quarry coordinates");
                var point = new BlockPos(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt());
                var gun = Gun.valueOf(entry.get("kind").getAsString());
                if (server.overworld().isOutsideBuildHeight(point) || guns.putIfAbsent(point, gun) != null) {
                    throw new IllegalArgumentException("Invalid quarry turret location " + point);
                }
            }
            site = new QuarryDefense(server.overworld(), owner, claimIndex, guns);
        } catch (Exception failure) {
            LogUtils.getLogger().error("Could not load Minecraft quarry defense", failure);
        }
    }

    static void stop(MinecraftServer server) {
        if (site != null && site.level.getServer() == server) site = null;
    }

    public static boolean manages(BlockEntityTurretBaseNT turret) {
        return turret.getLevel() instanceof ServerLevel
                && (turret.getPersistentData().getBoolean(MARKER)
                    || site != null && turret.getLevel() == site.level && site.guns.containsKey(turret.getBlockPos()));
    }

    public static boolean permits(BlockEntityTurretBaseNT turret, Entity entity) {
        return site != null && turret.getLevel() == site.level && site.permits(turret.getBlockPos(), entity);
    }

    public static boolean permitsProjectile(ServerLevel level, BlockPos origin, Entity entity) {
        return site != null && level == site.level && site.permits(origin, entity);
    }

    private boolean permits(BlockPos origin, Entity entity) {
        if (!mode.armed || !(entity instanceof LivingEntity living) || living.level() != level || !living.isAlive()
                || !level.hasChunkAt(origin)
                || !(level.getBlockEntity(origin) instanceof BlockEntityTurretBaseNT turret) || !turret.isOn) return false;
        Gun gun = guns.get(origin);
        if (gun == null || !gun.matches(turret) || !turret.getPersistentData().getBoolean(MARKER)) return false;
        var access = FamilyClaim.resolve(level, owner);
        if (access == null || !access.contains(origin, claimIndex)) return false;
        if (!access.contains(living.blockPosition(), claimIndex)
                && (gun == Gun.SENTRY || !access.unclaimed(living.blockPosition()))) return false;
        double range = gun == Gun.SENTRY ? 12 : 48;
        return living.position().distanceToSqr(origin.getCenter()) <= range * range
                && FamilyPerimeter.eligible(access, living);
    }

    static void supply(MinecraftServer server) {
        if (site == null || site.level.getServer() != server || site.level.getGameTime() % 5 != 0) return;
        var access = FamilyClaim.resolve(site.level, site.owner);
        if (access == null) return;
        for (var entry : site.guns.entrySet()) {
            var turret = site.installed(entry.getKey(), entry.getValue(), access);
            if (turret != null) entry.getValue().fill(turret);
        }
    }

    private BlockEntityTurretBaseNT installed(BlockPos point, Gun gun, FamilyClaim.Access access) {
        if (!level.hasChunkAt(point) || !access.contains(point, claimIndex)
                || !(level.getBlockEntity(point) instanceof BlockEntityTurretBaseNT turret)
                || !gun.matches(turret) || !turret.getPersistentData().getBoolean(MARKER)) return null;
        return turret;
    }

    static int status(CommandSourceStack source) {
        if (site == null) {
            source.sendFailure(Component.literal("Quarry defense configuration unavailable"));
            return 0;
        }
        var access = FamilyClaim.resolve(site.level, site.owner);
        int loaded = 0;
        int ready = 0;
        int restocked = 0;
        for (var entry : site.guns.entrySet()) {
            var gun = entry.getValue();
            var turret = access == null ? null : site.installed(entry.getKey(), gun, access);
            if (turret == null) continue;
            loaded++;
            if (turret.isOn && turret.getPower() > 0) ready++;
            if (gun.full(turret)) restocked++;
        }
        var status = "armed=" + site.mode.armed + " turrets=" + site.guns.size()
                + " loaded=" + loaded + " operational=" + ready + " full=" + restocked;
        source.sendSuccess(() -> Component.literal(status), false);
        return 1;
    }

    static int arm(CommandSourceStack source, boolean armed) {
        if (site == null) return status(source);
        var access = FamilyClaim.resolve(site.level, site.owner);
        if (armed && (access == null || site.guns.keySet().stream().anyMatch(at -> !access.contains(at, site.claimIndex)))) {
            source.sendFailure(Component.literal("Quarry turrets must be inside the configured private claim"));
            return 0;
        }
        site.mode.armed = armed;
        site.mode.setDirty();
        return status(source);
    }

    private static ResourceLocation item(String path) {
        return ResourceLocation.fromNamespaceAndPath("hbm", path);
    }

    private enum Gun {
        TAUON("turret_tauon", "ammo_standard_tau_uranium"),
        MAXWELL("turret_maxwell", null),
        SENTRY("turret_sentry", "ammo_standard_p9_fmj");

        private final ResourceLocation block;
        private final ResourceLocation ammo;

        Gun(String block, String ammo) {
            this.block = item(block);
            this.ammo = ammo == null ? null : item(ammo);
        }

        boolean matches(BlockEntityTurretBaseNT turret) {
            return block.equals(BuiltInRegistries.BLOCK.getKey(turret.getBlockState().getBlock()));
        }

        boolean full(BlockEntityTurretBaseNT turret) {
            if (!BATTERY.equals(BuiltInRegistries.ITEM.getKey(turret.getItem(BlockEntityTurretBaseNT.SLOT_BATTERY).getItem()))) return false;
            if (ammo == null) return true;
            for (int slot = BlockEntityTurretBaseNT.SLOT_AMMO_FIRST; slot <= BlockEntityTurretBaseNT.SLOT_AMMO_LAST; slot++) {
                var stack = turret.getItem(slot);
                if (!ammo.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())) || stack.getCount() != stack.getMaxStackSize()) return false;
            }
            return true;
        }

        void fill(BlockEntityTurretBaseNT turret) {
            int battery = BlockEntityTurretBaseNT.SLOT_BATTERY;
            if (turret.getItem(battery).isEmpty()) turret.setItem(battery, new ItemStack(BuiltInRegistries.ITEM.get(BATTERY)));
            if (ammo == null) return;
            var cartridge = BuiltInRegistries.ITEM.get(ammo);
            for (int slot = BlockEntityTurretBaseNT.SLOT_AMMO_FIRST; slot <= BlockEntityTurretBaseNT.SLOT_AMMO_LAST; slot++) {
                var stack = turret.getItem(slot);
                if (stack.isEmpty() || stack.is(cartridge) && stack.getCount() < stack.getMaxStackSize()) {
                    turret.setItem(slot, new ItemStack(cartridge, cartridge.getDefaultMaxStackSize()));
                }
            }
        }
    }

    private static final class Mode extends SavedData {
        private boolean armed;

        static Mode load(CompoundTag data, HolderLookup.Provider registries) {
            var mode = new Mode();
            mode.armed = data.getBoolean("armed");
            return mode;
        }

        @Override
        public CompoundTag save(CompoundTag data, HolderLookup.Provider registries) {
            data.putBoolean("armed", armed);
            return data;
        }
    }
}
