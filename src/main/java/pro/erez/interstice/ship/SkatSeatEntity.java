package pro.erez.interstice.ship;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** A Create seat anchored in a plot, with actor and passengers in world space.
 * The explicit transform also covers Create's own positionRider override;
 * vanilla tracking never receives virtual storage coordinates.
 */
public final class SkatSeatEntity extends SeatEntity {
    private UUID shipId;private BlockPos relative=BlockPos.ZERO;private int missing;private float lastHeading;private boolean hasHeading;
    private Vec3 emergencyExit;
    private long nextNavigationAction;
    public SkatSeatEntity(EntityType<?> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    public dev.ryanhcode.sable.sublevel.SubLevel ship(){var c=SubLevelContainer.getContainer(level());return c==null||shipId==null?null:c.getSubLevel(shipId);}
    private BlockPos anchor(dev.ryanhcode.sable.sublevel.SubLevel ship){return ship.getPlot().getCenterBlock().offset(relative);}
    public boolean controls(SkatHelmEntity helm){var body=ship();return body!=null&&helm.getLevel()==level()&&anchor(body).equals(helm.origin().offset(-2,4,-5));}
    public boolean navigates(SkatHelmEntity helm){var body=ship();return body!=null&&helm.getLevel()==level()&&anchor(body).equals(helm.origin().offset(2,4,-5));}
    SkatHelmEntity bridgeHelm(dev.ryanhcode.sable.sublevel.SubLevel body) {
        var pos = anchor(body);
        if (!level().hasChunkAt(pos)) return null;
        var state = level().getBlockState(pos);
        if (!(state.getBlock() instanceof SkatSeatBlock)) return null;
        var seat = SkatData.cell(state.getValue(SkatData.CELL)).pos();
        if (seat.getY() != 4 || seat.getZ() != -5 || Math.abs(seat.getX()) != 2) return null;
        var helm = pos.subtract(seat).offset(0, 4, -6);
        return level().hasChunkAt(helm) && level().getBlockEntity(helm) instanceof SkatHelmEntity bridge ? bridge : null;
    }
    boolean acceptNavigationAction() {
        long tick = level().getGameTime();
        if (tick < nextNavigationAction) return false;
        nextNavigationAction = tick + 4;
        return true;
    }
    private Vec3 world(dev.ryanhcode.sable.sublevel.SubLevel ship,double dx,double dy,double dz){var a=anchor(ship);var p=ship.logicalPose().transformPosition(new Vector3d(a.getX()+dx,a.getY()+dy,a.getZ()+dz),new Vector3d());return new Vec3(p.x,p.y,p.z);}
    public Vector3d localEye(Entity rider,double height){var b=ship();var a=anchor(b);return new Vector3d(a.getX()+.5,a.getY()+.30+(getPassengerRidingPosition(rider).y-getY()-rider.getVehicleAttachmentPoint(this).y+.0625+SeatEntity.getCustomEntitySeatOffset(rider))+height,a.getZ()+.5);}
    @Override public void tick(){
        // Both actor and passenger remain in ordinary world space. Vanilla entity
        // tracking must never request chunks around the plot's 20-million origin.
        baseTick();setDeltaMovement(Vec3.ZERO);var body=ship();
        if(body==null||body.isRemoved()){if(!level().isClientSide&&++missing>100)discard();return;}missing=0;
        var forward=body.logicalPose().transformNormal(new Vector3d(0,0,-1));float heading=(float)Math.toDegrees(Math.atan2(-forward.x,forward.z));
        if(hasHeading){float delta=net.minecraft.util.Mth.wrapDegrees(heading-lastHeading);for(var rider:getPassengers()){rider.setYRot(rider.getYRot()+delta);rider.yRotO+=delta;rider.setYHeadRot(rider.getYHeadRot()+delta);if(rider instanceof LivingEntity living){living.yBodyRot+=delta;living.yBodyRotO+=delta;}}}lastHeading=heading;hasHeading=true;
        if(!level().isClientSide&&(!isVehicle()||!(level().getBlockState(anchor(body)).getBlock() instanceof SkatSeatBlock))){ejectPassengers();discard();return;}
        var p=world(body,.5,.30,.5);setPos(p.x,p.y,p.z);
        if (tickCount % SkatNavigation.UPDATE_TICKS == 0 && getFirstPassenger() instanceof net.minecraft.server.level.ServerPlayer player) {
            SkatNavigation.tick(player, this, body);
        }
    }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger){
        if(emergencyExit!=null)return emergencyExit;
        var body=ship();
        if(body!=null&&!body.isRemoved()){
            var exit=SkatEscape.dismount(passenger,body,anchor(body));
            if(exit!=null)return exit;
        }
        return super.getDismountLocationForPassenger(passenger);
    }
    void exitAt(LivingEntity passenger,Vec3 point){
        emergencyExit=point;
        try{passenger.stopRiding();}finally{emergencyExit=null;}
    }
    public static boolean mount(Level level,BlockPos pos,Entity rider){
        if(level.isClientSide||rider.isPassenger()||rider instanceof net.minecraft.world.entity.player.Player p&&!pro.erez.interstice.vehicle.VehicleAccess.require(p,pro.erez.interstice.vehicle.VehicleAccess.anchor(level,pos)))return false;
        var c=SubLevelContainer.getContainer(level);if(c==null||!c.inBounds(pos))return false;var plot=c.getPlot(new net.minecraft.world.level.ChunkPos(pos));if(plot==null)return false;var body=plot.getSubLevel();
        var rel=pos.subtract(plot.getCenterBlock());var point=body.logicalPose().transformPosition(new Vector3d(pos.getX()+.5,pos.getY()+.30,pos.getZ()+.5),new Vector3d());
        if(!level.getEntitiesOfClass(SkatSeatEntity.class,new net.minecraft.world.phys.AABB(point.x-1,point.y-1,point.z-1,point.x+1,point.y+1,point.z+1),s->body.getUniqueId().equals(s.shipId)&&rel.equals(s.relative)&&s.isVehicle()).isEmpty())return false;
        var seat=new SkatSeatEntity(SkatShips.SEAT_ACTOR.get(),level);seat.shipId=body.getUniqueId();seat.relative=rel;seat.setPos(point.x,point.y,point.z);
        if(!level.addFreshEntity(seat))return false;
        if(!rider.startRiding(seat,true)){seat.discard();return false;}return true;
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag){super.addAdditionalSaveData(tag);if(shipId!=null)tag.putUUID("Ship",shipId);tag.putInt("SeatX",relative.getX());tag.putInt("SeatY",relative.getY());tag.putInt("SeatZ",relative.getZ());}
    @Override protected void readAdditionalSaveData(CompoundTag tag){super.readAdditionalSaveData(tag);shipId=tag.hasUUID("Ship")?tag.getUUID("Ship"):null;relative=new BlockPos(tag.getInt("SeatX"),tag.getInt("SeatY"),tag.getInt("SeatZ"));}
    @Override public void writeSpawnData(RegistryFriendlyByteBuf buf){super.writeSpawnData(buf);buf.writeUUID(shipId);buf.writeBlockPos(relative);}
    @Override public void readSpawnData(RegistryFriendlyByteBuf buf){super.readSpawnData(buf);shipId=buf.readUUID();relative=buf.readBlockPos();}
}
