package pro.erez.interstice.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;

/** Six short loaded-terrain probes keep both tools above their prepared road.
 * Called at 5 Hz while working; no chunk requests or terrain modifications. */
public final class Rd01ToolClearance {
    private static final org.joml.Matrix4d[] BLADE=bladePoses();
    private static org.joml.Matrix4d[] bladePoses(){
        for(var item:Rd01Data.metadata("kinematics")){var bone=item.getAsJsonObject();if(bone.get("channel").getAsInt()!=4)continue;var out=new org.joml.Matrix4d[17];for(int i=0;i<17;i++){var values=bone.getAsJsonArray("matrices").get(i).getAsJsonArray();var matrix=new double[16];for(int j=0;j<16;j++)matrix[j]=values.get(j).getAsDouble();out[i]=new org.joml.Matrix4d().set(matrix);}return out;}
        throw new ExceptionInInitializerError("RD01 blade motion missing");
    }
    private static Vec3 roller(Rd01Controller c,double x,double amount){
        double a=Math.toRadians(17)*amount,dy=-1.21,dz=4.95-3.20;
        return c.world(x,1.21+dy*Math.cos(a)+dz*Math.sin(a),3.20+dz*Math.cos(a)-dy*Math.sin(a));
    }
    public static float head(Rd01Controller c){
        var world=c.getLevel();var body=c.body();if(body==null)return 1;double required=0;
        for(double x:new double[]{-2.5,0,2.5}){
            var at=roller(c,x,0);var from=at.add(0,1.2,0);var to=at.add(0,-1.2,0);
            if(!world.hasChunkAt(BlockPos.containing(from))||!world.hasChunkAt(BlockPos.containing(to)))return 1;
            var ray=new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,net.minecraft.world.phys.shapes.CollisionContext.empty());((ClipContextExtension)(Object)ray).sable$setIgnoredSubLevel(body);
            var hit=world.clip(ray);if(hit.getType()==HitResult.Type.MISS)continue;
            double top=hit.getLocation().y;var pos=hit.getBlockPos();var state=world.getBlockState(pos);
            if(state.getBlock() instanceof RoadSurfaceBlock)top=pos.getY()+RoadSurfaceBlock.height(state,hit.getLocation().x-pos.getX(),hit.getLocation().z-pos.getZ());
            double wanted=top+.12;if(at.y>=wanted)continue;
            double lo=0,hi=1;for(int i=0;i<7;i++){double mid=(lo+hi)/2;if(roller(c,x,mid).y<wanted)lo=mid;else hi=mid;}required=Math.max(required,hi);
        }
        return (float)(Math.ceil(required*Rd01Data.STEPS)/Rd01Data.STEPS);
    }
    private static Vec3 blade(Rd01Controller c,double x,int pose){var point=BLADE[pose].transformPosition(new org.joml.Vector3d(x,.125,-4.42));return c.world(point.x,point.y,point.z);}
    public static float blade(Rd01Controller c){
        var world=c.getLevel();var body=c.body();if(body==null)return 1;int required=0;
        for(double x:new double[]{-2.1,0,2.1}){
            var at=blade(c,x,0);var from=at.add(0,1.5,0);var to=at.add(0,-1.5,0);
            if(!world.hasChunkAt(BlockPos.containing(from))||!world.hasChunkAt(BlockPos.containing(to)))return 1;
            var ray=new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,net.minecraft.world.phys.shapes.CollisionContext.empty());((ClipContextExtension)(Object)ray).sable$setIgnoredSubLevel(body);
            var hit=world.clip(ray);if(hit.getType()==HitResult.Type.MISS)continue;double top=hit.getLocation().y;var pos=hit.getBlockPos();var state=world.getBlockState(pos);
            if(state.getBlock() instanceof RoadSurfaceBlock)top=pos.getY()+RoadSurfaceBlock.height(state,hit.getLocation().x-pos.getX(),hit.getLocation().z-pos.getZ());
            int pose=0;while(pose<Rd01Data.STEPS&&blade(c,x,pose).y<top+.12)pose++;required=Math.max(required,pose);
        }
        return required/(float)Rd01Data.STEPS;
    }
    private Rd01ToolClearance(){}
}
