package pro.erez.quadsilo;

import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.hbm.blockentity.bomb.BlockEntityLaunchPadLarge;
import com.hbm.items.ModItems;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class CellSupply {
    private static final int RETRY_INTERVAL = 200;
    private static final int MATERIALS_INTERVAL = 600;
    private static final int MISSILE_SLOT = BlockEntityLaunchPadLarge.SLOT_MISSILE;

    private final ServerLevel level;
    private final BlockPos pad;
    private final BlockPos network;
    private final OrderState order;
    private final ItemStack stock = new ItemStack(ModItems.MISSILE_NUCLEAR_CLUSTER.get());
    private final AEItemKey stockKey = AEItemKey.of(stock);
    private IGrid planningGrid;
    private Future<ICraftingPlan> pendingPlan;
    private ICraftingLink submittedLink;
    private long nextPlan;
    private String status = "Ожидает заказа";

    CellSupply(ServerLevel level, String stableId, BlockPos pad, BlockPos network) {
        this.level = level;
        this.pad = pad.immutable();
        this.network = network.immutable();
        UUID orderId = UUID.nameUUIDFromBytes(stableId.getBytes(StandardCharsets.UTF_8));
        this.order = level.getDataStorage().computeIfAbsent(OrderState.FACTORY, "erez_quad_supply_" + orderId);
        if (order.requested) status = "Заказ ожидает обработки";
    }

    boolean request() {
        if (order.requested) return false;
        BlockEntityLaunchPadLarge platform = platform();
        if (platform == null || !platform.getItem(MISSILE_SLOT).isEmpty()
                || !platform.canPlaceItem(MISSILE_SLOT, stock)) return false;
        order.setRequested(true);
        status = "Заказ принят";
        return true;
    }

    void tick(boolean allowedByHatchAndLift) {
        BlockEntityLaunchPadLarge platform = platform();
        if (platform == null) {
            pause("Площадка NTM недоступна");
            return;
        }
        ItemStack loaded = platform.getItem(MISSILE_SLOT);
        if (!loaded.isEmpty()) {
            if (ItemStack.isSameItemSameComponents(loaded, stock)) {
                if (order.requested) completeOrder();
                pause("Ракета в слоте площадки");
            } else {
                pause("Слот площадки занят");
            }
            return;
        }
        if (!order.requested) {
            pause("Ожидает заказа");
            return;
        }
        if (!allowedByHatchAndLift) {
            pause("Заказ ожидает положения люка и лифта");
            return;
        }
        if (!platform.canPlaceItem(MISSILE_SLOT, stock)) {
            pause("Площадка не принимает эту ракету");
            return;
        }
        IGridNode node = findOnlineNode();
        if (node == null) {
            pause("МЭ недоступна");
            return;
        }

        IGrid grid = node.getGrid();
        if (pendingPlan != null && planningGrid != grid) stop();
        ICraftingService crafting = grid.getCraftingService();
        if (nativeJobActive(crafting)) {
            status = "МЭ выполняет заказ";
            return;
        }
        IActionSource source = node.getOwner() instanceof IActionHost host ? IActionSource.ofMachine(host)
                : IActionSource.empty();
        long moved = StorageHelper.poweredExtraction(grid.getEnergyService(), grid.getStorageService().getInventory(),
                stockKey, 1, source);
        if (moved == 1) {
            platform.setItem(MISSILE_SLOT, stock.copy());
            platform.setChanged();
            completeOrder();
            pause("Ракета в слоте площадки");
            return;
        }
        if (order.submitted) {
            status = submittedLink != null && submittedLink.isDone()
                    ? "МЭ ждёт выдачи готового заказа" : "МЭ ждёт результата ранее запущенного заказа";
            return;
        }
        requestCrafting(grid, crafting, stockKey, source);
    }

    private void requestCrafting(IGrid grid, ICraftingService crafting, AEItemKey key, IActionSource source) {
        if (crafting.getRequestedAmount(key) > 0 || crafting.getCpus().stream().anyMatch(cpu -> {
            var job = cpu.getJobStatus();
            return job != null && key.equals(job.crafting().what());
        })) {
            pause("МЭ выполняет заказ");
            return;
        }
        if (!crafting.isCraftable(key)) {
            pause("В МЭ нет шаблона ракеты");
            return;
        }
        long now = level.getGameTime();
        if (pendingPlan == null) {
            if (now < nextPlan) return;
            if (crafting.getCpus().stream().noneMatch(cpu ->
                    !cpu.isBusy() && cpu.getSelectionMode() != CpuSelectionMode.PLAYER_ONLY)) {
                status = "Ожидает свободного процессора МЭ";
                return;
            }
            nextPlan = now + RETRY_INTERVAL;
            planningGrid = grid;
            pendingPlan = crafting.beginCraftingCalculation(level, () -> source, key, 1,
                    CalculationStrategy.REPORT_MISSING_ITEMS);
            status = "МЭ рассчитывает заказ";
            return;
        }
        if (!pendingPlan.isDone()) return;
        try {
            ICraftingPlan plan = pendingPlan.get();
            if (plan.simulation()) {
                nextPlan = now + MATERIALS_INTERVAL;
                status = "МЭ ожидает материалы";
                return;
            }
            if (key.equals(plan.finalOutput().what()) && plan.finalOutput().amount() == 1) {
                var cpu = crafting.getCpus().stream().filter(CraftingCPUCluster.class::isInstance)
                        .map(CraftingCPUCluster.class::cast).filter(candidate -> !candidate.isBusy()
                        && candidate.getAvailableStorage() >= plan.bytes()
                        && candidate.getSelectionMode() != CpuSelectionMode.PLAYER_ONLY).findFirst();
                if (cpu.isPresent()) {
                    var selected = cpu.get();
                    var submission = crafting.submitJob(plan, null, selected, true, source);
                    if (submission.successful()) {
                        // For a standalone job AE2 returns no requester link. The pinned CPU saves its own link.
                        submittedLink = selected.craftingLogic.getLastLink();
                        order.recordSubmission(submittedLink);
                        status = "МЭ выполняет заказ";
                    } else {
                        status = "МЭ отклонила заказ";
                    }
                } else {
                    status = "Ожидает подходящего процессора МЭ";
                }
            }
        } catch (CancellationException ignored) {
            nextPlan = now + RETRY_INTERVAL;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failed) {
            nextPlan = now + MATERIALS_INTERVAL;
            status = "Не удалось рассчитать заказ МЭ";
            LogUtils.getLogger().warn("Could not calculate a quad silo supply crafting job", failed.getCause());
        } finally {
            pendingPlan = null;
            planningGrid = null;
        }
    }

    private boolean nativeJobActive(ICraftingService crafting) {
        if (order.craftingId != null) {
            for (var cpu : crafting.getCpus()) {
                if (!(cpu instanceof CraftingCPUCluster cluster)) continue;
                var link = cluster.craftingLogic.getLastLink();
                if (link != null && order.craftingId.equals(link.getCraftingID())) {
                    submittedLink = link;
                    noticeCancellation();
                    return submittedLink != null && !submittedLink.isDone();
                }
            }
        }
        // A rebuilt CPU can leave the previously seen link detached. Trust the current grid for activity.
        noticeCancellation();
        return false;
    }

    private void noticeCancellation() {
        if (submittedLink == null || !submittedLink.isCanceled()) return;
        order.clearSubmission();
        submittedLink = null;
    }

    private void completeOrder() {
        order.setRequested(false);
        submittedLink = null;
    }

    private BlockEntityLaunchPadLarge platform() {
        return level.hasChunkAt(pad) && level.getBlockEntity(pad) instanceof BlockEntityLaunchPadLarge platform
                ? platform : null;
    }

    private IGridNode findOnlineNode() {
        if (!level.hasChunkAt(network)) return null;
        var host = PartHelper.getPartHost(level, network);
        if (host != null && host.getPart(null) != null) {
            var node = host.getPart(null).getGridNode();
            if (node != null && node.isActive()) return node;
        }
        for (Direction side : Direction.values()) {
            var node = GridHelper.getExposedNode(level, network, side);
            if (node != null && node.isActive()) return node;
        }
        return null;
    }

    String status() {
        return status;
    }

    boolean isRequested() {
        return order.requested;
    }

    void stop() {
        noticeCancellation();
        if (pendingPlan != null) pendingPlan.cancel(false);
        pendingPlan = null;
        planningGrid = null;
    }

    private void pause(String reason) {
        status = reason;
        stop();
    }

    private static final class OrderState extends SavedData {
        private static final Factory<OrderState> FACTORY = new Factory<>(OrderState::new, OrderState::load, null);

        private boolean requested;
        private boolean submitted;
        private UUID craftingId;

        private static OrderState load(CompoundTag tag, HolderLookup.Provider registries) {
            OrderState state = new OrderState();
            state.requested = tag.getBoolean("Requested");
            state.submitted = state.requested && tag.getBoolean("Submitted");
            if (state.submitted && tag.hasUUID("CraftingId")) state.craftingId = tag.getUUID("CraftingId");
            return state;
        }

        private void setRequested(boolean requested) {
            this.requested = requested;
            if (requested) setDirty();
            else clearSubmission();
        }

        private void recordSubmission(ICraftingLink link) {
            submitted = true;
            craftingId = link == null ? null : link.getCraftingID();
            setDirty();
        }

        private void clearSubmission() {
            submitted = false;
            craftingId = null;
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("Requested", requested);
            tag.putBoolean("Submitted", submitted);
            if (craftingId != null) tag.putUUID("CraftingId", craftingId);
            return tag;
        }
    }
}
