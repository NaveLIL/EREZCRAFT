package pro.erez.freight;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** The destination ME network sees the authoritative factory bay as an ordinary storage provider. */
final class FactoryStorage implements IStorageProvider, MEStorage {
    private final ServerLevel level;
    private final BlockPos anchor;
    private final FreightData.Bay bay;
    private IStorageService service;
    private IGridNode node;

    FactoryStorage(ServerLevel level, BlockPos anchor, FreightData.Bay bay) {
        this.level = level;
        this.anchor = anchor;
        this.bay = bay;
        bay.addListener(ignored -> {
            if (service != null) service.invalidateCache();
        });
    }

    void refresh() {
        IGridNode current = findOnlineNode();
        IStorageService target = current == null ? null : current.getGrid().getStorageService();
        if (target != service) {
            detach();
            node = current;
            service = target;
            if (service != null) service.addGlobalStorageProvider(this);
        } else {
            node = current;
        }
    }

    void detach() {
        if (service != null) service.removeGlobalStorageProvider(this);
        service = null;
        node = null;
    }

    boolean online() {
        return service != null && node != null && node.isActive() && level.hasChunkAt(anchor);
    }

    private IGridNode findOnlineNode() {
        if (!level.hasChunkAt(anchor)) return null;
        var parts = PartHelper.getPartHost(level, anchor);
        if (parts != null && parts.getPart(Direction.SOUTH) != null) {
            var terminal = parts.getPart(Direction.SOUTH).getGridNode();
            if (terminal != null && terminal.isActive()) return terminal;
        }
        var host = level.getCapability(AECapabilities.IN_WORLD_GRID_NODE_HOST, anchor, null);
        if (host == null) return null;
        for (Direction side : Direction.values()) {
            IGridNode candidate = host.getGridNode(side);
            if (candidate != null && candidate.isActive()) return candidate;
        }
        return null;
    }

    @Override public void mountInventories(IStorageMounts mounts) { mounts.mount(this); }

    @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
        if (!(key instanceof AEItemKey item) || amount <= 0 || !online() || !level.getServer().isSameThread()) return 0;
        return bay.offer(item.toStack(), (int) Math.min(Integer.MAX_VALUE, amount), !mode.isSimulate());
    }

    @Override public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
        if (!(key instanceof AEItemKey item) || amount <= 0 || !online() || !level.getServer().isSameThread()) return 0;
        return bay.take(item.toStack(), (int) Math.min(Integer.MAX_VALUE, amount), !mode.isSimulate());
    }

    @Override public void getAvailableStacks(KeyCounter out) {
        if (!online()) return;
        for (int slot = 0; slot < bay.getContainerSize(); slot++) {
            var stack = bay.getItem(slot);
            if (!stack.isEmpty()) out.add(AEItemKey.of(stack), stack.getCount());
        }
    }

    @Override public Component getDescription() { return Component.literal("НС-01 · склад грузовой магистрали"); }
}
