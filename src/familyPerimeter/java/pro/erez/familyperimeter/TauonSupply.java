package pro.erez.familyperimeter;

import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretTauon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Routes cartridges from the assigned Mekanism bin below each armored turret deck. */
final class TauonSupply {
    private static final ResourceLocation BIN = ResourceLocation.fromNamespaceAndPath("mekanism", "creative_bin");
    private static final ResourceLocation AMMO = ResourceLocation.fromNamespaceAndPath("hbm", "ammo_standard_tau_uranium");
    private static final int FIRST = BlockEntityTurretBaseNT.SLOT_AMMO_FIRST;
    private static final int LAST = BlockEntityTurretBaseNT.SLOT_AMMO_LAST;

    private TauonSupply() {}

    static void refill(ServerLevel level, PerimeterPlan plan, FamilyClaim.Access access) {
        if (access == null) return;
        for (BlockPos point : plan.turrets()) {
            if (turret(level, point) instanceof BlockEntityTurretTauon turret && rounds(turret) < capacity()) {
                var source = source(level, point, access);
                if (source != null) refillSlots(turret, source);
            }
        }
    }

    private static void refillSlots(BlockEntityTurretTauon turret, IItemHandler source) {
        ItemStack stock = source.extractItem(0, 1, true);
        for (int slot = FIRST; slot <= LAST; slot++) {
            ItemStack before = turret.getItem(slot);
            int free = before.isEmpty() ? capacityPerSlot() : before.getMaxStackSize() - before.getCount();
            if (free <= 0 || !before.isEmpty() && !ItemStack.isSameItemSameComponents(stock, before)) continue;
            ItemStack extracted = source.extractItem(0, free, false);
            if (isAmmo(extracted)) turret.setItem(slot, extracted.copyWithCount(before.getCount() + extracted.getCount()));
        }
    }

    static String status(ServerLevel level, PerimeterPlan plan, FamilyClaim.Access access) {
        int loaded = 0;
        int connected = 0;
        int full = 0;
        int cartridges = 0;
        for (BlockPos point : plan.turrets()) {
            if (!(turret(level, point) instanceof BlockEntityTurretTauon turret)) continue;
            loaded++;
            int count = rounds(turret);
            cartridges += count;
            if (count == capacity()) full++;
            if (plan.tauonReserves() && source(level, point, access) != null) connected++;
        }
        return "enabled=" + plan.tauonReserves() + " tauon=" + loaded + " reserves=" + connected + " full=" + full
                + " rounds=" + cartridges + " perTurret=" + capacity();
    }

    private static BlockEntity turret(ServerLevel level, BlockPos point) {
        return level.hasChunkAt(point) ? level.getBlockEntity(point) : null;
    }

    private static IItemHandler source(ServerLevel level, BlockPos point, FamilyClaim.Access access) {
        BlockPos depot = point.below(3);
        if (access == null || !access.contains(depot)
                || !BIN.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(depot).getBlock()))) return null;
        var bin = level.getBlockEntity(depot);
        if (bin == null || !bin.getPersistentData().getBoolean("erez_tauon_source")) return null;
        var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, depot, Direction.DOWN);
        return handler != null && handler.getSlots() > 0 && isAmmo(handler.extractItem(0, 1, true)) ? handler : null;
    }

    private static int rounds(BlockEntityTurretTauon turret) {
        int total = 0;
        for (int slot = FIRST; slot <= LAST; slot++) {
            var stack = turret.getItem(slot);
            if (isAmmo(stack)) total += stack.getCount();
        }
        return total;
    }

    private static boolean isAmmo(ItemStack stack) {
        return !stack.isEmpty() && AMMO.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static int capacity() {
        return (LAST - FIRST + 1) * capacityPerSlot();
    }

    private static int capacityPerSlot() {
        return BuiltInRegistries.ITEM.get(AMMO).getDefaultMaxStackSize();
    }
}
