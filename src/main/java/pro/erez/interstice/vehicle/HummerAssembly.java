package pro.erez.interstice.vehicle;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

/** Whole-site and existing-body preflight before any write. No overlapping spawns. */
public final class HummerAssembly {
    public static CompletableFuture<ServerSubLevel> create(ServerLevel level,BlockPos origin){return create(level,origin,null);}
    public static CompletableFuture<ServerSubLevel> create(ServerLevel level,BlockPos origin,UUID owner){
        var occupied=new AABB(origin).inflate(0).expandTowards(0,3,0).inflate(1.7,0,2.8);
        var container=SubLevelContainer.getContainer(level);
        if(container!=null)for(var body:container.getAllSubLevels()){var b=body.getPlot().getBoundingBox();AABB world=null;for(double x:new double[]{b.minX(),b.maxX()+1.})for(double y:new double[]{b.minY(),b.maxY()+1.})for(double z:new double[]{b.minZ(),b.maxZ()+1.}){var p=body.logicalPose().transformPosition(new Vector3d(x,y,z));var point=new AABB(p.x,p.y,p.z,p.x,p.y,p.z);world=world==null?point:world.minmax(point);}if(world!=null&&world.intersects(occupied))throw new IllegalArgumentException("Hummer overlaps an existing vehicle");}
        // A blueprint user commonly stands inside the requested site. Reserve a
        // checked exit for that creator, while retaining every other entity check.
        ServerPlayer creator=owner==null?null:level.getPlayerByUUID(owner) instanceof ServerPlayer p?p:null;
        double[] exit=null;
        if(creator!=null&&creator.isCreative()&&occupied.intersects(creator.getBoundingBox())){
            for(var point:EitanSpawnSite.exits(origin.getX(),origin.getY(),origin.getZ())){
                var at=BlockPos.containing(point[0],point[1],point[2]);
                var box=creator.getBoundingBox().move(point[0]-creator.getX(),point[1]-creator.getY(),point[2]-creator.getZ());
                if(at.getY()<level.getMinBuildHeight()||at.getY()+2>=level.getMaxBuildHeight()||!level.hasChunkAt(at)||!level.hasChunkAt(BlockPos.containing(box.minX,box.minY,box.minZ))||!level.hasChunkAt(BlockPos.containing(box.maxX,box.maxY,box.maxZ)))continue;
                if(!occupied.intersects(box)&&level.noCollision(creator,box)&&level.getEntities(creator,box).isEmpty()&&dev.ryanhcode.sable.mixinhelpers.CanFallAtleastHelper.canFallAtleastWithSubLevels(level,box.inflate(.051,0,.051))==null){exit=point;break;}
            }
        }
        for(var entity:level.getEntities(null,occupied))if(entity!=creator||exit==null)throw new IllegalArgumentException("Hummer site contains entities");
        for(var c:HummerData.CELLS){if(deferred(c))continue;var p=origin.offset(c.pos());if(p.getY()<level.getMinBuildHeight()||p.getY()>=level.getMaxBuildHeight()||!level.hasChunkAt(p)||!level.getBlockState(p).isAir()||level.getBlockEntity(p)!=null)throw new IllegalArgumentException("Clear loaded Hummer site required: "+p);}
        if(exit!=null){if(!creator.teleportTo(level,exit[0],exit[1],exit[2],Set.of(),creator.getYRot(),creator.getXRot()))throw new IllegalArgumentException("No safe creator exit");creator.resetFallDistance();}
        var positions=new ArrayList<BlockPos>();var chunks=new HashSet<net.minecraft.world.level.ChunkPos>();
        try{for(var c:HummerData.CELLS){if(deferred(c))continue;var p=origin.offset(c.pos());if(!level.setBlock(p,HummerVehicles.state(c),3))throw new IllegalStateException("Hummer block placement rejected");positions.add(p);chunks.add(new net.minecraft.world.level.ChunkPos(p));}
            if(!(level.getBlockEntity(origin.offset(HummerData.CONTROL)) instanceof HummerController controller))throw new IllegalStateException("Hummer controller missing");if(owner!=null)controller.security.claim(owner);controller.fuelTicks=24000;controller.setChanged();
        }catch(RuntimeException e){rollback(level,positions);throw e;}
        var barrier=chunks.stream().map(p->level.getChunkSource().getLightEngine().waitForPendingTasks(p.x,p.z)).toArray(CompletableFuture[]::new);
        return CompletableFuture.allOf(barrier).thenApplyAsync(unused->{
            try{int x0=positions.stream().mapToInt(BlockPos::getX).min().orElseThrow(),y0=positions.stream().mapToInt(BlockPos::getY).min().orElseThrow(),z0=positions.stream().mapToInt(BlockPos::getZ).min().orElseThrow();int x1=positions.stream().mapToInt(BlockPos::getX).max().orElseThrow(),y1=positions.stream().mapToInt(BlockPos::getY).max().orElseThrow(),z1=positions.stream().mapToInt(BlockPos::getZ).max().orElseThrow();var body=SubLevelAssemblyHelper.assembleBlocks(level,origin,positions,new BoundingBox3i(x0,y0,z0,x1,y1,z1));if(body==null)throw new IllegalStateException("Sable rejected Hummer chassis");body.setName("Эйтан H01");
                var b=body.getPlot().getBoundingBox();BlockPos moved=null;for(int x=b.minX();x<=b.maxX()&&moved==null;x++)for(int y=b.minY();y<=b.maxY()&&moved==null;y++)for(int z=b.minZ();z<=b.maxZ()&&moved==null;z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof HummerController c)moved=c.origin();if(moved==null)throw new IllegalStateException("Relocated Hummer controller missing");
                // Swept ramp clearance extends a few centimetres below the nominal
                // ground plane. Its empty closed cells are installed in storage,
                // never by replacing real terrain underneath the source vehicle.
                for(var c:HummerData.CELLS)if(deferred(c))level.setBlock(moved.offset(c.pos()),HummerVehicles.state(c),3);
                return body;}catch(RuntimeException e){rollback(level,positions);throw e;}
        },level.getServer());
    }
    private static void rollback(ServerLevel level,List<BlockPos> positions){for(var p:positions){var b=level.getBlockState(p).getBlock();if(b==HummerVehicles.PART.get()||b==HummerVehicles.CONTROL.get()||b==HummerVehicles.WHEEL.get())level.setBlock(p,Blocks.AIR.defaultBlockState(),3);}}
    private static boolean deferred(HummerData.Cell c){return c.pos().getY()<0&&c.boxes().isEmpty()&&c.groups().stream().allMatch(g->g.states().getFirst().isEmpty());}
    private HummerAssembly(){}
}
