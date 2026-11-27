package pro.erez.freight;

import java.util.Arrays;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class FreightRun {
    private static final int CRANE_TICKS = 96;
    private static final int LIFT_TICKS_PER_BLOCK = 4;
    private static final int RAIL_TRANSFER_TICKS = 32;
    private static final double CRANE_BEAM = 45;

    private final ServerLevel level;
    private final FreightData data;
    private final FactoryStorage factory;
    private final FreightDisplay parcel = new FreightDisplay(Blocks.BARREL.defaultBlockState());
    private final FreightDisplay equipment = new FreightDisplay(Blocks.CUT_COPPER.defaultBlockState());
    private final FreightDisplay trolley = new FreightDisplay(Blocks.WAXED_CUT_COPPER.defaultBlockState());
    private final FreightDisplay[] cable = new FreightDisplay[9];
    private String message = "Маршрут свободен";

    FreightRun(ServerLevel level, FreightData data) {
        this.level = level;
        this.data = data;
        Arrays.setAll(cable, i -> new FreightDisplay(Blocks.CHAIN.defaultBlockState()));
        factory = new FactoryStorage(level, data.route().factoryGrid(), data.factoryBay());
        factory.refresh();
    }

    String message() { return message; }
    boolean factoryOnline() { return factory.online(); }

    void tick() {
        if (level.getGameTime() % 20 == 0) factory.refresh();
        FreightData.Shipment job = data.shipment();
        if (job == null) {
            message = "Маршрут свободен";
            hide();
            return;
        }
        switch (job.stage()) {
            case CRANE -> crane(job);
            case LIFT -> lift(job);
            case RAIL -> rail(job);
            case UNLOAD -> unload(job);
        }
    }

    void close() {
        factory.detach();
        hide();
    }

    private void crane(FreightData.Shipment job) {
        FreightData.Route route = data.route();
        FreightShip ship = FreightShip.find(level, data.shipId());
        Vec3 lift = center(route.liftBottom());
        if (!dockReady(level, route) || ship == null || !ship.atBerth(route)) {
            message = "Кран ждёт «Скат» у открытого причала";
            Vec3 hold = job.progress() == 0 ? (factoryward(job) ? null : lift)
                    : cranePosition(center(route.berth()), lift, job.progress(), factoryward(job));
            placeCrane(hold);
            return;
        }
        int progress = job.progress() + 1;
        Vec3 next = cranePosition(ship.cargoPosition(), lift, progress, factoryward(job));
        if (!clear(next)) {
            message = "Путь крана перекрыт";
            placeCrane(cranePosition(ship.cargoPosition(), lift, job.progress(), factoryward(job)));
            return;
        }
        message = "Кран переносит контейнер";
        placeCrane(next);
        if (progress >= CRANE_TICKS) data.finishStage();
        else data.advance(progress);
    }

    private void lift(FreightData.Shipment job) {
        hideCrane();
        var route = data.route();
        Vec3 from = center(factoryward(job) ? route.liftBottom() : route.liftTop());
        Vec3 to = center(factoryward(job) ? route.liftTop() : route.liftBottom());
        int duration = Math.abs(route.liftTop().getY() - route.liftBottom().getY()) * LIFT_TICKS_PER_BLOCK;
        int progress = job.progress() + 1;
        Vec3 position = from.lerp(to, Math.min(1, (double) progress / duration));
        if (!clear(position)) {
            message = "Шахта перекрыта или её чанк выгружен";
            placeLift(from.lerp(to, Math.min(1, (double) job.progress() / duration)));
            return;
        }
        message = factoryward(job) ? "Платформа поднимается" : "Платформа опускается";
        placeLift(position);
        if (progress >= duration) data.finishStage();
        else data.advance(progress);
    }

    private void rail(FreightData.Shipment job) {
        hideCrane();
        equipment.remove();
        var route = data.route();
        var load = FreightRail.station(level, factoryward(job) ? route.loadStation() : route.factoryStation());
        var unload = FreightRail.station(level, factoryward(job) ? route.factoryStation() : route.loadStation());
        Train train = FreightRail.boundTrain(data);
        Vec3 lift = center(route.liftTop());
        Vec3 factoryPad = center(route.factoryGrid().south()).add(0, .1, 0);
        Vec3 source = factoryward(job) ? lift : factoryPad;
        Vec3 target = factoryward(job) ? factoryPad : lift;
        if (train == null || load == null || unload == null) {
            message = "Контейнер ждёт грузовой поезд и обе станции";
            parcel.move(level, job.progress() == 0 ? source : null);
            return;
        }
        Vec3 onTrain = FreightRail.cargoPosition(level, train);
        if (job.progress() < RAIL_TRANSFER_TICKS) {
            if (!FreightRail.arrived(train, load)) {
                message = "Поезд идёт порожним к погрузке";
                if (level.getGameTime() % 20 == 0 && !FreightRail.send(train, load)) message = "Путь к погрузке недоступен";
                parcel.move(level, source);
                return;
            }
            transfer(source, onTrain, job.progress() + 1);
            return;
        }
        if (FreightRail.arrived(train, unload)) {
            if (job.progress() >= RAIL_TRANSFER_TICKS * 2) data.finishStage();
            else transfer(onTrain, target, job.progress() + 1);
            return;
        }
        message = "Контейнер на грузовом вагоне";
        if (level.getGameTime() % 20 == 0 && !FreightRail.send(train, unload)) message = "Поезд с грузом ждёт свободные пути";
        parcel.move(level, onTrain);
    }

    private void transfer(Vec3 from, Vec3 to, int next) {
        if (from == null || to == null) return;
        double progress = (double) ((next - 1) % RAIL_TRANSFER_TICKS + 1) / RAIL_TRANSFER_TICKS;
        Vec3 at = from.lerp(to, progress).add(0, Math.sin(progress * Math.PI) * 1.2, 0);
        message = "Перегрузка на верхней станции";
        parcel.move(level, at);
        data.advance(next);
    }

    private void unload(FreightData.Shipment job) {
        hideCrane();
        var route = data.route();
        equipment.remove();
        if (factoryward(job)) {
            parcel.move(level, center(route.factoryGrid()).add(0, 1, 0));
            if (!factory.online()) {
                message = "Груз ждёт питания МЕ-сети завода";
                return;
            }
        } else {
            FreightShip ship = FreightShip.find(level, data.shipId());
            parcel.move(level, ship != null ? ship.cargoPosition() : center(route.berth()));
            if (ship == null || !ship.atBerth(route) || !dockReady(level, route)) {
                message = "Груз ждёт «Скат» у причала";
                return;
            }
        }
        if (data.deliver()) {
            message = "Груз доставлен";
            hide();
        } else {
            message = "На принимающем складе нет места для всей партии";
        }
    }

    static boolean dockReady(ServerLevel level, FreightData.Route route) {
        BlockPos lamp = route.dockLamp();
        if (!level.hasChunkAt(lamp)) return false;
        var state = level.getBlockState(lamp);
        return state.is(Blocks.REDSTONE_LAMP) && state.getValue(RedstoneLampBlock.LIT);
    }

    private boolean clear(Vec3 point) {
        AABB bounds = new AABB(point.x - .45, point.y + .01, point.z - .45,
                point.x + .45, point.y + .95, point.z + .45);
        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ);
        return level.hasChunksAt(min, max) && !level.getBlockCollisions(null, bounds).iterator().hasNext()
                && !level.containsAnyLiquid(bounds);
    }

    private static Vec3 center(BlockPos pos) { return Vec3.atBottomCenterOf(pos); }

    private static boolean factoryward(FreightData.Shipment job) { return job.direction() == FreightData.Direction.TO_FACTORY; }

    private static Vec3 cranePosition(Vec3 ship, Vec3 lift, int progress, boolean inward) {
        double time = Math.clamp((double) progress / CRANE_TICKS, 0, 1);
        if (!inward) time = 1 - time;
        double raised = Math.max(ship.y, lift.y) + 2.75;
        Vec3 raisedShip = new Vec3(ship.x, raised, ship.z);
        Vec3 raisedLift = new Vec3(lift.x, raised, lift.z);
        if (time < .25) return ship.lerp(raisedShip, time / .25);
        if (time < .75) return raisedShip.lerp(raisedLift, (time - .25) / .5);
        return raisedLift.lerp(lift, (time - .75) / .25);
    }

    private void placeCrane(Vec3 point) {
        parcel.move(level, point);
        equipment.move(level, point == null ? null : point.add(0, 1, 0));
        if (point == null) {
            hideCrane();
            return;
        }
        trolley.move(level, new Vec3(point.x, CRANE_BEAM - 1, point.z));
        double from = point.y + 1.8;
        double to = CRANE_BEAM - .7;
        int count = Math.clamp((int) Math.ceil(to - from), 0, cable.length);
        for (int i = 0; i < cable.length; i++) {
            cable[i].move(level, i < count ? new Vec3(point.x, from + (to - from) * i / count, point.z) : null);
        }
    }

    private void placeLift(Vec3 point) {
        parcel.move(level, point);
        equipment.move(level, point.add(0, -1, 0));
    }

    private void hide() {
        parcel.remove();
        equipment.remove();
        hideCrane();
    }

    private void hideCrane() {
        trolley.remove();
        for (var link : cable) link.remove();
    }
}
