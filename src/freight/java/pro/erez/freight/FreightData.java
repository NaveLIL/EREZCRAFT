package pro.erez.freight;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** All route cargo is saved together. The ship, lift and train never keep their own copies of it. */
final class FreightData extends SavedData {
    private static final int SCHEMA_VERSION = 1;
    private static final int SLOTS = 9;
    private static final Factory<FreightData> FACTORY = new Factory<>(FreightData::new, FreightData::load);

    enum Direction { TO_FACTORY, TO_SHIP }
    enum Stage { CRANE, LIFT, RAIL, UNLOAD }

    /** Stops and machines belong to one route in the current dimension. */
    record Route(UUID owner, BlockPos berth, BlockPos dockLamp, BlockPos liftBottom, BlockPos liftTop,
                 BlockPos loadStation, BlockPos factoryStation, BlockPos factoryGrid) {
        Route {
            berth = berth.immutable();
            dockLamp = dockLamp.immutable();
            liftBottom = liftBottom.immutable();
            liftTop = liftTop.immutable();
            loadStation = loadStation.immutable();
            factoryStation = factoryStation.immutable();
            factoryGrid = factoryGrid.immutable();
            if (liftBottom.getX() != liftTop.getX() || liftBottom.getZ() != liftTop.getZ()
                    || liftBottom.getY() >= liftTop.getY() || loadStation.equals(factoryStation)) {
                throw new IllegalArgumentException("Invalid freight route geometry");
            }
        }

        private void save(CompoundTag tag) {
            tag.putUUID("Owner", owner);
            tag.putLong("Berth", berth.asLong());
            tag.putLong("DockLamp", dockLamp.asLong());
            tag.putLong("LiftBottom", liftBottom.asLong());
            tag.putLong("LiftTop", liftTop.asLong());
            tag.putLong("LoadStation", loadStation.asLong());
            tag.putLong("FactoryStation", factoryStation.asLong());
            tag.putLong("FactoryGrid", factoryGrid.asLong());
        }

        private static Route load(CompoundTag tag) {
            return new Route(tag.getUUID("Owner"), BlockPos.of(tag.getLong("Berth")), BlockPos.of(tag.getLong("DockLamp")),
                    BlockPos.of(tag.getLong("LiftBottom")), BlockPos.of(tag.getLong("LiftTop")),
                    BlockPos.of(tag.getLong("LoadStation")), BlockPos.of(tag.getLong("FactoryStation")),
                    BlockPos.of(tag.getLong("FactoryGrid")));
        }
    }

    record Shipment(UUID id, Direction direction, Stage stage, int progress) {
        Shipment {
            if (progress < 0) throw new IllegalArgumentException("Negative freight progress");
        }
    }

    private final Bay shipBay = new Bay();
    private final Bay factoryBay = new Bay();
    private final Bay freight = new Bay();
    private Route route;
    private UUID shipId;
    private UUID trainId;
    private Shipment shipment;

