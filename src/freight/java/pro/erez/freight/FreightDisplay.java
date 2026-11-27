package pro.erez.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A disposable model of a freight mechanism. Contents exist only in FreightData. */
final class FreightDisplay {
    static final String TAG = "erez_freight_projection";
    private final BlockState model;
    private Display.BlockDisplay display;

    FreightDisplay(BlockState model) { this.model = model; }

    void move(ServerLevel level, Vec3 at) {
        if (at == null || !level.hasChunkAt(BlockPos.containing(at))) {
            remove();
            return;
        }
        Vec3 corner = at.add(-.5, 0, -.5);
        if (display == null || display.isRemoved()) {
            Display.BlockDisplay created = EntityType.BLOCK_DISPLAY.create(level);
            if (created == null) return;
            CompoundTag config = new CompoundTag();
            config.put("block_state", NbtUtils.writeBlockState(model));
            config.putInt(Display.TAG_POS_ROT_INTERPOLATION_DURATION, 3);
            config.putFloat("width", 1.5f);
            config.putFloat("height", 1.5f);
            created.load(config);
            created.addTag(TAG);
            created.setPos(corner);
            if (level.addFreshEntity(created)) display = created;
        } else {
            display.setPos(corner);
        }
    }

    void remove() {
        if (display != null) display.discard();
        display = null;
    }
}
