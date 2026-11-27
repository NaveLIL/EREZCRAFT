package pro.erez.interstice.vehicle;

import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.physics.impl.rapier.Rapier3D;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import java.util.concurrent.ConcurrentHashMap;

/** Rapier's normal state-only bakery cannot see a moving mechanism's controller.
 * Resolve only RD01 cells at upload time, and share immutable native geometry
 * across vehicles. The finite key space is 12,519 cell/pose combinations, with
 * no world, controller, position, vehicle UUID or light-state retained. */
public final class Rd01PhysicsColliders {
    private static final ConcurrentHashMap<Long,RapierVoxelColliderData> CACHE=new ConcurrentHashMap<>();
    public static RapierVoxelColliderData resolve(BlockGetter world,BlockPos at,BlockState state){
        Rd01Data.Cell cell;
        if(state.getBlock() instanceof Rd01Block)cell=Rd01Data.CELLS.get(state.getValue(Rd01Block.CELL));
        else if(state.getBlock() instanceof Rd01Block.Control)cell=Rd01Data.BY_POS.get(Rd01Data.CONTROL);
        else if(state.getBlock() instanceof Rd01WheelBlock)cell=Rd01Data.BY_POS.get(Rd01Data.MOUNTS.get(state.getValue(Rd01WheelBlock.SLOT)).pos());
        else return null;
        var controller=Rd01Block.controller(world,at,cell);
        int[] poses=controller==null?new int[Rd01Data.GROUPS.size()]:controller.collisionStates();
        long packed=cell.id();for(var group:cell.groups())packed=(packed<<6)|poses[group.index()];
        // Include group count: the variable-length packing must remain injective.
        long key=(packed<<2)|cell.groups().size();
        return CACHE.computeIfAbsent(key,unused->{
            var shape=Rd01Data.shape(cell,poses);if(shape.isEmpty())return RapierVoxelColliderData.EMPTY;
            var data=Rapier3D.createVoxelColliderEntry(PhysicsBlockPropertyHelper.getFriction(state),PhysicsBlockPropertyHelper.getVolume(state),PhysicsBlockPropertyHelper.getRestitution(state),false,null);
            shape.forAllBoxes((x0,y0,z0,x1,y1,z1)->data.addBox(new Vector3d(x0,y0,z0),new Vector3d(x1,y1,z1)));
            return data;
        });
    }
    private Rd01PhysicsColliders(){}
}