    static FreightData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "erez_freight");
    }

    Route route() { return route; }
    UUID shipId() { return shipId; }
    UUID trainId() { return trainId; }
    Shipment shipment() { return shipment; }
    Bay shipBay() { return shipBay; }
    Bay factoryBay() { return factoryBay; }

    boolean register(Route value) {
        if (route != null) return false;
        route = value;
        setDirty();
        return true;
    }

    boolean bindShip(UUID value) {
        if (route == null || shipment != null || !shipBay.isEmpty()) return false;
        shipId = value;
        setDirty();
        return true;
    }

    boolean bindTrain(UUID value) {
        if (route == null || shipment != null) return false;
        trainId = value;
        setDirty();
        return true;
    }

    boolean dispatch(Direction direction) {
        if (route == null || shipment != null || shipId == null || trainId == null) return false;
        Bay source = direction == Direction.TO_FACTORY ? shipBay : factoryBay;
        if (source.isEmpty() || !freight.isEmpty()) return false;
        freight.replace(source.snapshot());
        source.clearContent();
        shipment = new Shipment(UUID.randomUUID(), direction,
                direction == Direction.TO_FACTORY ? Stage.CRANE : Stage.RAIL, 0);
        setDirty();
        return true;
    }

    void advance(int progress) {
        if (progress <= shipment.progress()) return;
        shipment = new Shipment(shipment.id(), shipment.direction(), shipment.stage(), progress);
        setDirty();
    }

    void finishStage() {
        Stage next = switch (shipment.stage()) {
            case CRANE -> shipment.direction() == Direction.TO_FACTORY ? Stage.LIFT : Stage.UNLOAD;
            case LIFT -> shipment.direction() == Direction.TO_FACTORY ? Stage.RAIL : Stage.CRANE;
            case RAIL -> shipment.direction() == Direction.TO_FACTORY ? Stage.UNLOAD : Stage.LIFT;
            case UNLOAD -> throw new IllegalStateException("Use deliver at the terminal");
        };
        shipment = new Shipment(shipment.id(), shipment.direction(), next, 0);
        setDirty();
    }

    boolean deliver() {
        if (shipment == null || shipment.stage() != Stage.UNLOAD) return false;
        Bay destination = shipment.direction() == Direction.TO_FACTORY ? factoryBay : shipBay;
        var planned = destination.snapshot();
        for (ItemStack part : freight.snapshot()) {
            if (!part.isEmpty() && insert(planned, part, part.getCount()) != part.getCount()) return false;
        }
        destination.replace(planned);
        freight.clearContent();
        shipment = null;
        setDirty();
        return true;
    }

    private static int insert(NonNullList<ItemStack> stacks, ItemStack key, int count) {
        int remaining = count;
        for (ItemStack present : stacks) {
            if (remaining == 0) return count;
            if (!present.isEmpty() && ItemStack.isSameItemSameComponents(present, key)) {
                int added = Math.min(remaining, Math.max(0, present.getMaxStackSize() - present.getCount()));
                present.grow(added);
                remaining -= added;
            }
        }
        for (int i = 0; i < stacks.size() && remaining > 0; i++) {
            if (stacks.get(i).isEmpty()) {
                int added = Math.min(remaining, key.getMaxStackSize());
                stacks.set(i, key.copyWithCount(added));
                remaining -= added;
            }
        }
        return count - remaining;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Version", SCHEMA_VERSION);
        if (route != null) {
            CompoundTag info = new CompoundTag();
            route.save(info);
            tag.put("Route", info);
        }
        if (shipId != null) tag.putUUID("Ship", shipId);
        if (trainId != null) tag.putUUID("Train", trainId);
        if (shipment != null) {
            CompoundTag job = new CompoundTag();
            job.putUUID("Id", shipment.id());
            job.putString("Direction", shipment.direction().name());
            job.putString("Stage", shipment.stage().name());
            job.putInt("Progress", shipment.progress());
            tag.put("Shipment", job);
        }
        tag.put("ShipBay", shipBay.write(registries));
        tag.put("FactoryBay", factoryBay.write(registries));
        tag.put("Cargo", freight.write(registries));
        return tag;
    }

    private static FreightData load(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.getInt("Version") != SCHEMA_VERSION) throw new IllegalArgumentException("Unknown freight save version");
        FreightData data = new FreightData();
        if (tag.contains("Route", Tag.TAG_COMPOUND)) data.route = Route.load(tag.getCompound("Route"));
        if (tag.hasUUID("Ship")) data.shipId = tag.getUUID("Ship");
        if (tag.hasUUID("Train")) data.trainId = tag.getUUID("Train");
        if (tag.contains("Shipment", Tag.TAG_COMPOUND)) {
            CompoundTag job = tag.getCompound("Shipment");
            data.shipment = new Shipment(job.getUUID("Id"), Direction.valueOf(job.getString("Direction")),
                    Stage.valueOf(job.getString("Stage")), job.getInt("Progress"));
        }
        data.shipBay.read(tag.getCompound("ShipBay"), registries);
        data.factoryBay.read(tag.getCompound("FactoryBay"), registries);
        data.freight.read(tag.getCompound("Cargo"), registries);
        if ((data.shipment == null) != data.freight.isEmpty()
                || (data.shipment != null && (data.route == null || data.shipId == null || data.trainId == null))) {
            throw new IllegalArgumentException("Freight manifest and cargo disagree");
        }
        data.setDirty(false);
        return data;
    }

    final class Bay extends SimpleContainer {
        private Bay() { super(SLOTS); }

        @Override public void setChanged() {
            FreightData.this.setDirty();
            super.setChanged();
        }

        int offer(ItemStack key, int count, boolean execute) {
            if (key.isEmpty() || count <= 0) return 0;
            var stacks = snapshot();
            int inserted = insert(stacks, key, count);
            if (execute && inserted > 0) replace(stacks);
            return inserted;
        }

        int take(ItemStack key, int count, boolean execute) {
            if (key.isEmpty() || count <= 0) return 0;
            int taken = 0;
            for (int i = 0; i < getContainerSize() && taken < count; i++) {
                ItemStack value = getItem(i);
                if (value.isEmpty() || !ItemStack.isSameItemSameComponents(value, key)) continue;
                int units = Math.min(value.getCount(), count - taken);
                if (execute) removeItem(i, units);
                taken += units;
            }
            return taken;
        }

        private NonNullList<ItemStack> snapshot() {
            var stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
            for (int i = 0; i < stacks.size(); i++) stacks.set(i, getItem(i).copy());
            return stacks;
        }

        private void replace(NonNullList<ItemStack> stacks) {
            for (int i = 0; i < stacks.size(); i++) setItem(i, stacks.get(i));
        }

        private CompoundTag write(HolderLookup.Provider registries) {
            return ContainerHelper.saveAllItems(new CompoundTag(), snapshot(), registries);
        }

        private void read(CompoundTag tag, HolderLookup.Provider registries) {
            var stacks = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, stacks, registries);
            replace(stacks);
        }
    }
}
