package pro.erez.portmarket;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import pro.erez.interstice.ship.SkatCargoEntity;
import pro.erez.interstice.ship.SkatData;
import pro.erez.interstice.ship.SkatDock;
import pro.erez.interstice.ship.SkatHelmEntity;
import pro.erez.interstice.ship.SkatShips;
import pro.erez.interstice.vehicle.VehicleAccess;

/** Transfers use the actual Skat deck locker and fuel bunker, addressed through the ship's local coordinates. */
record PortProjectShip(ServerSubLevel body, SkatHelmEntity helm) {
    private static final String SEAL = "erez_port_manifest";

    static PortProjectShip atBerth(ServerPlayer player, BlockPos bollard, UUID shipId) {
        ServerLevel level = player.serverLevel();
        if (!PortProject.loaded(level, bollard) || !level.getBlockState(bollard).is(SkatShips.BOLLARD.get())) return null;
        var search = new BoundingBox3d(AABB.ofSize(Vec3.atCenterOf(bollard), 22, 14, 22));
        for (var part : Sable.HELPER.getAllIntersecting(level, search)) {
            if (!(part instanceof ServerSubLevel ship) || ship.isRemoved()
                    || shipId != null && !shipId.equals(ship.getUniqueId())) continue;
            if (!(VehicleAccess.anchor(level, ship.getPlot().getCenterBlock()) instanceof SkatHelmEntity helm)
                    || helm.isRemoved() || !bollard.equals(helm.dock.bollard()) || !VehicleAccess.allowed(player, helm)) continue;
            if (secured(ship, helm, bollard)) return new PortProjectShip(ship, helm);
        }
        return null;
    }

    private static boolean secured(ServerSubLevel ship, SkatHelmEntity helm, BlockPos bollard) {
        if (ship.logicalPose().transformNormal(new Vector3d(0, 1, 0)).y <= .92) return false;
        var physics = RigidBodyHandle.of(ship);
        if (!physics.isValid() || !(physics.getLinearVelocity().lengthSquared() < 1.3 * 1.3)
                || !(physics.getAngularVelocity().lengthSquared() < .14)) return false;
        var origin = helm.origin();
        var cleat = ship.logicalPose().transformPosition(new Vec3(origin.getX() + SkatDock.CLEAT.x,
                origin.getY() + SkatDock.CLEAT.y, origin.getZ() + SkatDock.CLEAT.z));
        return cleat.distanceToSqr(SkatDock.eye(bollard)) <= 7.5 * 7.5;
    }

    SkatCargoEntity deckLocker(ServerLevel level) {
        return locker(level, SkatData.CARGO.getLast().anchor());
    }

    private SkatCargoEntity locker(ServerLevel level, BlockPos offset) {
        var at = helm.origin().offset(offset);
        return level.hasChunkAt(at) && level.getBlockEntity(at) instanceof SkatCargoEntity cargo && !cargo.isRemoved()
                ? cargo : null;
    }

    static ItemStack sealed(PortProjectData.Manifest manifest) {
        ItemStack stack = new ItemStack(Items.COPPER_BLOCK, manifest.units());
        var tag = new CompoundTag();
        tag.putUUID(SEAL, manifest.id());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("erez_port_market.project.parcel"));
        return stack;
    }

    static int availableSlot(SkatCargoEntity locker) {
        for (int slot = 0; slot < locker.getContainerSize(); slot++) {
            if (locker.getItem(slot).isEmpty()) return slot;
        }
        return -1;
    }

    static int findParcel(SkatCargoEntity locker, PortProjectData.Manifest manifest) {
        if (!locker.inventoryId().equals(manifest.locker())) return -1;
        ItemStack expected = sealed(manifest);
        for (int slot = 0; slot < locker.getContainerSize(); slot++) {
            ItemStack item = locker.getItem(slot);
            if (item.getCount() == manifest.units() && ItemStack.isSameItemSameComponents(item, expected)) return slot;
        }
        return -1;
    }

    int fuel(ServerLevel level, int amount) {
        SkatCargoEntity bunker = locker(level, SkatData.CARGO.getFirst().anchor());
        if (bunker == null || !bunker.fuelBunker()) return 0;
        ItemStack coal = new ItemStack(Items.COAL, amount);
        for (int slot = 0; slot < bunker.getContainerSize(); slot++) {
            ItemStack current = bunker.getItem(slot);
            if (current.isEmpty() || !ItemStack.isSameItemSameComponents(current, coal)) continue;
            int fit = Math.min(coal.getCount(), current.getMaxStackSize() - current.getCount());
            if (fit <= 0) continue;
            bunker.setItem(slot, current.copyWithCount(current.getCount() + fit));
            coal.shrink(fit);
            if (coal.isEmpty()) return amount;
        }
        int open = availableSlot(bunker);
        if (open < 0) return amount - coal.getCount();
        bunker.setItem(open, coal);
        return amount;
    }
}
