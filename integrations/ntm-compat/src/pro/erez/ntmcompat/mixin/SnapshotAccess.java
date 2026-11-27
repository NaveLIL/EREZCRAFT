package pro.erez.ntmcompat.mixin;

import com.hbm.util.SectionSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=SectionSnapshot.class,remap=false)
public interface SnapshotAccess {
    @Accessor("changed") void erez$changed(long mask);
}
