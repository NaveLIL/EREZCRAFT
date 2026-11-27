package pro.erez.interstice.vehicle;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import java.util.*;

/** One controller and four physical contact stations, independent of mesh count. */
public final class HummerController extends BlockEntity {
    public final VehicleSecurity security=new VehicleSecurity();
    public final float[] progress=new float[6],previous=new float[6],target=new float[6];
    public volatile boolean engine,lights=true,brake=true;
    public volatile float steer,driveEffort,speed,clearanceLift;
    public volatile int suspensionStrength=1;
    public volatile double suspensionAnchor=.8;
    public int fuelTicks,occupiedMask,blockedMask;
    private boolean parking=true,registered,lightingDirty=true,lastLit;
    private int ticks,forward,turn;private boolean pedal,boost;
    private long lastInput=-1000;private double mass;
    private int[] lastCollision=new int[6];
    private volatile int[] collisionCache=new int[6];
    private final HummerWheelEntity[] wheels=new HummerWheelEntity[4];
    private final Map<Integer,HummerSeatEntity> seats=new HashMap<>();
    public HummerController(BlockPos p,BlockState s){super(HummerVehicles.CONTROL_ENTITY.get(),p,s);}
    public BlockPos origin(){return worldPosition.subtract(HummerData.CONTROL);}
    public SubLevel body(){return level==null?null:Sable.HELPER.getContaining(this);}
    public Vec3 world(double x,double y,double z){var o=origin();var b=body();var v=new Vector3d(o.getX()+x,o.getY()+y,o.getZ()+z);if(b!=null)b.logicalPose().transformPosition(v);return new Vec3(v.x,v.y,v.z);}
    public AABB worldBounds(AABB local){AABB result=null;for(double x:new double[]{local.minX,local.maxX})for(double y:new double[]{local.minY,local.maxY})for(double z:new double[]{local.minZ,local.maxZ}){var p=world(x,y,z);var a=new AABB(p,p);result=result==null?a:result.minmax(a);}return result;}
    public AABB bounds(){return worldBounds(new AABB(-1.7,0,-2.8,1.7,2.5,3));}
    public HummerWheelEntity wheel(int slot){var w=wheels[slot];if(w!=null&&!w.isRemoved())return w;return wheels[slot]=level.getBlockEntity(origin().offset(HummerData.MOUNTS.get(slot).pos())) instanceof HummerWheelEntity e?e:null;}
    public double damping(){return HummerDynamics.damping(mass,suspensionStrength);}
    public boolean nearby(Player p){return p.level()==level&&p.distanceToSqr(world(0,1,0))<100;}
    public boolean pilot(Player p){return p.getVehicle() instanceof HummerSeatEntity s&&s.seatIndex()==0&&s.matches(this);}
    public boolean powered(){return engine&&fuelTicks>0;}
    public boolean parking(){return parking;}
    public boolean stopLights(){return engine&&(pedal||parking||brake);}
    public String brakeStatus(){return progress[4]>.001||target[4]>.001?"hood_open":!powered()?"engine_off":parking?"parked":brake?"braking":"ready";}
    public void registerActor(HummerSeatEntity s){seats.put(s.seatIndex(),s);}
    public boolean readySeat(int index,UUID rider){var s=seats.get(index);return s==null||s.isRemoved()||!s.isVehicle();}
    public void input(ServerPlayer p,int f,int t,boolean braking,boolean sprint){if(!pilot(p)||!VehicleAccess.require(p,this)||Math.abs(f)>1||Math.abs(t)>1)return;forward=f;turn=t;pedal=braking;boost=sprint;lastInput=level.getGameTime();if(f!=0&&fuelTicks>0&&target[4]==0){engine=true;parking=false;}}
    public int[] collisionStates(){return collisionCache;}
    /** Mesh/physics readers only observe complete snapshots published by the game thread. */
    private void publishCollisionStates(){var next=new int[6];for(int i=0;i<6;i++)next[i]=HummerDynamics.pose(progress[i],target[i],HummerData.STEPS);if(!Arrays.equals(next,collisionCache))collisionCache=next;}
    private boolean blocked(int channel){var area=worldBounds(HummerData.GROUPS.get(channel).sweep()).deflate(.01);return !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,area,e->e.isAlive()&&!(e.getVehicle() instanceof HummerSeatEntity s&&s.matches(this))).isEmpty();}
    public boolean mechanism(Player p,int index,boolean open){if(index<0||index>=6||!nearby(p)||!VehicleAccess.require(p,this)||speed>.3||blocked(index))return false;target[index]=open?1:0;if(index==4&&open)engine=false;publishCollisionStates();setChanged();sync();return true;}
    public void action(ServerPlayer p,int action,int index){if(!nearby(p))return;if(action==3){if(p.getVehicle() instanceof HummerSeatEntity s&&s.matches(this))p.stopRiding();return;}if(!VehicleAccess.require(p,this))return;
        if(action==2){if(index<6)mechanism(p,index,target[index]<.5);return;}
        if(!pilot(p))return;
        if(action==0){if(target[4]==0&&progress[4]<.001&&fuelTicks>0)engine=!engine;}
        else if(action==1)lights=!lights;
        else if(action==4){parking=!parking;forward=0;}
        else return;setChanged();sync();
    }
    public InteractionResult interact(Player p,Vec3 point){if(!(p instanceof ServerPlayer sp)||!nearby(p)||!VehicleAccess.require(p,this))return InteractionResult.FAIL;
        if(p.isShiftKeyDown()){
            int index=point.z< -1.1?4:point.z>1.8?5:(point.z>.15?2:0)+(point.x>0?1:0);
            mechanism(p,index,target[index]<.5);return InteractionResult.CONSUME;
        }
        if(Math.abs(point.x)>.80&&point.z> -1.05&&point.z<1.15){int index=(point.z>.15?2:0)+(point.x>0?1:0);HummerSeatEntity.mount(this,index,p);sync();return InteractionResult.CONSUME;}
        for(var seat:HummerData.SEATS)if(HummerDynamics.seatHit(point.x-seat.x(),point.y-seat.y(),point.z-seat.z(),false)){HummerSeatEntity.mount(this,seat.index(),p);sync();return InteractionResult.CONSUME;}
        HummerNetwork.open(sp,this,-1);return InteractionResult.CONSUME;
    }
    public boolean fuelClick(Player p,ItemStack stack,Vec3 at){var q=at.subtract(origin().getX(),origin().getY(),origin().getZ());if(q.x<.9||q.z<1.65||q.z>2.22||q.y<.5||q.y>1.2)return false;int burn=stack.getBurnTime(null);if(burn<=0)return false;if(level.isClientSide)return true;if(!VehicleAccess.require(p,this))return false;int count=Math.min(p.isShiftKeyDown()?stack.getCount():1,Math.max(0,(240000-fuelTicks)/burn));fuelTicks+=count*burn;if(!p.isCreative())stack.shrink(count);setChanged();sync();return true;}
    public void tick(){ticks++;if(!registered&&!level.isClientSide&&body()!=null){VehicleAccess.register(this);registered=true;}System.arraycopy(progress,0,previous,0,6);boolean moving=false;
        for(int i=0;i<6;i++)if(Math.abs(progress[i]-target[i])>.001){moving=true;if(!level.isClientSide&&blocked(i)){blockedMask|=1<<i;continue;}if(level.isClientSide&&(blockedMask&(1<<i))!=0)continue;blockedMask&=~(1<<i);progress[i]=HummerDynamics.approach(progress[i],target[i],.04f);}
        if(moving)publishCollisionStates();
        var body=body();if(body!=null){var o=origin();var v=Sable.HELPER.getVelocity(level,new Vector3d(o.getX(),o.getY()+.5,o.getZ()));body.logicalPose().transformNormalInverse(v);double raw=Math.hypot(v.x,v.z);if(Double.isFinite(raw)&&raw<60)speed=(float)(speed*.65+raw*.35);}
        if(level.isClientSide)return;
        if(body instanceof ServerSubLevel server&&(mass<=0||ticks%20==0)){mass=server.getMassTracker().getMass();suspensionStrength=HummerDynamics.strength(mass);}
        suspensionAnchor=HummerDynamics.anchor(mass,suspensionStrength);
        int oldMask=occupiedMask;occupiedMask=0;boolean driver=false;seats.values().removeIf(e->e.isRemoved());for(var s:seats.values())if(s.isVehicle()){occupiedMask|=1<<s.seatIndex();driver|=s.seatIndex()==0&&s.getFirstPassenger() instanceof Player p&&security.allowed(p);}
        boolean fresh=driver&&level.getGameTime()-lastInput<=15;if(!fresh){forward=0;turn=0;}
        brake=parking||!fresh||pedal||!powered()||progress[4]>.001||target[4]>.001;
        steer=HummerDynamics.approach(steer,fresh?turn:0,.12f);
        double desired=forward>0?(boost?HummerDynamics.BOOST:HummerDynamics.CRUISE)*forward:HummerDynamics.REVERSE*forward;
        driveEffort=HummerDynamics.approach(driveEffort,brake?0:(float)(desired*suspensionStrength*(1.5/1.75)),Math.max(.15f,suspensionStrength*.25f));
        if(powered()&&--fuelTicks<=0){fuelTicks=0;engine=false;}
        int[] states=collisionStates();boolean lit=powered()&&lights;
        if(lightingDirty||lit!=lastLit||!Arrays.equals(states,lastCollision))for(var cell:HummerData.CELLS){boolean changed=cell.groups().stream().anyMatch(g->states[g.index()]!=lastCollision[g.index()]);boolean lightChange=cell.light()>0&&(lightingDirty||lit!=lastLit);if(!changed&&!lightChange)continue;var p=origin().offset(cell.pos());var s=level.getBlockState(p);if(changed&&s.hasProperty(HummerBlock.MOTION))s=s.cycle(HummerBlock.MOTION);if(lightChange&&s.hasProperty(HummerBlock.LIT))s=s.setValue(HummerBlock.LIT,lit);if(s!=level.getBlockState(p))level.setBlock(p,s,3);}
        lastCollision=states;lastLit=lit;lightingDirty=false;
        if(moving||ticks%20==0&&powered())setChanged();if(oldMask!=occupiedMask||moving&&ticks%2==0||ticks%5==0&&(driver||speed>.01)||powered()&&ticks%20==0)sync();
    }
    public void sync(){if(level!=null&&!level.isClientSide)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider p){super.saveAdditional(t,p);t.put("VehicleAccess",security.save());t.putInt("HummerSchema",1);t.putInt("Fuel",fuelTicks);t.putBoolean("Engine",engine);t.putBoolean("Lights",lights);t.putBoolean("Parking",parking);t.putBoolean("Brake",brake);t.putFloat("Steer",steer);t.putFloat("Speed",speed);t.putFloat("Drive",driveEffort);t.putInt("Occupants",occupiedMask);t.putInt("Blocked",blockedMask);t.putInt("Spring",suspensionStrength);t.putDouble("Anchor",suspensionAnchor);for(int i=0;i<6;i++){t.putFloat("Motion"+i,progress[i]);t.putFloat("Target"+i,target[i]);}}
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider p){super.loadAdditional(t,p);security.load(t.getCompound("VehicleAccess"));fuelTicks=Math.clamp(t.getInt("Fuel"),0,240000);engine=t.getBoolean("Engine");lights=!t.contains("Lights")||t.getBoolean("Lights");parking=!t.contains("Parking")||t.getBoolean("Parking");brake=t.getBoolean("Brake");steer=net.minecraft.util.Mth.clamp(t.getFloat("Steer"),-1,1);speed=t.getFloat("Speed");driveEffort=t.getFloat("Drive");occupiedMask=t.getInt("Occupants");blockedMask=t.getInt("Blocked");suspensionStrength=Math.clamp(t.getInt("Spring"),1,180);suspensionAnchor=t.contains("Anchor")?t.getDouble("Anchor"):.8;for(int i=0;i<6;i++){progress[i]=previous[i]=net.minecraft.util.Mth.clamp(t.getFloat("Motion"+i),0,1);target[i]=net.minecraft.util.Mth.clamp(t.getFloat("Target"+i),0,1);}publishCollisionStates();lightingDirty=true;}
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider p){var t=saveWithoutMetadata(p);t.put("VehicleAccess",security.publicTag(level==null?0:level.getGameTime()));return t;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
