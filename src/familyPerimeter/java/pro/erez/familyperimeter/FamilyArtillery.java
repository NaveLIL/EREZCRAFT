package pro.erez.familyperimeter;

import com.hbm.blockentity.turret.BlockEntityTurretBaseNT;
import com.hbm.blockentity.turret.BlockEntityTurretArty;
import com.hbm.blockentity.turret.BlockEntityTurretHIMARS;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import java.util.UUID;

public final class FamilyArtillery {
    private static final UUID KIZYA = UUID.fromString("f644c73e-3c3f-4bbd-83e5-074e8c552b31");
    private static final BlockPos HENRY = new BlockPos(-806,97,3042);
    private static final BlockPos GREG = new BlockPos(-762,106,3011);

    private FamilyArtillery() {}

    public static boolean manages(BlockEntityTurretBaseNT turret) {
        return turret.getLevel() instanceof ServerLevel level && level == level.getServer().overworld()
                && (turret instanceof BlockEntityTurretHIMARS && HENRY.equals(turret.getBlockPos())
                || turret instanceof BlockEntityTurretArty && GREG.equals(turret.getBlockPos()));
    }

    public static boolean permits(BlockEntityTurretBaseNT turret, Entity target) {
        if (!manages(turret) || !turret.isOn || target == null || target.level()!=turret.getLevel()) return false;
        return eligible(FamilyPerimeter.artilleryAccess(turret), target);
    }

    private static boolean eligible(FamilyClaim.Access access, Entity target) {
        return access != null && target instanceof LivingEntity living && living.isAlive()
                && !KIZYA.equals(living.getUUID()) && access.unclaimed(living.blockPosition())
                && FamilyPerimeter.eligible(access, living);
    }

    static void activate(ServerLevel level) {
        for (var pos : new BlockPos[]{HENRY, GREG}) {
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof BlockEntityTurretBaseNT turret)
                    || !manages(turret) || FamilyPerimeter.artilleryAccess(turret) == null) continue;
            if (turret instanceof BlockEntityTurretHIMARS henry && henry.mode != 0) {
                henry.mode = 0;
                henry.setChanged();
            } else if (turret instanceof BlockEntityTurretArty greg && greg.mode != 0) {
                greg.mode = 0;
                greg.setChanged();
            }
        }
    }
}
