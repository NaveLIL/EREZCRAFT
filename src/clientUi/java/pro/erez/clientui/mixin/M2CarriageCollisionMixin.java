package pro.erez.clientui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ContraptionCollider;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.ContraptionCollider", remap = false)
public abstract class M2CarriageCollisionMixin {
    @WrapOperation(method = "collideEntities", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/Entity;setPos(DDD)V"))
    private static void erez$keepPassengerBelowRoof(Entity rider, double x, double y, double z,
            Operation<Void> move, AbstractContraptionEntity contraption) {
        if (y <= rider.getY() + rider.maxUpStep()
                || !(rider instanceof LocalPlayer player) || player.isPassenger() || player.getAbilities().flying
                || !(contraption instanceof CarriageContraptionEntity car) || !erez$crossesM2Roof(car, player, x, y, z)) {
            move.call(rider, x, y, z);
        }
    }

    @Unique
    private static boolean erez$crossesM2Roof(CarriageContraptionEntity car, LocalPlayer player,
            double x, double y, double z) {
        String trainName = car.getContraptionName().getString();
        if (!trainName.startsWith("М2 · ")) return false;

        Vec3 local = ContraptionCollider.worldToLocalPos(player.position(), car);
        Vec3 destination = ContraptionCollider.worldToLocalPos(new Vec3(x, y, z), car);
        var blocks = car.getContraption().getBlocks();
        BlockPos ground = BlockPos.containing(local.x, local.y - 0.45, local.z);
        var floor = blocks.get(ground);
        var roof = blocks.get(ground.above(3));
        if (floor == null || !floor.state().is(Blocks.POLISHED_ANDESITE) || roof == null
                || !(roof.state().is(Blocks.SMOOTH_QUARTZ_SLAB) || roof.state().is(Blocks.PEARLESCENT_FROGLIGHT))) {
            return false;
        }
        // Contact with a side wall must not resolve by moving the player's feet through the cabin ceiling.
        double ceiling = ground.getY() + 3;
        return local.y < ceiling && destination.y >= ceiling;
    }
}
