package pro.erez.interstice.vehicle;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import java.util.*;

/** One road builder controller and six wheel stations. Work runs on the server thread. */
public final class Rd01Controller extends BlockEntity {
    public final VehicleSecurity security=new VehicleSecurity();
    public final RoadInventory inventory=new RoadInventory(this::setChanged);
    public final float[] progress=new float[5],previous=new float[5],target={0,1,0,0,1};
    public volatile boolean engine,lights=true,brake=true,working,automatic;
    public volatile float steer,driveEffort,speed,clearanceLift;
    public volatile int suspensionStrength=1;
    public volatile double suspensionAnchor=1.18;
    public int fuelTicks,occupiedMask,blockedMask,routeLength=64,routeGrade;
    public int surveyed,prepared,finished,estimateBase,estimateMix,estimateBridge;
    public int[] stock=new int[6];public String status="idle";
    public int[] terrain=new int[0];public int roadTop16;
    public RoadJob job;
    public boolean continuous;public long completedMetres;private boolean continuationReady;
    private CompoundTag savedJob;
    private boolean parking=true,registered,loaded,lightingDirty=true,lastLit;
    private int ticks,forward,turn;private boolean pedal,boost;private float headClearance,bladeClearance,forwardSpeed;
    private long lastInput=-1000;private double mass;
    private int[] lastCollision=new int[5];private volatile int[] collisionCache=new int[5];
    private final Rd01WheelEntity[] wheels=new Rd01WheelEntity[6];
    private final Map<Integer,Rd01SeatEntity> seats=new HashMap<>();
    public Rd01Controller(BlockPos p,BlockState s){super(Rd01Vehicles.CONTROL_ENTITY.get(),p,s);}
    public BlockPos origin(){return worldPosition.subtract(Rd01Data.CONTROL);}
    public SubLevel body(){return level==null?null:Sable.HELPER.getContaining(this);}
    public Vec3 world(double x,double y,double z){var o=origin();var b=body();var v=new Vector3d(o.getX()+x,o.getY()+y,o.getZ()+z);if(b!=null)b.logicalPose().transformPosition(v);return new Vec3(v.x,v.y,v.z);}
    public AABB worldBounds(AABB local){AABB result=null;for(double x:new double[]{local.minX,local.maxX})for(double y:new double[]{local.minY,local.maxY})for(double z:new double[]{local.minZ,local.maxZ}){var p=world(x,y,z);var a=new AABB(p,p);result=result==null?a:result.minmax(a);}return result;}
    public AABB bounds(){return worldBounds(new AABB(-3,0,-5,3,6,6));}
    public Rd01WheelEntity wheel(int slot){var w=wheels[slot];if(w!=null&&!w.isRemoved())return w;return wheels[slot]=level.getBlockEntity(origin().offset(Rd01Data.MOUNTS.get(slot).pos())) instanceof Rd01WheelEntity e?e:null;}
    public double damping(){return Rd01Dynamics.damping(mass,suspensionStrength);}
    public boolean nearby(Player p){return p.level()==level&&p.distanceToSqr(world(0,2,0))<225;}
    public boolean pilot(Player p){return p.getVehicle() instanceof Rd01SeatEntity s&&s.seatIndex()==0&&s.matches(this);}
    public boolean powered(){return engine&&fuelTicks>0;}
    public boolean parking(){return parking;}
    public boolean stopLights(){return engine&&(pedal||parking||brake);}
    public void registerActor(Rd01SeatEntity s){seats.put(s.seatIndex(),s);}
    public boolean readySeat(int index,UUID rider){var s=seats.get(index);return s==null||s.isRemoved()||!s.isVehicle();}
    public void input(ServerPlayer p,int f,int t,boolean braking,boolean sprint){
        if(!pilot(p)||!VehicleAccess.require(p,this)||Math.abs(f)>1||Math.abs(t)>1)return;
        if(braking&&working||working&&automatic&&(f!=0||t!=0))pause("operator_paused");
        forward=f;turn=t;pedal=braking;boost=sprint;lastInput=level.getGameTime();
        if(f!=0&&fuelTicks>0&&target[3]==0){engine=true;parking=false;}
    }
    public int[] collisionStates(){return collisionCache;}
    /** Publish a complete immutable snapshot to mesh workers and the physics thread. */
    private void publishCollisionStates(){var next=new int[5];for(int i=0;i<5;i++)next[i]=Rd01Dynamics.pose(progress[i],target[i],Rd01Data.STEPS);if(!Arrays.equals(next,collisionCache))collisionCache=next;}
    private boolean blocked(int channel){var area=worldBounds(Rd01Data.GROUPS.get(channel).sweep()).deflate(.01);return !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,area,e->e.isAlive()&&!(e.getVehicle() instanceof Rd01SeatEntity s&&s.matches(this))).isEmpty();}
    public boolean mechanism(Player p,int index,boolean open){if(index<0||index>=4||!nearby(p)||!VehicleAccess.require(p,this)||speed>.15||blocked(index)||index==1&&blocked(4)||working)return false;target[index]=open?1:0;if(index==1)target[4]=target[1];if(index==3&&open)engine=false;publishCollisionStates();setChanged();sync();return true;}
    public void pause(String reason){continuationReady=false;working=false;forward=0;driveEffort=0;brake=true;parking=true;if(job!=null)job.pause(reason);status=reason;target[1]=target[4]=1;target[2]=0;setChanged();}
    public void action(ServerPlayer p,int action,int index){
        if(!nearby(p))return;
        if(action==3){if(p.getVehicle() instanceof Rd01SeatEntity s&&s.matches(this))p.stopRiding();return;}
        if(!VehicleAccess.require(p,this))return;
        if(action==11){if(speed<.15&&!working)p.openMenu(new SimpleMenuProvider((id,inv,who)->new RoadInventoryMenu(id,inv,worldPosition,this),Component.translatable("interstice.rd01.inventory")),b->b.writeBlockPos(worldPosition));return;}
        if(action==2){mechanism(p,index,index>=0&&index<4&&target[index]<.5);return;}
        if(!pilot(p))return;
        if(action==0){if(powered()){engine=false;pause("engine_off");}else if(target[3]==0&&fuelTicks>0)engine=true;}
        else if(action==1)lights=!lights;
        else if(action==4){parking=!parking;if(parking)pause("parked");}
        else if(action==5){
            if(speed>.15){status="stop_vehicle";sync();return;}if(job!=null&&job.hasPending()){status="finish_reservation";sync();return;}
            pause("surveying");try{job=RoadJob.begin(this,routeLength,routeGrade);completedMetres=0;status="surveying";}catch(RuntimeException error){status=String.valueOf(error.getMessage());}
        }
        else if(action==6){
            if(job!=null&&powered()&&target[3]==0&&job.resume()){working=true;parking=false;pedal=false;status="preparing";}
            else status=job==null?"no_project":!powered()?"engine_off":job.status;
        }
        else if(action==7)pause("operator_paused");
        else if(action==8){if(!RoadMath.LENGTHS.contains(index))return;if(job!=null&&job.hasPending()){status="finish_reservation";sync();return;}pause("project_changed");routeLength=index;job=null;completedMetres=0;}
        else if(action==9){if(index<0||index>4)return;if(job!=null&&job.hasPending()){status="finish_reservation";sync();return;}pause("project_changed");routeGrade=index-2;job=null;completedMetres=0;}
        else if(action==10){pause("operator_paused");automatic=!automatic;}
        else if(action==12){pause("operator_paused");if(job!=null&&!job.cancel()){status=job.status;sync();return;}job=null;completedMetres=0;surveyed=prepared=finished=0;terrain=new int[0];status="cancelled";}
        else if(action==13){if(!automatic)return;continuous=!continuous;if(!continuous)continuationReady=false;}
        else return;
        setChanged();sync();
    }
    public InteractionResult interact(Player p,Vec3 point){
        if(!(p instanceof ServerPlayer sp)||!nearby(p))return InteractionResult.FAIL;
        if(p.isShiftKeyDown()){if(!VehicleAccess.require(p,this))return InteractionResult.CONSUME;mechanism(p,point.z>-.8?3:0,target[point.z>-.8?3:0]<.5);return InteractionResult.CONSUME;}
        for(var seat:Rd01Data.SEATS)if(Rd01Dynamics.seatHit(point.x-seat.x(),point.y-seat.y(),point.z-seat.z(),false)){Rd01SeatEntity.mount(this,seat.index(),p);sync();return InteractionResult.CONSUME;}
        if(point.x< -1.25&&point.z>-3.2&&point.z<-.9){Rd01SeatEntity.mount(this,0,p);sync();return InteractionResult.CONSUME;}
        if(!VehicleAccess.require(p,this))return InteractionResult.CONSUME;
        Rd01Network.open(sp,this,-1);return InteractionResult.CONSUME;
    }
    public boolean fuelClick(Player p,ItemStack stack,Vec3 at){
        var q=at.subtract(origin().getX(),origin().getY(),origin().getZ());if(Math.abs(q.x)<1.2||q.z<-.8||q.z>.8||q.y<1.2||q.y>2.6)return false;
        int burn=stack.getBurnTime(null);if(burn<=0)return false;if(level.isClientSide)return true;if(!VehicleAccess.require(p,this))return false;
        int count=Math.min(p.isShiftKeyDown()?stack.getCount():1,Math.max(0,(240000-fuelTicks)/burn));var remaining=stack.copyWithCount(1).getCraftingRemainingItem();fuelTicks+=count*burn;if(!p.isCreative()){stack.shrink(count);for(int i=0;i<count&&!remaining.isEmpty();i++){var returned=remaining.copy();if(!p.addItem(returned))p.drop(returned,false);}}setChanged();sync();return true;
    }
    public void tick(){
        ticks++;if(!registered&&!level.isClientSide&&body()!=null){VehicleAccess.register(this);registered=true;}
        if(!level.isClientSide&&loaded){loaded=false;engine=false;working=false;parking=true;forward=0;if(savedJob!=null){try{job=RoadJob.load(this,savedJob);}catch(RuntimeException invalid){status="journal_invalid";}savedJob=null;}if(job!=null)status="reload_paused";}
        System.arraycopy(progress,0,previous,0,5);boolean moving=false;
        for(int i=0;i<5;i++)if(Math.abs(progress[i]-target[i])>.001){moving=true;if(!level.isClientSide&&blocked(i)){blockedMask|=1<<i;continue;}if(level.isClientSide&&(blockedMask&(1<<i))!=0)continue;blockedMask&=~(1<<i);progress[i]=Rd01Dynamics.approach(progress[i],target[i],.035f);}
        publishCollisionStates();
        var body=body();if(body!=null){var o=origin();var v=Sable.HELPER.getVelocity(level,new Vector3d(o.getX(),o.getY()+1,o.getZ()));body.logicalPose().transformNormalInverse(v);double raw=Math.hypot(v.x,v.z);if(Double.isFinite(raw)&&raw<60){speed=(float)(speed*.65+raw*.35);forwardSpeed=(float)(forwardSpeed*.65-v.z*.35);}}
        if(level.isClientSide)return;
        if(body instanceof ServerSubLevel server&&(mass<=0||ticks%20==0)){mass=server.getMassTracker().getMass();suspensionStrength=Rd01Dynamics.strength(mass);}
        suspensionAnchor=Rd01Dynamics.anchor(mass,suspensionStrength);
        int oldMask=occupiedMask;occupiedMask=0;ServerPlayer operator=null;seats.values().removeIf(e->e.isRemoved());for(var s:seats.values())if(s.isVehicle()){occupiedMask|=1<<s.seatIndex();if(s.seatIndex()==0&&s.getFirstPassenger() instanceof ServerPlayer p&&security.allowed(p))operator=p;}
        long inputAge=level.getGameTime()-lastInput;boolean fresh=operator!=null&&inputAge<=15;
        if(!fresh){forward=0;turn=0;if(working)pause("driver_missing");}
        if(fuelTicks<200)fuelTicks+=inventory.refuel(240000-fuelTicks);
        if(job!=null){job.tick(fresh?operator:null);surveyed=job.surveyed;terrain=job.terrain;roadTop16=job.top16;prepared=job.prepared;finished=job.finished;estimateBase=job.estimatedBase;estimateMix=job.estimatedMix;estimateBridge=job.estimatedBridge;status=job.status;if(job.phase==RoadJob.Phase.BLOCKED||job.phase==RoadJob.Phase.PAUSED||job.phase==RoadJob.Phase.DONE){working=false;if(job.phase!=RoadJob.Phase.PAUSED||automatic)parking=true;}}
        if(job!=null&&job.phase==RoadJob.Phase.DONE&&continuous&&automatic&&fresh&&powered()){
            working=false;parking=true;
            if(speed<.1){completedMetres+=job.length;job=job.continuation();continuationReady=true;setChanged();}
        }
        if(continuationReady&&(!continuous||!automatic||!fresh||!powered())){continuationReady=false;pause("operator_paused");}
        if(continuationReady&&job!=null&&job.phase==RoadJob.Phase.READY&&speed<.1&&target[3]==0&&job.resume()){
            continuationReady=false;working=true;parking=false;pedal=false;setChanged();
        }
        boolean hold=working&&job!=null&&(!job.canDrive()||target[2]>.001||progress[2]>.001||headClearance>progress[1]+.02||bladeClearance>progress[4]+.02);int f=forward;float desiredSteer=fresh?turn:0;
        if(working&&automatic&&fresh&&job!=null){f=job.canDrive()?1:0;desiredSteer=job.steering();}
        brake=parking||!fresh||inputAge>5||pedal||!powered()||target[3]>.001||progress[3]>.001||hold;
        steer=Rd01Dynamics.approach(steer,desiredSteer,.10f);
        double limit=RoadMath.cruise(working,job!=null&&job.earthworks);if(working&&job!=null)limit=RoadMath.workSpeed(limit,job.prepared-job.distance());double desired=f>0?limit*f:Rd01Dynamics.REVERSE*f;
        double effort=desired*suspensionStrength*(1.5/1.75);
        if(working&&f!=0&&body!=null){
            double uphill=body.logicalPose().transformNormal(new Vector3d(0,0,-1)).y;
            // Offroad accepts wheel force, not a speed limit. Compensate gravity
            // and close the velocity loop while retaining its tyre/contact solver.
            effort+=mass*9.81*uphill/(6*1.75)+.8*suspensionStrength*(desired-forwardSpeed);
            effort=Math.clamp(effort,-12*suspensionStrength,12*suspensionStrength);
        }
        driveEffort=Rd01Dynamics.approach(driveEffort,brake?0:(float)effort,Math.max(.15f,suspensionStrength*.2f));
        if(powered()&&--fuelTicks<=0){fuelTicks=0;engine=false;pause("fuel_empty");}
        if(working){if(ticks%4==0){headClearance=Rd01ToolClearance.head(this);bladeClearance=Rd01ToolClearance.blade(this);}target[2]=job!=null&&job.status.equals("bridge_install")?1:0;target[1]=target[2]>0?1:headClearance;target[4]=target[2]>0||job!=null&&job.grade!=0?1:bladeClearance;}else if(job!=null){target[1]=target[4]=1;target[2]=0;}
        int[] states=collisionStates();boolean lit=powered()&&lights;
        if(lightingDirty||lit!=lastLit||!Arrays.equals(states,lastCollision))for(var cell:Rd01Data.CELLS){boolean changed=cell.groups().stream().anyMatch(g->states[g.index()]!=lastCollision[g.index()]);if(!changed)continue;var p=origin().offset(cell.pos());var s=level.getBlockState(p);if(s.hasProperty(Rd01Block.MOTION))level.setBlock(p,s.cycle(Rd01Block.MOTION),3);}
        lastCollision=states;lastLit=lit;lightingDirty=false;
        if(ticks%5==0)for(int row=0;row<6;row++)stock[row]=row==5?java.util.stream.IntStream.range(45,54).map(i->inventory.getStackInSlot(i).getCount()).sum():inventory.count(row);
        if(moving||ticks%20==0&&powered())setChanged();if(oldMask!=occupiedMask||moving&&ticks%2==0||ticks%5==0&&(operator!=null||speed>.01)||powered()&&ticks%20==0)sync();
    }
    public void sync(){if(level!=null&&!level.isClientSide)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
    private CompoundTag publicTag(){var t=new CompoundTag();t.putInt("Fuel",fuelTicks);t.putBoolean("Engine",engine);t.putBoolean("Lights",lights);t.putBoolean("Parking",parking);t.putBoolean("Brake",brake);t.putBoolean("Working",working);t.putBoolean("Automatic",automatic);t.putBoolean("Continuous",continuous);t.putLong("CompletedMetres",completedMetres);t.putFloat("Steer",steer);t.putFloat("Speed",speed);t.putFloat("Drive",driveEffort);t.putInt("Occupants",occupiedMask);t.putInt("Blocked",blockedMask);t.putInt("Spring",suspensionStrength);t.putDouble("Anchor",suspensionAnchor);t.putInt("RouteLength",routeLength);t.putInt("RouteGrade",routeGrade);t.putInt("Surveyed",surveyed);t.putInt("Prepared",prepared);t.putInt("Finished",finished);t.putInt("EstimateBase",estimateBase);t.putInt("EstimateMix",estimateMix);t.putInt("EstimateBridge",estimateBridge);t.putIntArray("Stock",stock);t.putIntArray("Terrain",terrain);t.putInt("RoadTop16",roadTop16);t.putString("Status",status);for(int i=0;i<5;i++){t.putFloat("Motion"+i,progress[i]);t.putFloat("Target"+i,target[i]);}return t;}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider p){super.saveAdditional(t,p);t.merge(publicTag());t.put("VehicleAccess",security.save());t.put("Inventory",inventory.serializeNBT(p));if(job!=null)t.put("RoadJob",job.save());else if(savedJob!=null)t.put("RoadJob",savedJob);t.putInt("Rd01Schema",1);}
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider p){super.loadAdditional(t,p);if(t.contains("VehicleAccess"))security.load(t.getCompound("VehicleAccess"));if(t.contains("Inventory"))inventory.deserializeNBT(p,t.getCompound("Inventory"));if(t.contains("RoadJob"))savedJob=t.getCompound("RoadJob").copy();loaded=level==null||!level.isClientSide;fuelTicks=Math.clamp(t.getInt("Fuel"),0,240000);engine=t.getBoolean("Engine");lights=t.getBoolean("Lights");parking=t.getBoolean("Parking");brake=t.getBoolean("Brake");working=t.getBoolean("Working");automatic=t.getBoolean("Automatic");continuous=t.getBoolean("Continuous");completedMetres=Math.clamp(t.getLong("CompletedMetres"),0,Long.MAX_VALUE-RoadMath.MAX_LENGTH);continuationReady=false;steer=t.getFloat("Steer");speed=t.getFloat("Speed");driveEffort=t.getFloat("Drive");occupiedMask=t.getInt("Occupants");blockedMask=t.getInt("Blocked");suspensionStrength=Math.clamp(t.getInt("Spring"),1,180);suspensionAnchor=t.contains("Anchor")?t.getDouble("Anchor"):1.18;routeLength=Math.clamp(t.getInt("RouteLength"),16,RoadMath.MAX_LENGTH);routeGrade=Math.clamp(t.getInt("RouteGrade"),-2,2);surveyed=t.getInt("Surveyed");prepared=t.getInt("Prepared");finished=t.getInt("Finished");estimateBase=t.getInt("EstimateBase");estimateMix=t.getInt("EstimateMix");estimateBridge=t.getInt("EstimateBridge");if(t.getIntArray("Stock").length==6)stock=t.getIntArray("Stock");terrain=t.getIntArray("Terrain");roadTop16=t.getInt("RoadTop16");status=t.getString("Status");for(int i=0;i<5;i++){progress[i]=previous[i]=net.minecraft.util.Mth.clamp(t.getFloat("Motion"+i),0,1);target[i]=net.minecraft.util.Mth.clamp(t.getFloat("Target"+i),0,1);}publishCollisionStates();lightingDirty=true;}
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider p){var t=publicTag();t.put("VehicleAccess",security.publicTag(level==null?0:level.getGameTime()));return t;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
