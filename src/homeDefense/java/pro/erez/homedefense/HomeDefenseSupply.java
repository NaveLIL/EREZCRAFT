package pro.erez.homedefense;

import appeng.api.config.Actionable;
import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;
import com.hbm.items.ModItems;
import com.mojang.logging.LogUtils;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Maintains a bounded reserve of ordinary NTM interceptors through the configured ME grid. */
final class HomeDefenseSupply {
    private static final int MAX_TRANSFER = 4;
    private static final int PLAN_INTERVAL = 200;
    private static final int WAIT_FOR_INGREDIENTS = 600;

    private IGrid planningGrid;
    private Future<ICraftingPlan> pending;
    private long nextPlan;

    void refill(ServerLevel level, BlockPos network, BarrelBlockEntity barrel, int wantedStock) {
        IGridNode node = findOnlineNode(level, network);
        if (node == null || barrel == null || wantedStock <= 0) {
            stop();
            return;
        }
        IGrid grid = node.getGrid();
        if (pending != null && planningGrid != grid) stop();

        var item = new ItemStack(ModItems.MISSILE_ANTI_BALLISTIC.get());
        int count = 0;
        int room = 0;
        for (int index = 0; index < barrel.getContainerSize(); index++) {
            ItemStack stored = barrel.getItem(index);
            if (stored.isEmpty()) {
                room += item.getMaxStackSize();
            } else if (ItemStack.isSameItemSameComponents(stored, item)) {
                count += stored.getCount();
                room += stored.getMaxStackSize() - stored.getCount();
            }
        }
        int deficit = Math.min(wantedStock - count, room);
        if (deficit <= 0) {
            stop();
            return;
        }

        var actionSource = node.getOwner() instanceof IActionHost host ? IActionSource.ofMachine(host)
                : IActionSource.empty();
        var stockKey = AEItemKey.of(item);
        var storage = grid.getStorageService().getInventory();
        int moved = (int) StorageHelper.poweredExtraction(grid.getEnergyService(), storage, stockKey,
                Math.min(deficit, MAX_TRANSFER), actionSource);
        int remainder = insert(barrel, item, moved);
        if (remainder > 0) {
            int returned = (int) storage.insert(stockKey, remainder, Actionable.MODULATE, actionSource);
            if (returned < remainder) {
                var at = barrel.getBlockPos();
                Containers.dropItemStack(level, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5,
                        item.copyWithCount(remainder - returned));
            }
        }
        if (moved > 0) {
            stop();
            return;
        }
        requestCrafting(level, grid, stockKey, Math.min(deficit, MAX_TRANSFER), actionSource);
    }

    private void requestCrafting(ServerLevel level, IGrid grid, AEItemKey key, int wanted, IActionSource source) {
        ICraftingService crafting = grid.getCraftingService();
        if (!crafting.isCraftable(key) || crafting.getRequestedAmount(key) > 0) {
            stop();
            return;
        }
        long now = level.getGameTime();
        if (pending == null) {
            if (now < nextPlan || crafting.getCpus().stream().noneMatch(cpu ->
                    !cpu.isBusy() && cpu.getSelectionMode() != CpuSelectionMode.PLAYER_ONLY)) return;
            nextPlan = now + PLAN_INTERVAL;
            planningGrid = grid;
            pending = crafting.beginCraftingCalculation(level, () -> source, key, wanted,
                    CalculationStrategy.REPORT_MISSING_ITEMS);
            return;
        }
        if (!pending.isDone()) return;
        try {
            ICraftingPlan plan = pending.get();
            if (plan.simulation()) {
                nextPlan = now + WAIT_FOR_INGREDIENTS;
            } else if (plan.finalOutput().amount() <= wanted) {
                crafting.getCpus().stream().filter(cpu -> !cpu.isBusy() && cpu.getAvailableStorage() >= plan.bytes()
                                && cpu.getSelectionMode() != CpuSelectionMode.PLAYER_ONLY)
                        .findFirst().ifPresent(cpu -> crafting.submitJob(plan, null, cpu, true, source));
            }
        } catch (CancellationException ignored) {
            nextPlan = now + PLAN_INTERVAL;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failed) {
            nextPlan = now + WAIT_FOR_INGREDIENTS;
            LogUtils.getLogger().warn("Could not calculate the family defence reserve crafting job", failed.getCause());
        } finally {
            pending = null;
            planningGrid = null;
        }
    }

    void stop() {
        if (pending != null) pending.cancel(false);
        pending = null;
        planningGrid = null;
    }

    String status(ServerLevel level, BlockPos network) {
        var node = findOnlineNode(level, network);
        if (node == null) return "meOnline=false ammoPattern=false craftingCpus=0";
        var service = node.getGrid().getCraftingService();
        var key = AEItemKey.of(new ItemStack(ModItems.MISSILE_ANTI_BALLISTIC.get()));
        return "meOnline=true ammoPattern=" + service.isCraftable(key) + " craftingCpus=" + service.getCpus().size();
    }

    private static IGridNode findOnlineNode(ServerLevel level, BlockPos at) {
        if (at == null || !level.hasChunkAt(at)) return null;
        var parts = PartHelper.getPartHost(level, at);
        if (parts != null && parts.getPart(null) != null) {
            var node = parts.getPart(null).getGridNode();
            if (node != null && node.isActive()) return node;
        }
        for (Direction side : Direction.values()) {
            var node = GridHelper.getExposedNode(level, at, side);
            if (node != null && node.isActive()) return node;
        }
        return null;
    }

    private static int insert(BarrelBlockEntity barrel, ItemStack kind, int remaining) {
        for (int index = 0; index < barrel.getContainerSize() && remaining > 0; index++) {
            ItemStack before = barrel.getItem(index);
            if (!before.isEmpty() && !ItemStack.isSameItemSameComponents(before, kind)) continue;
            int count = before.getCount();
            int transfer = Math.min(remaining, kind.getMaxStackSize() - count);
            if (transfer > 0) {
                barrel.setItem(index, kind.copyWithCount(count + transfer));
                remaining -= transfer;
            }
        }
        return remaining;
    }
}
