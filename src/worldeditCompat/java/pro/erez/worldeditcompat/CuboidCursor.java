package pro.erez.worldeditcompat;

import com.sk89q.worldedit.math.BlockVector3;
import org.jetbrains.annotations.Nullable;

/** Visits a cuboid one complete X/Z chunk column at a time, from bottom to top within each column. */
final class CuboidCursor {
    private final BlockVector3 minimum;
    private final BlockVector3 maximum;
    private int firstX;
    private int lastX;
    private int firstZ;
    private int lastZ;
    private int x;
    private int y;
    private int z;
    private boolean exhausted;

    CuboidCursor(BlockVector3 minimum, BlockVector3 maximum) {
        this.minimum = minimum;
        this.maximum = maximum;
        beginColumn(minimum.x(), minimum.z());
    }

    @Nullable BlockVector3 current() {
        return exhausted ? null : BlockVector3.at(x, y, z);
    }

    void advance() {
        if (exhausted) {
            return;
        }
        if (x < lastX) {
            x++;
            return;
        }
        x = firstX;
        if (z < lastZ) {
            z++;
            return;
        }
        z = firstZ;
        if (y < maximum.y()) {
            y++;
            return;
        }

        if (lastX < maximum.x()) {
            beginColumn(lastX + 1, firstZ);
        } else if (lastZ < maximum.z()) {
            beginColumn(minimum.x(), lastZ + 1);
        } else {
            exhausted = true;
        }
    }

    private void beginColumn(int nextX, int nextZ) {
        firstX = x = nextX;
        firstZ = z = nextZ;
        y = minimum.y();
        lastX = Math.min(nextX | 15, maximum.x());
        lastZ = Math.min(nextZ | 15, maximum.z());
    }
}
