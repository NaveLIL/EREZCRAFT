package pro.erez.interstice.vehicle;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.joml.Vector3d;

/** Resumable bounded construction. Persistent reservation precedes each row mutation.
 * The 12 m prepared run-out lets the trailing screed finish without crossing an
 * unknown edge. This is part of the surveyed/charged corridor shown in the UI.
 */
public final class RoadJob {
    public enum Phase { SURVEY,READY,WORK,PAUSED,BLOCKED,DONE }
    public final Rd01Controller vehicle;
    public BlockPos start;public Direction direction;
    public int length,grade,top16,surveyed,prepared,finished,estimatedBase,estimatedMix,estimatedBridge;
    public int[] terrain;
    public Phase phase=Phase.SURVEY;public String status="surveying";
    public String failureDetail="";
    public BlockPos blockedAt;
    private Pending pending;private int bridgeWait;private long runwayChecked=Long.MIN_VALUE;
    private final ServerLevel world;
    public boolean earthworks,bridge;
    private record Change(BlockPos at,BlockState before,BlockState after,List<ItemStack> drops){}
    private static final class Pending {int row,index;boolean finish;List<Change> changes;List<RoadInventory.Taken> taken;List<ItemStack> drops;}
    private record Row(List<Change> changes,int[] cost,List<ItemStack> drops,boolean earth,boolean bridge,int plannedMix){}
    private static final class Refusal extends RuntimeException {Refusal(String key){super(key);}}
    public RoadJob(Rd01Controller c,BlockPos start,Direction direction,int top16,int length,int grade){
        vehicle=c;world=(ServerLevel)c.getLevel();this.start=start.immutable();this.direction=direction;this.top16=top16;this.length=Math.clamp(length,16,RoadMath.MAX_LENGTH);this.grade=Math.clamp(grade,-2,2);terrain=new int[this.length+12];
    }
    public static RoadJob begin(Rd01Controller c,int length,int grade){
        var f=c.body().logicalPose().transformNormal(new Vector3d(0,0,-1));var d=Direction.getNearest(f.x,0,f.z);
        if(Math.abs(f.y)>.25||Math.abs(f.x*d.getStepZ()-f.z*d.getStepX())>.20)throw new Refusal("align_heading");
        var p=c.world(0,0,5);var at=BlockPos.containing(p);var world=(ServerLevel)c.getLevel();
        for(int y=at.getY()+1;y>=at.getY()-5;y--){var q=new BlockPos(at.getX(),y,at.getZ());if(!world.hasChunkAt(q))throw new Refusal("unloaded");var s=world.getBlockState(q);if(!s.getFluidState().isEmpty())throw new Refusal("start_on_land");var shape=s.getCollisionShape(world,q);if(!shape.isEmpty())return new RoadJob(c,new BlockPos(at.getX(),y,at.getZ()),d,(int)Math.round((y+shape.max(Direction.Axis.Y))*16),length,grade);}
        throw new Refusal("start_on_land");
    }
    public int totalRows(){return length+12;}
    /** Stitch the next bounded survey to the exact paid profile, without moving the chassis. */
    public RoadJob continuation(){
        if(phase!=Phase.DONE||pending!=null)throw new IllegalStateException("Unfinished road segment");
        return new RoadJob(vehicle,start.relative(direction,length),direction,node(length),length,grade);
    }
    public double distance(){var p=vehicle.world(0,0,0);return (p.x-start.getX()-.5)*direction.getStepX()+(p.z-start.getZ()-.5)*direction.getStepZ();}
    public double crossTrack(){var p=vehicle.world(0,0,0);return (p.x-start.getX()-.5)*-direction.getStepZ()+(p.z-start.getZ()-.5)*direction.getStepX();}
    public float steering(){var p=vehicle.world(0,0,0);double t=Math.clamp(distance()+8,0,totalRows()-1);var target=new Vector3d(start.getX()+.5+direction.getStepX()*t,p.y,start.getZ()+.5+direction.getStepZ()*t);target.sub(p.x,p.y,p.z);vehicle.body().logicalPose().transformNormalInverse(target);return (float)Math.clamp(-target.x*.12,-.7,.7);}
    public boolean canDrive(){return phase==Phase.WORK&&!status.startsWith("bridge_")&&prepared-distance()>7.5&&Math.abs(crossTrack())<1.2&&distance()<length+5;}
    public boolean hasPending(){return pending!=null;}
    /** Keep paid work in the world, return unplaced material, collect only cut soil. */
    public boolean cancel(){
        if(pending==null)return true;var p=pending;int[] unused=new int[4];var collected=new ArrayList<ItemStack>();
        for(int i=0;i<p.changes.size();i++){
            var change=p.changes.get(i);if(!world.hasChunkAt(change.at)){status="unloaded";return false;}
            boolean applied=i<p.index||world.getBlockState(change.at)==change.after;
            if(applied){if(i<p.index)collected.addAll(change.drops);}
            else{int row=material(change.after);if(row>=0)unused[row]++;}
        }
        var returned=new ArrayList<RoadInventory.Taken>();for(var taken:p.taken){int row=taken.slot()/9,n=Math.min(unused[row],taken.stack().getCount());if(n>0){returned.add(new RoadInventory.Taken(taken.slot(),taken.stack().copyWithCount(n)));unused[row]-=n;}}
        if(!vehicle.inventory.settle(returned,collected)){status="cancel_inventory_full";return false;}
        pending=null;vehicle.setChanged();return true;
    }
    private static int material(BlockState state){if(state.is(Rd01Vehicles.FILL_BLOCK.get()))return RoadInventory.FILL;if(state.is(Rd01Vehicles.FOUNDATION.get()))return RoadInventory.BASE;if(state.is(Rd01Vehicles.ASPHALT.get()))return RoadInventory.SURFACE;if(state.is(Rd01Vehicles.PIER.get())||state.is(Rd01Vehicles.DECK.get()))return RoadInventory.BRIDGE;return -1;}
    public void pause(String reason){if(phase!=Phase.DONE){phase=Phase.PAUSED;status=reason;vehicle.setChanged();}}
    public boolean resume(){if(surveyed<totalRows()){phase=Phase.SURVEY;status="surveying";return false;}phase=Phase.WORK;status="preparing";vehicle.setChanged();return true;}
    private BlockPos pos(int row,int across,int y){return new BlockPos(start.getX()+direction.getStepX()*row-direction.getStepZ()*across,y,start.getZ()+direction.getStepZ()*row+direction.getStepX()*across);}
    private int node(int row){return top16+RoadMath.profile(Math.min(row,length),length,grade);}
    private static boolean rock(BlockState s){return s.is(Blocks.STONE)||s.is(Blocks.ANDESITE)||s.is(Blocks.DIORITE)||s.is(Blocks.GRANITE)||s.is(Blocks.TUFF)||s.is(Blocks.DEEPSLATE);}
    private static boolean ore(BlockState s){return s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);}
    private boolean cuttable(BlockState s,BlockPos at){
        if(RoadTrees.vegetation(s)||s.is(net.minecraft.tags.BlockTags.create(ResourceLocation.fromNamespaceAndPath("interstice","road_cuttable")))||s.canBeReplaced()&&s.getFluidState().isEmpty()&&!s.isAir())return true;
        if(ore(s))return true;
        if(!rock(s))return false;
        // A shallow geological layer beneath soil; exposed rock and masonry remain obstacles.
        for(int dy=1;dy<=RoadMath.MAX_CUT;dy++){var p=at.above(dy);loaded(p);var above=world.getBlockState(p);if(above.is(net.minecraft.tags.BlockTags.DIRT)||above.is(net.minecraft.tags.BlockTags.SAND)||above.is(Blocks.GRAVEL)||above.is(Blocks.CLAY))return true;if(!rock(above)&&!ore(above))return false;}
        return false;
    }
    private void loaded(BlockPos p){if(p.getY()<world.getMinBuildHeight()||p.getY()>=world.getMaxBuildHeight()||!world.hasChunkAt(p))throw new Refusal("unloaded");}
    private int ground(int row,int across,int top){
        for(int y=top-1;y>=top-RoadMath.MAX_DEPTH;y--){var p=pos(row,across,y);loaded(p);var s=world.getBlockState(p);if(world.getBlockEntity(p)!=null)throw new Refusal("protected_block");if(!RoadTrees.vegetation(s)&&s.isFaceSturdy(world,p,Direction.UP)&&s.getFluidState().isEmpty())return y;}
        throw new Refusal("foundation_too_deep");
    }
    private static boolean sameSurface(BlockState a,BlockState b){return a.getBlock() instanceof RoadSurfaceBlock&&b.getBlock() instanceof RoadSurfaceBlock&&a.getValue(RoadSurfaceBlock.BASE).equals(b.getValue(RoadSurfaceBlock.BASE))&&a.getValue(RoadSurfaceBlock.RISE).equals(b.getValue(RoadSurfaceBlock.RISE))&&a.getValue(RoadSurfaceBlock.FACING)==b.getValue(RoadSurfaceBlock.FACING);}
    private void add(List<Change> out,BlockPos p,BlockState target){
        loaded(p);var old=world.getBlockState(p);if(old==target)return;
        if(world.getBlockEntity(p)!=null||VehicleAccess.part(old)){blockedAt=p;failureDetail=p+" "+old;throw new Refusal("protected_block");}
        if(old.getBlock() instanceof RoadSurfaceBlock){if(!sameSurface(old,target))throw new Refusal("different_road");if(old.is(Rd01Vehicles.ASPHALT.get())&&!target.is(Rd01Vehicles.ASPHALT.get()))return;}
        else if(!old.isAir()&&!old.canBeReplaced()&&old.getFluidState().isEmpty()&&!cuttable(old,p)&&!old.is(Rd01Vehicles.PIER.get())){blockedAt=p;failureDetail=p+" "+old;throw new Refusal("obstacle");}
        for(int i=0;i<out.size();i++)if(out.get(i).at.equals(p)){out.set(i,new Change(p.immutable(),old,target,List.of()));return;}
        out.add(new Change(p.immutable(),old,target,List.of()));
    }
    private Row row(int index,boolean finish,ServerPlayer operator,boolean collect){
        int n0=node(index),n1=node(index+1),bottom=Math.floorDiv(Math.min(n0,n1)-1,16),top=Math.floorDiv(Math.max(n0,n1)-1,16),rise=n1-n0;
        if(Math.abs(rise)>2)throw new Refusal("slope");
        var trees=new HashSet<BlockPos>();var changes=new ArrayList<Change>();var drops=new ArrayList<ItemStack>();int[] cost=new int[4];boolean earth=false,bridge=false;int plannedMix=0;
        int half=finish?RoadMath.WIDTH/2:RoadMath.PREPARED_HALF_WIDTH;
        for(int across=-half;across<=half;across++){
            var surface=pos(index,across,top);loaded(surface);var fluid=world.getBlockState(surface.above()).getFluidState();if(!fluid.isEmpty())throw new Refusal("under_fluid");
            int bed=ground(index,across,bottom+1),depth=bottom-bed;boolean water=false;double fluidCeiling=Double.NEGATIVE_INFINITY;
            for(int y=bed+1;y<=bottom;y++){var p=pos(index,across,y);loaded(p);var state=world.getFluidState(p);if(!state.isEmpty()){water=true;double wave=state.getFluidType()==pro.erez.interstice.Interstice.HEAVY_TYPE.get()&&pro.erez.interstice.ocean.LowerToxinSurface.active(world)?pro.erez.interstice.ocean.LowerToxinSurface.MAX_AMPLITUDE:0;fluidCeiling=Math.max(fluidCeiling,y+state.getHeight(world,p)+wave+.05);}}
            if(water&&Math.min(n0,n1)/16.<fluidCeiling)throw new Refusal("fluid_clearance");
            boolean onBridge=water||depth>3;bridge|=onBridge;
            if(!finish){
                var ceiling=pos(index,across,top+6);loaded(ceiling);var ceilingState=world.getBlockState(ceiling);if(!ceilingState.isAir()&&!RoadTrees.vegetation(ceilingState)&&!ceilingState.canBeReplaced())throw new Refusal("cut_too_high");
                for(int y=bed+1;y<=top+6;y++){var p=pos(index,across,y);loaded(p);if(RoadTrees.log(world.getBlockState(p))&&!trees.contains(p)){
                    Set<BlockPos> tree;try{tree=RoadTrees.plan(world,p,this::loaded);}catch(IllegalArgumentException refused){throw new Refusal(refused.getMessage());}
                    trees.addAll(tree);for(var wood:tree)add(changes,wood,Blocks.AIR.defaultBlockState());earth=true;
                }}
                int sample=(bed+1)*16;
                for(int y=top+1;y<=top+6;y++){var p=pos(index,across,y);loaded(p);var old=world.getBlockState(p);if(old.isAir())continue;if(world.getBlockEntity(p)!=null){blockedAt=p;failureDetail=p+" "+old;throw new Refusal("protected_block");}if(!old.getFluidState().isEmpty()||!cuttable(old,p)){blockedAt=p;failureDetail=p+" "+old;throw new Refusal("obstacle");}add(changes,p,Blocks.AIR.defaultBlockState());earth=true;sample=Math.max(sample,(y+1)*16);}
                if(across==0&&index<terrain.length&&phase==Phase.SURVEY)terrain[index]=sample;
                if(onBridge){
                    // A conservative 4 m pier spacing; centre/edge beds are all surveyed.
                    if(index%4==0&&Math.abs(across)==RoadMath.PREPARED_HALF_WIDTH)for(int y=bed+1;y<bottom-1;y++){var p=pos(index,across,y);if(!world.getBlockState(p).is(Rd01Vehicles.PIER.get())){add(changes,p,Rd01Vehicles.PIER.get().defaultBlockState());cost[RoadInventory.BRIDGE]++;}}
                    var beam=pos(index,across,bottom-1);if(!world.getBlockState(beam).is(Rd01Vehicles.PIER.get())){add(changes,beam,Rd01Vehicles.PIER.get().defaultBlockState());cost[RoadInventory.BRIDGE]++;}
                }else{
                    for(int y=bed+1;y<bottom;y++){var p=pos(index,across,y);if(!world.getBlockState(p).is(Rd01Vehicles.FILL_BLOCK.get())){add(changes,p,Rd01Vehicles.FILL_BLOCK.get().defaultBlockState());cost[RoadInventory.FILL]++;earth=true;}}
                }
            }
            for(int y=bottom;y<=top;y++){
                var block=finish?Rd01Vehicles.ASPHALT.get():onBridge?Rd01Vehicles.DECK.get():Rd01Vehicles.FOUNDATION.get();
                var desired=RoadSurfaceBlock.profile(block.defaultBlockState(),n0-y*16,rise).setValue(RoadSurfaceBlock.FACING,direction).setValue(RoadSurfaceBlock.MARK,finish&&across==0&&index%6<3);
                var p=pos(index,across,y);var old=world.getBlockState(p);
                if(!finish&&Math.abs(across)<=RoadMath.WIDTH/2&&index<length&&!(old.is(Rd01Vehicles.ASPHALT.get())&&sameSurface(old,desired)))plannedMix++;
                if(old==desired||old.is(Rd01Vehicles.ASPHALT.get())&&sameSurface(old,desired))continue;
                if(finish&&!(old.getBlock() instanceof RoadSurfaceBlock))throw new Refusal("foundation_changed");
                int previous=changes.size();add(changes,p,desired);if(changes.size()!=previous)cost[finish?RoadInventory.SURFACE:onBridge?RoadInventory.BRIDGE:RoadInventory.BASE]++;
            }
        }
        Arrays.fill(cost,0);for(var change:changes){int category=material(change.after);if(category>=0)cost[category]++;}
        clearWorkArea(new AABB(pos(index,-RoadMath.PREPARED_HALF_WIDTH,bottom)).minmax(new AABB(pos(index,RoadMath.PREPARED_HALF_WIDTH,top+6))).inflate(.1,0,.1));
        if(operator!=null)for(int i=0;i<changes.size();i++){var change=changes.get(i);
            if(!world.mayInteract(operator,change.at))throw new Refusal("protected_block");
            if(collect&&!change.before.is(net.minecraft.tags.BlockTags.LEAVES)&&!change.before.isAir()&&change.before.getFluidState().isEmpty()&&!(change.before.getBlock() instanceof RoadSurfaceBlock)&&!change.before.is(Rd01Vehicles.PIER.get())){var own=Block.getDrops(change.before,world,change.at,null,operator,ore(change.before)?new ItemStack(Items.DIAMOND_PICKAXE):rock(change.before)?new ItemStack(Items.IRON_PICKAXE):RoadTrees.log(change.before)?new ItemStack(Items.IRON_AXE):ItemStack.EMPTY);drops.addAll(own);changes.set(i,new Change(change.at,change.before,change.after,List.copyOf(own)));}
        }
        return new Row(changes,cost,drops,earth,bridge,plannedMix);
    }
    private void fail(String key){phase=Phase.BLOCKED;status=key;vehicle.setChanged();}
    /** Only loaded cells in the stopping corridor; never scan the whole route per tick. */
    private void checkRunway(){
        if(runwayChecked!=Long.MIN_VALUE&&world.getGameTime()-runwayChecked<4)return;
        runwayChecked=world.getGameTime();
        int first=Math.max(0,(int)Math.floor(distance())-3),last=Math.min(prepared-1,(int)Math.ceil(distance())+12);
        if(last<first)return;
        int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        for(int row=first;row<=last;row++){
            int n0=node(row),n1=node(row+1),bottom=Math.floorDiv(Math.min(n0,n1)-1,16),top=Math.floorDiv(Math.max(n0,n1)-1,16);
            low=Math.min(low,bottom);high=Math.max(high,top);
            for(int across=-RoadMath.PREPARED_HALF_WIDTH;across<=RoadMath.PREPARED_HALF_WIDTH;across++){
                for(int y=bottom;y<=top;y++){
                    var p=pos(row,across,y);loaded(p);var state=world.getBlockState(p);
                    if(!(state.getBlock() instanceof RoadSurfaceBlock)||RoadSurfaceBlock.base(state)!=n0-y*16||RoadSurfaceBlock.rise(state)!=n1-n0||state.getValue(RoadSurfaceBlock.FACING)!=direction)throw new Refusal("foundation_changed");
                }
                for(int y=top+1;y<=top+4;y++){var p=pos(row,across,y);loaded(p);if(!world.getBlockState(p).getCollisionShape(world,p).isEmpty()){failureDetail="runway "+p+" "+world.getBlockState(p);throw new Refusal("world_changed");}}
            }
        }
        clearWorkArea(new AABB(pos(first,-RoadMath.PREPARED_HALF_WIDTH,low)).minmax(new AABB(pos(last,RoadMath.PREPARED_HALF_WIDTH,high+6))).inflate(.1,0,.1));
    }
    private void clearWorkArea(AABB area){
        if(!world.getEntitiesOfClass(LivingEntity.class,area,e->e.isAlive()&&!(e.getVehicle() instanceof Rd01SeatEntity seat&&seat.matches(vehicle))).isEmpty())throw new Refusal("occupied");
        var container=dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(world);if(container==null)return;var own=vehicle.body();
        for(var body:container.getAllSubLevels()){
            if(body==own)continue;var b=body.getPlot().getBoundingBox();AABB bounds=null;
            for(double x:new double[]{b.minX(),b.maxX()+1.})for(double y:new double[]{b.minY(),b.maxY()+1.})for(double z:new double[]{b.minZ(),b.maxZ()+1.}){
                var p=body.logicalPose().transformPosition(new Vector3d(x,y,z));var point=new AABB(p.x,p.y,p.z,p.x,p.y,p.z);bounds=bounds==null?point:bounds.minmax(point);
            }
            if(bounds!=null&&bounds.intersects(area))throw new Refusal("vehicle_obstacle");
        }
    }
    public void tick(ServerPlayer operator){
        if(operator==null||!vehicle.security.allowed(operator)){if(phase==Phase.WORK||phase==Phase.SURVEY)pause("driver_missing");return;}
        if(phase!=Phase.WORK&&phase!=Phase.SURVEY)return;
        // Emergency observation must not wait for another builder's write slice.
        if(phase==Phase.WORK)try{checkRunway();}catch(Refusal refusal){fail(refusal.getMessage());return;}
        if(!RoadBudget.begin(world.getServer(),this))return;
        try{
            if(!RoadBudget.available(world.getServer()))return;
            if(pending!=null){if(phase==Phase.WORK)applyPending(operator);return;}
            if(phase==Phase.SURVEY){
                int checked=0;while(surveyed<totalRows()&&checked++<2&&RoadBudget.available(world.getServer())){var r=row(surveyed,false,operator,false);estimatedBase+=r.cost[RoadInventory.BASE];estimatedBridge+=r.cost[RoadInventory.BRIDGE];estimatedMix+=r.plannedMix;earthworks|=r.earth;bridge|=r.bridge;surveyed++;vehicle.setChanged();}
                if(surveyed==totalRows()){phase=Phase.READY;status="ready";}return;
            }
            if(phase!=Phase.WORK)return;
            if(Math.abs(crossTrack())>1.3){pause("left_route");return;}
            if(prepared<totalRows()&&prepared<distance()+18){beginRow(prepared,false,operator);return;}
            int behind=(int)Math.floor(distance()-5);
            if(finished<length&&finished<prepared&&finished<=behind){beginRow(finished,true,operator);return;}
            if(finished>=length){phase=Phase.DONE;status="complete";vehicle.setChanged();return;}
            status=canDrive()?"working":"preparing";
        }catch(Refusal refusal){fail(refusal.getMessage());}
        finally{RoadBudget.end(world.getServer(),this);}
    }
    private void beginRow(int index,boolean finish,ServerPlayer operator){
        var r=row(index,finish,operator,true);
        if(!vehicle.inventory.canCollect(r.drops))throw new Refusal("output_full");
        if(r.bridge&&!finish&&vehicle.speed>.12){status="bridge_stop";bridgeWait=0;return;}
        if(r.bridge&&!finish&&(++bridgeWait<20||vehicle.progress[2]<.98)){status="bridge_install";vehicle.target[2]=1;return;}
        bridgeWait=0;var taken=vehicle.inventory.take(r.cost);
        if(taken==null){for(int i=0;i<4;i++)if(vehicle.inventory.count(i)<r.cost[i])throw new Refusal("material_"+i);throw new Refusal("materials");}
        pending=new Pending();pending.row=index;pending.finish=finish;pending.changes=r.changes;pending.taken=taken;pending.drops=r.drops;
        vehicle.setChanged();applyPending(operator);
    }
    private void applyPending(ServerPlayer operator){
        var p=pending;int writes=0;
        int n0=node(p.row),n1=node(p.row+1),bottom=Math.floorDiv(Math.min(n0,n1)-1,16),top=Math.floorDiv(Math.max(n0,n1)-1,16);
        clearWorkArea(new AABB(pos(p.row,-RoadMath.PREPARED_HALF_WIDTH,bottom)).minmax(new AABB(pos(p.row,RoadMath.PREPARED_HALF_WIDTH,top+6))).inflate(.1,0,.1));
        while(p.index<p.changes.size()&&writes++<8&&RoadBudget.write(world.getServer())){
            var change=p.changes.get(p.index);loaded(change.at);var actual=world.getBlockState(change.at);
            boolean leafUpdate=RoadTrees.leaves(change.before)&&(actual.isAir()||RoadTrees.leaves(actual)&&actual.getBlock()==change.before.getBlock()&&actual.hasProperty(LeavesBlock.DISTANCE)&&actual.setValue(LeavesBlock.DISTANCE,change.before.getValue(LeavesBlock.DISTANCE))==change.before);
            boolean lostPlant=actual.isAir()&&change.before.canBeReplaced()&&change.before.getFluidState().isEmpty();
            if(lostPlant&&!change.drops.isEmpty()){
                // Removing a supporting cell can already pop grass/flowers. Do not
                // collect that plant a second time from the saved row reservation.
                change=new Change(change.at,change.before,change.after,List.of());p.changes.set(p.index,change);
            }
            if(actual!=change.before&&!leafUpdate&&!lostPlant){failureDetail="journal row "+p.row+" index "+p.index+" "+change.at+" expected "+change.before+" actual "+actual+" target "+change.after;fail("world_changed");return;}
            if(actual!=change.after){
                if(!world.mayInteract(operator,change.at)){fail("protected_block");return;}
                if(!world.getEntitiesOfClass(LivingEntity.class,new AABB(change.at).inflate(.1),e->e.isAlive()&&!(e.getVehicle() instanceof Rd01SeatEntity seat&&seat.matches(vehicle))).isEmpty()){status="occupied";return;}
                if(!actual.isAir()&&actual.getFluidState().isEmpty()&&NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world,change.at,actual,operator)).isCanceled()){fail("protected_block");return;}
            }
            // An already applied entry is charged by its saved reservation, never again.
            if(actual!=change.after){
                var snapshot=net.neoforged.neoforge.common.util.BlockSnapshot.create(world.dimension(),world,change.at);
                if(!world.setBlock(change.at,change.after,3)){fail("placement_rejected");return;}
                if(!change.after.isAir()&&NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(snapshot,world.getBlockState(change.at.below()),operator)).isCanceled()){
                    if(!snapshot.restore(3))throw new IllegalStateException("RD01 placement rollback rejected");
                    fail("protected_block");return;
                }
            }
            p.index++;vehicle.setChanged();
        }
        if(p.index==p.changes.size()){
            var collected=new ArrayList<ItemStack>();for(var change:p.changes)collected.addAll(change.drops);
            if(!vehicle.inventory.collect(collected,false)){fail("output_full");return;}
            if(p.finish)finished=p.row+1;else prepared=p.row+1;pending=null;vehicle.setChanged();
        }
    }
    private static CompoundTag stateTag(BlockState state){var t=new CompoundTag();t.putString("Block",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());var props=new CompoundTag();for(var property:state.getProperties())props.putString(property.getName(),value(state,property));t.put("Properties",props);return t;}
    private static <T extends Comparable<T>> String value(BlockState s,net.minecraft.world.level.block.state.properties.Property<T> p){return p.getName(s.getValue(p));}
    private static <T extends Comparable<T>> BlockState property(BlockState s,net.minecraft.world.level.block.state.properties.Property<T> p,String value){return p.getValue(value).map(v->s.setValue(p,v)).orElseThrow(()->new IllegalArgumentException("RD01 journal property"));}
    private ListTag dropsTag(List<ItemStack> items){var t=new ListTag();for(var item:items)t.add(item.save(world.registryAccess()));return t;}
    private List<ItemStack> drops(ListTag tags){var out=new ArrayList<ItemStack>();for(var t:tags)out.add(ItemStack.parseOptional(world.registryAccess(),(CompoundTag)t));return out;}
    private static BlockState state(CompoundTag tag){var id=ResourceLocation.tryParse(tag.getString("Block"));if(id==null||!BuiltInRegistries.BLOCK.containsKey(id))throw new IllegalArgumentException("RD01 journal block");var s=BuiltInRegistries.BLOCK.get(id).defaultBlockState();var p=tag.getCompound("Properties");for(var key:p.getAllKeys()){var prop=s.getBlock().getStateDefinition().getProperty(key);if(prop==null)throw new IllegalArgumentException("RD01 journal state");s=property(s,prop,p.getString(key));}return s;}
    public CompoundTag save(){
        var t=new CompoundTag();t.putLong("Start",start.asLong());t.putInt("Direction",direction.get2DDataValue());t.putInt("Length",length);t.putInt("Grade",grade);t.putInt("Top16",top16);t.putIntArray("Terrain",terrain);t.putInt("Surveyed",surveyed);t.putInt("Prepared",prepared);t.putInt("Finished",finished);t.putString("Status",status);t.putInt("Phase",phase.ordinal());t.putBoolean("Earth",earthworks);t.putBoolean("Bridge",bridge);t.putInt("EstimateBase",estimatedBase);t.putInt("EstimateMix",estimatedMix);t.putInt("EstimateBridge",estimatedBridge);
        if(pending!=null){var p=new CompoundTag();p.putInt("Row",pending.row);p.putInt("Index",pending.index);p.putBoolean("Finish",pending.finish);p.put("Taken",RoadInventory.saveTaken(pending.taken,world.registryAccess()));var changes=new ListTag();for(var c:pending.changes){var a=new CompoundTag();a.putLong("Pos",c.at.asLong());a.put("Before",stateTag(c.before));a.put("After",stateTag(c.after));a.put("Drops",dropsTag(c.drops));changes.add(a);}p.put("Changes",changes);p.put("Drops",dropsTag(pending.drops));t.put("Pending",p);}return t;
    }
    public static RoadJob load(Rd01Controller c,CompoundTag t){
        var j=new RoadJob(c,BlockPos.of(t.getLong("Start")),Direction.from2DDataValue(Math.clamp(t.getInt("Direction"),0,3)),t.getInt("Top16"),t.getInt("Length"),t.getInt("Grade"));
        j.surveyed=Math.clamp(t.getInt("Surveyed"),0,j.totalRows());j.prepared=Math.clamp(t.getInt("Prepared"),0,j.totalRows());j.finished=Math.clamp(t.getInt("Finished"),0,j.length);j.phase=Phase.PAUSED;j.status="reload_paused";j.earthworks=t.getBoolean("Earth");j.bridge=t.getBoolean("Bridge");j.estimatedBase=t.getInt("EstimateBase");j.estimatedMix=t.getInt("EstimateMix");j.estimatedBridge=t.getInt("EstimateBridge");
        if(t.contains("Pending")){var p=t.getCompound("Pending");var changes=p.getList("Changes",Tag.TAG_COMPOUND);if(changes.size()>1024)throw new IllegalArgumentException("RD01 journal size");j.pending=new Pending();j.pending.row=Math.clamp(p.getInt("Row"),0,j.totalRows()-1);j.pending.finish=p.getBoolean("Finish");j.pending.index=Math.clamp(p.getInt("Index"),0,changes.size());j.pending.changes=new ArrayList<>();for(var entry:changes){var a=(CompoundTag)entry;j.pending.changes.add(new Change(BlockPos.of(a.getLong("Pos")),state(a.getCompound("Before")),state(a.getCompound("After")),j.drops(a.getList("Drops",Tag.TAG_COMPOUND))));}j.pending.taken=RoadInventory.readTaken(p.getList("Taken",Tag.TAG_COMPOUND),j.world.registryAccess());j.pending.drops=j.drops(p.getList("Drops",Tag.TAG_COMPOUND));}
        var terrain=t.getIntArray("Terrain");if(terrain.length==j.totalRows())j.terrain=terrain;
        return j;
    }
}
