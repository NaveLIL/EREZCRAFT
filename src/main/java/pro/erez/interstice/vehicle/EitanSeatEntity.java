package pro.erez.interstice.vehicle;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import java.util.UUID;

/** Real passenger entities always remain in ordinary world coordinates. */
public final class EitanSeatEntity extends SeatEntity {
    private UUID bodyId;private BlockPos relativeControl=BlockPos.ZERO;private int seat,missing;private float lastHeading;private boolean hasHeading;
    public EitanSeatEntity(EntityType<?> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    public int seatIndex(){return seat;}
    private SubLevel body(){var c=SubLevelContainer.getContainer(level());return c==null||bodyId==null?null:c.getSubLevel(bodyId);}
    public EitanController controller(){var b=body();if(b==null)return null;var p=b.getPlot().getCenterBlock().offset(relativeControl);return level().getBlockEntity(p) instanceof EitanController c?c:null;}
    public boolean matches(EitanController c){var b=c.body();return b!=null&&b.getUniqueId().equals(bodyId)&&c.getBlockPos().subtract(b.getPlot().getCenterBlock()).equals(relativeControl);}
    private Vec3 feet(EitanController c){var s=EitanData.SEATS.get(seat);return c.world(s.x(),s.y()-EitanSeatedPose.FOOT_DROP,s.z()+(seat==0?.16:0));}
    private float heading(){var b=body();if(b==null)return 180;var f=b.logicalPose().transformNormal(new Vector3d(0,0,-1));return (float)Math.toDegrees(Math.atan2(-f.x,f.z));}
    public float initialYaw(){var s=EitanData.SEATS.get(seat);return heading()+(s.inward()?(s.x()<0?90:-90):0);}
    @Override protected void positionRider(Entity passenger,Entity.MoveFunction move){if(hasPassenger(passenger)){var p=getPassengerRidingPosition(passenger);move.accept(passenger,p.x,p.y,p.z);}}
    @Override public void tick(){baseTick();setDeltaMovement(Vec3.ZERO);var c=controller();if(c==null){if(!level().isClientSide&&++missing>200)discard();return;}missing=0;if(!level().isClientSide&&isVehicle())c.registerActor(this);var frame=c.body();var tracking=(dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension)(Object)this;if(level().isClientSide&&frame!=null){tracking.sable$setTrackingSubLevel(frame);tracking.sable$setLastTrackingSubLevelID(frame.getUniqueId());}float yaw=heading();if(hasHeading){float delta=net.minecraft.util.Mth.wrapDegrees(yaw-lastHeading);for(var rider:getPassengers()){rider.setYRot(rider.getYRot()+delta);rider.yRotO+=delta;rider.setYHeadRot(rider.getYHeadRot()+delta);if(rider instanceof LivingEntity l){l.yBodyRot+=delta;l.yBodyRotO+=delta;}}}lastHeading=yaw;hasHeading=true;var p=feet(c);setPos(p.x,p.y,p.z);if(!level().isClientSide&&!isVehicle())discard();}
    @Override public Vec3 getPassengerRidingPosition(Entity passenger){var c=controller();return c==null?position():feet(c);}
    private boolean clear(LivingEntity passenger,AABB box){
        // Level.noCollision alone only sees ordinary terrain. Sable's own
        // helper additionally tests the rotated sublevel solids.
        return level().noCollision(passenger,box)&&dev.ryanhcode.sable.mixinhelpers.CanFallAtleastHelper.canFallAtleastWithSubLevels(level(),box.inflate(.051,0,.051))==null;
    }
    private Vec3 finishDismount(LivingEntity passenger,Vec3 point,Pose pose,EitanController c){
        passenger.setPose(pose);passenger.setDeltaMovement(Vec3.ZERO);passenger.resetFallDistance();
        var tracking=(dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension)(Object)passenger;
        tracking.sable$setTrackingSubLevel(c.body());tracking.sable$setLastTrackingSubLevelID(c.body().getUniqueId());
        return point;
    }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger){
        var c=controller();if(c==null||c.body()==null)return super.getDismountLocationForPassenger(passenger);
        var s=EitanData.SEATS.get(seat);double z=Math.max(-.3,Math.min(2.6,s.z()));
        var normal=c.body().logicalPose().transformNormal(new Vector3d(0,1,0));
        var lastNormal=c.body().lastPose().transformNormal(new Vector3d(0,1,0));
        if(normal.y>.5)for(Pose pose:new Pose[]{Pose.CROUCHING,Pose.SWIMMING}){
            var dimensions=passenger.getDimensions(pose);double lift=EitanDynamics.dismountLift(normal.x,normal.y,normal.z,dimensions.width()/2);
            for(double dz:new double[]{0,.55,-.55,1.1,-1.1,1.65}){
                double along=z+dz;if(along<-.5||along>2.7)continue;
                var surface=c.world(0,.9375,along);double feetY=surface.y+lift;
                // Sable resolves character contacts against lastPose. Cover both
                // floor planes during motion, rather than choosing a point below
                // the previous physics frame and falling through that contact.
                if(lastNormal.y>.5){var o=c.origin();var last=c.body().lastPose().transformPosition(new Vector3d(o.getX(),o.getY()+.9375,o.getZ()+along));
                    double height=last.y-(lastNormal.x*(surface.x-last.x)+lastNormal.z*(surface.z-last.z))/lastNormal.y;
                    feetY=Math.max(feetY,height+EitanDynamics.dismountLift(lastNormal.x,lastNormal.y,lastNormal.z,dimensions.width()/2));}
                var point=new Vec3(surface.x,feetY,surface.z);var box=dimensions.makeBoundingBox(point);
                if(clear(passenger,box)&&!clear(passenger,box.move(0,-.10,0)))return finishDismount(passenger,point,pose,c);
            }
        }
        // If a rolled cabin cannot contain a world-upright player, look for
        // supported ground immediately outside. Never return an unchecked
        // point embedded in the floor as the old fallback did.
        var bounds=c.bounds();var dimensions=passenger.getDimensions(Pose.CROUCHING);
        for(double radius:new double[]{2.3,3.0,3.8})for(int sector=0;sector<8;sector++){
            double a=sector*Math.PI/4;var edge=c.world(Math.cos(a)*radius,1,Math.sin(a)*radius);
            for(double y=Math.min(bounds.maxY,getY()+3);y>=Math.max(level().getMinBuildHeight(),getY()-5);y-=.125){
                var point=new Vec3(edge.x,y,edge.z);var box=dimensions.makeBoundingBox(point);
                if(clear(passenger,box)&&!clear(passenger,box.move(0,-.16,0)))return finishDismount(passenger,point,Pose.CROUCHING,c);
            }
        }
        // Emergency egress above the body is bounded and collision-checked;
        // vanilla gravity then settles the player onto its exterior.
        for(double y=bounds.maxY+.1;y<bounds.maxY+2;y+=.25){var point=new Vec3(getX(),y,getZ());if(clear(passenger,dimensions.makeBoundingBox(point)))return finishDismount(passenger,point,Pose.CROUCHING,c);}
        return super.getDismountLocationForPassenger(passenger);
    }
    public static boolean mount(EitanController c,int index,Entity rider){if(c.getLevel().isClientSide||index<0||index>=12||rider.isPassenger()||!c.readySeat(index,rider.getUUID())||rider instanceof net.minecraft.world.entity.player.Player p&&!VehicleAccess.require(p,c))return false;var b=c.body();if(b==null)return false;var s=new EitanSeatEntity(EitanVehicles.SEAT_ENTITY.get(),c.getLevel());s.bodyId=b.getUniqueId();s.relativeControl=c.getBlockPos().subtract(b.getPlot().getCenterBlock());s.seat=index;var p=s.feet(c);s.setPos(p.x,p.y,p.z);if(!c.getLevel().addFreshEntity(s)||!rider.startRiding(s,true)){s.discard();return false;}c.registerActor(s);rider.setYRot(s.initialYaw());rider.setYHeadRot(s.initialYaw());rider.setXRot(index==0?15:0);return true;}
    @Override protected void addAdditionalSaveData(CompoundTag tag){super.addAdditionalSaveData(tag);if(bodyId!=null)tag.putUUID("EitanBody",bodyId);tag.putInt("EitanSeat",seat);tag.putInt("ControlX",relativeControl.getX());tag.putInt("ControlY",relativeControl.getY());tag.putInt("ControlZ",relativeControl.getZ());}
    @Override protected void readAdditionalSaveData(CompoundTag tag){super.readAdditionalSaveData(tag);bodyId=tag.hasUUID("EitanBody")?tag.getUUID("EitanBody"):null;seat=Math.max(0,Math.min(11,tag.getInt("EitanSeat")));relativeControl=new BlockPos(tag.getInt("ControlX"),tag.getInt("ControlY"),tag.getInt("ControlZ"));}
    @Override public void writeSpawnData(RegistryFriendlyByteBuf b){super.writeSpawnData(b);b.writeUUID(bodyId);b.writeBlockPos(relativeControl);b.writeByte(seat);}
    @Override public void readSpawnData(RegistryFriendlyByteBuf b){super.readSpawnData(b);bodyId=b.readUUID();relativeControl=b.readBlockPos();seat=Math.min(11,b.readUnsignedByte());}
}
