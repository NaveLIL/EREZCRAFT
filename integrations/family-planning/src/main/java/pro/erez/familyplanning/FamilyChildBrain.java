package pro.erez.familyplanning;

import com.mojang.datafixers.util.Pair;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.tslat.smartbrainlib.api.core.BrainActivityGroup;
import net.tslat.smartbrainlib.api.core.behaviour.ExtendedBehaviour;
import net.tslat.smartbrainlib.api.core.sensor.ExtendedSensor;

final class FamilyChildBrain {
    private static final DeferredRegister<SensorType<?>> SENSORS =
        DeferredRegister.create(Registries.SENSOR_TYPE, FamilyPlanning.ID);
    private static final DeferredHolder<SensorType<?>, SensorType<Awareness>> AWARENESS =
        SENSORS.register("child_awareness", () -> new SensorType<>(Awareness::new));

    private FamilyChildBrain() {}

    static void register(IEventBus bus) {
        SENSORS.register(bus);
    }

    static List<ExtendedSensor<FamilyChild>> sensors() {
        return List.of(new Awareness());
    }

    static BrainActivityGroup<FamilyChild> core() {
        return BrainActivityGroup.coreTasks(new Recuperate());
    }

    static BrainActivityGroup<FamilyChild> idle() {
        return BrainActivityGroup.idleTasks(new HomeRoutine());
    }

    static BrainActivityGroup<FamilyChild> fight() {
        return BrainActivityGroup.fightTasks(new Defend());
    }

    private static final class Awareness extends ExtendedSensor<FamilyChild> {
        Awareness() {
            setScanRate(child -> 8);
        }

        @Override
        public SensorType<? extends ExtendedSensor<?>> type() {
            return AWARENESS.get();
        }

        @Override
        public List<MemoryModuleType<?>> memoriesUsed() {
            return List.of(MemoryModuleType.ATTACK_TARGET);
        }

        @Override
        protected void doTick(ServerLevel level, FamilyChild child) {
            var current = child.getTarget();
            if (child.canDefendAgainst(current)) return;
            if (current != null) child.getNavigation().stop();
            var target = child.readyToDefend()
                ? level.getEntitiesOfClass(Monster.class, child.getBoundingBox().inflate(8), child::canDefendAgainst)
                    .stream().min(Comparator.comparingDouble(child::distanceToSqr)).orElse(null)
                : null;
            child.setTarget(target);
        }
    }

    private abstract static class Action extends ExtendedBehaviour<FamilyChild> {
        Action(int interval) {
            cooldownFor(child -> interval);
        }

        @Override
        protected List<Pair<MemoryModuleType<?>, MemoryStatus>> getMemoryRequirements() {
            return List.of();
        }
    }

    private static final class Recuperate extends Action {
        Recuperate() {
            super(10);
        }

        @Override
        protected void start(FamilyChild child) {
            child.recover();
        }
    }

    private static final class HomeRoutine extends Action {
        HomeRoutine() {
            super(10);
        }

        @Override
        protected void start(FamilyChild child) {
            child.homeRoutine();
        }
    }

    private static final class Defend extends Action {
        Defend() {
            super(4);
        }

        @Override
        protected void start(FamilyChild child) {
            child.defend();
        }
    }
}
