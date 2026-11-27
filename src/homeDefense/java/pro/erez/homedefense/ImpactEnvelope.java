package pro.erez.homedefense;

import com.hbm.data.ExplosionData;
import com.hbm.entity.missile.EntityMissileBaseNT;
import com.hbm.entity.missile.EntityMissileCustom;
import com.hbm.entity.missile.EntityMissileTier4.EntityMissileDoomsday;
import com.hbm.entity.missile.EntityMissileTier4.EntityMissileDoomsdayRusted;
import com.hbm.entity.missile.EntityMissileTier4.EntityMissileMirv;
import com.hbm.entity.missile.EntityMissileTier4.EntityMissileNuclear;
import com.hbm.items.weapon.ItemCustomMissilePart.WarheadType;

/** The horizontal extent of known NTM gameplay effects from the planned impact. */
final class ImpactEnvelope {
    private ImpactEnvelope() {}

    static boolean reaches(HomeDefenseConfig site, EntityMissileBaseNT missile) {
        int x = missile.targetX;
        int z = missile.targetZ;
        if (site.covers(x, z)) return true;
        long dx = Math.max(0L, Math.max((long) site.minX() - x, (long) x - site.maxX()));
        long dz = Math.max(0L, Math.max((long) site.minZ() - z, (long) z - site.maxZ()));
        return Math.hypot(dx, dz) <= radius(missile);
    }

    private static double radius(EntityMissileBaseNT missile) {
        if (ExplosionData.DISABLE_NUCLEAR.get()) return 0;
        double standard = Math.max(0, ExplosionData.MISSILE_RADIUS.get());
        return switch (missile) {
            case EntityMissileDoomsdayRusted ignored -> mk5(standard, 100);
            case EntityMissileDoomsday ignored -> mk5(2 * standard, 100);
            case EntityMissileMirv ignored -> mk5(2 * standard, 0);
            case EntityMissileNuclear ignored -> mk5(standard, 0);
            case EntityMissileCustom custom -> modular(custom);
            default -> 0;
        };
    }

    private static double modular(EntityMissileCustom missile) {
        float radius = missile.getWarheadStrength();
        if (!Float.isFinite(radius) || radius <= 0) return 0;
        var warhead = missile.getWarheadType();
        if (warhead == WarheadType.NUCLEAR || warhead == WarheadType.TX) return mk5(radius, 0);
        return warhead == WarheadType.N2 ? 2.0 * radius : 0;
    }

    private static double mk5(double radius, int additionalFallout) {
        double fallout = Math.floor((2.5 * radius + additionalFallout)
                * Math.max(0, ExplosionData.FALLOUT_RANGE.get()) / 100.0);
        return Math.max(2 * radius, fallout);
    }
}
