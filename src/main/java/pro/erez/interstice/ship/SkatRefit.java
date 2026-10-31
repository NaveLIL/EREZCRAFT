package pro.erez.interstice.ship;

import net.minecraft.world.level.Level;
import pro.erez.interstice.vehicle.VehicleAccess;

/** Bounded, idempotent retrofit. Never replaces a foreign block or inventory. */
public final class SkatRefit {
    public static boolean apply(SkatHelmEntity helm){
        var world=helm.getLevel();var origin=helm.origin();boolean complete=true;
        for(var cargo:SkatData.CARGO)if(cargo.deck()){
            var pos=origin.offset(cargo.anchor());if(!world.hasChunkAt(pos)){complete=false;continue;}
            var state=world.getBlockState(pos);var entity=world.getBlockEntity(pos);
            if(entity instanceof SkatCargoEntity)continue;
            var expected=SkatData.at(cargo.anchor());
            if(entity==null&&state.is(SkatShips.PART.get())&&state.getValue(SkatData.CELL)==expected.id())world.setBlock(pos,SkatShips.state(expected),3);
        }
        for(int id:SkatUsabilityData.REFIT){
            var c=SkatData.cell(id);var pos=origin.offset(c.pos());if(!world.hasChunkAt(pos)){complete=false;continue;}
            var state=world.getBlockState(pos);if(state.is(SkatShips.PART.get())&&state.getValue(SkatData.CELL)==id)continue;
            if(!state.isAir()||world.getBlockEntity(pos)!=null)continue;
            var body=dev.ryanhcode.sable.Sable.HELPER.getContaining(helm);
            var bounds=new net.minecraft.world.phys.AABB(pos).inflate(.04).expandTowards(0,-.4,0);
            if(body!=null){net.minecraft.world.phys.AABB result=null;for(int i=0;i<8;i++){var p=body.logicalPose().transformPosition(new org.joml.Vector3d((i&1)==0?bounds.minX:bounds.maxX,(i&2)==0?bounds.minY:bounds.maxY,(i&4)==0?bounds.minZ:bounds.maxZ));var b=new net.minecraft.world.phys.AABB(p.x,p.y,p.z,p.x,p.y,p.z);result=result==null?b:result.minmax(b);}bounds=result;}
            if(!world.getEntities(null,bounds).isEmpty()){complete=false;continue;}
            world.setBlock(pos,SkatShips.state(c),3);
        }
        return complete;
    }
    private SkatRefit(){}
}
