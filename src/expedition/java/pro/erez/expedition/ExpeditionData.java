package pro.erez.expedition;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;

final class ExpeditionData extends SavedData {
    private static final Factory<ExpeditionData> FACTORY = new Factory<>(ExpeditionData::new, ExpeditionData::load);
    private static final int FORMAT = 1;
    static final int BATCH_TICKS = 200;
    static final int STOCK_SIZE = 9;

    enum Site { PLATFORM, TERMINAL }

    static final class Build {
        final BlockPos origin;
        boolean complete;

        Build(BlockPos origin, boolean complete) {
            this.origin = origin.immutable();
            this.complete = complete;
        }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putLong("Anchor", origin.asLong());
            tag.putBoolean("Complete", complete);
            return tag;
        }

        static Build read(CompoundTag tag) {
            return new Build(BlockPos.of(tag.getLong("Anchor")), tag.getBoolean("Complete"));
        }
    }

    private Build platform;
    private Build terminal;
    private int repairs;
    private int remaining;
    private int cycles;
    final Stock stock = new Stock(this::setDirty);

    static ExpeditionData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "erez_expedition_port");
    }

    Build build(Site which) { return which == Site.PLATFORM ? platform : terminal; }

    void prepare(Site which, BlockPos origin) {
        if (build(which) != null) throw new IllegalStateException("The expedition site is already reserved");
        var build = new Build(origin, false);
        if (which == Site.PLATFORM) platform = build;
        else terminal = build;
        setDirty();
    }

    void finish(Site which) {
        build(which).complete = true;
        setDirty();
    }

    boolean ready() { return platform != null && platform.complete; }
    int repairs() { return repairs; }
    int remaining() { return remaining; }
    int cycles() { return cycles; }

    void repair() {
        if (repairs >= 2) throw new IllegalStateException("The extractor is already repaired");
        repairs++;
        setDirty();
    }

    boolean start() {
        if (repairs != 2 || remaining != 0 || !stock.isEmpty()) return false;
        remaining = BATCH_TICKS;
        setDirty();
        return true;
    }

    boolean tick() {
        if (remaining <= 0) return false;
        remaining--;
        if (remaining == 0) {
            stock.setItem(0, new ItemStack(Items.RAW_COPPER, 24));
            var sample = new ItemStack(Items.RAW_GOLD, 8);
            sample.set(DataComponents.CUSTOM_NAME, Component.literal("Проба рудного пласта"));
            stock.setItem(1, sample);
            cycles++;
        }
        setDirty();
        return remaining == 0;
    }

    private static ExpeditionData load(CompoundTag tag, HolderLookup.Provider lookup) {
        if (tag.getInt("Version") != FORMAT) throw new IllegalStateException("Unknown expedition save format");
        var data = new ExpeditionData();
        if (tag.contains("Platform", Tag.TAG_COMPOUND)) data.platform = Build.read(tag.getCompound("Platform"));
        if (tag.contains("Terminal", Tag.TAG_COMPOUND)) data.terminal = Build.read(tag.getCompound("Terminal"));
        data.repairs = Math.clamp(tag.getInt("Repairs"), 0, 2);
        data.remaining = Math.clamp(tag.getInt("Remaining"), 0, BATCH_TICKS);
        data.cycles = Math.max(0, tag.getInt("Cycles"));
        var items = NonNullList.withSize(STOCK_SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, lookup);
        for (int slot = 0; slot < STOCK_SIZE; slot++) data.stock.setItem(slot, items.get(slot));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.putInt("Version", FORMAT);
        if (platform != null) tag.put("Platform", platform.write());
        if (terminal != null) tag.put("Terminal", terminal.write());
        tag.putInt("Repairs", repairs);
        tag.putInt("Remaining", remaining);
        tag.putInt("Cycles", cycles);
        var items = NonNullList.withSize(STOCK_SIZE, ItemStack.EMPTY);
        for (int slot = 0; slot < STOCK_SIZE; slot++) items.set(slot, stock.getItem(slot));
        ContainerHelper.saveAllItems(tag, items, lookup);
        return tag;
    }

    static final class Stock extends SimpleContainer {
        private final Runnable dirty;

        Stock(Runnable dirty) {
            super(STOCK_SIZE);
            this.dirty = dirty;
        }

        @Override public void setChanged() {
            super.setChanged();
            dirty.run();
        }
    }
}
