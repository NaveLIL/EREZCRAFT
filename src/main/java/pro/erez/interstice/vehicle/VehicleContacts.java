package pro.erez.interstice.vehicle;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import pro.erez.interstice.Interstice;
import pro.erez.interstice.ship.*;

/** One broad-phase query per loaded branded vehicle, then actual voxel contacts.
 * Runs only on the authoritative server. Weak references never retain worlds.
 * Does not replace Sable's character/floor collision or alter vehicle physics. */
public final class VehicleContacts {
    private static final ResourceKey<DamageType> IMPACT=ResourceKey.create(Registries.DAMAGE_TYPE,ResourceLocation.fromNamespaceAndPath(Interstice.ID,"vehicle_impact"));
    private static final Map<net.minecraft.world.level.Level,Map<UUID,Entry>> ENTRIES=new WeakHashMap<>();
    private static final class Entry {
        final WeakReference<BlockEntity> anchor;
        final Map<UUID,Long> damaged=new HashMap<>();
        final Map<UUID,Long> carriedUntil=new HashMap<>();
        final Map<UUID,Sample> samples=new HashMap<>();
        Entry(BlockEntity anchor){this.anchor=new WeakReference<>(anchor);}
    }
    private record Sample(Vec3 position,Vec3 velocity,long tick,boolean tracked){}
    public static void register(BlockEntity anchor,SubLevel body){
        if(!(anchor instanceof HummerController||anchor instanceof EitanController||anchor instanceof SkatHelmEntity))return;
        ENTRIES.computeIfAbsent(anchor.getLevel(),k->new HashMap<>()).put(body.getUniqueId(),new Entry(anchor));
    }
    public static void tick(ServerTickEvent.Post event){
        for(var level:event.getServer().getAllLevels()){
            var entries=ENTRIES.get(level);if(entries==null)continue;
            for(var it=entries.values().iterator();it.hasNext();){var entry=it.next();var anchor=entry.anchor.get();
                if(anchor==null||anchor.isRemoved()||anchor.getLevel()!=level||!level.hasChunkAt(anchor.getBlockPos())){it.remove();continue;}
                var body=Sable.HELPER.getContaining(anchor);if(body==null||body.isRemoved()){it.remove();continue;}
                long started=VehicleMetrics.begin();process(level,entry,anchor,body);VehicleMetrics.end("vehicle_contacts",started);
            }
        }
    }
    private static boolean crew(LivingEntity entity,BlockEntity anchor,SubLevel body){
        if(Sable.HELPER.getVehicleSubLevel(entity)==body)return true;
        for(Entity rider=entity.getVehicle();rider!=null;rider=rider.getVehicle()){
            if(rider instanceof HummerSeatEntity seat&&anchor instanceof HummerController c&&seat.matches(c))return true;
            if(rider instanceof EitanSeatEntity seat&&anchor instanceof EitanController c&&seat.matches(c))return true;
            if(rider instanceof SkatSeatEntity seat&&anchor instanceof SkatHelmEntity c&&seat.controls(c))return true;
        }
        return false;
    }
    private static Vec3 center(SubLevel body){var b=body.getPlot().getBoundingBox();return body.logicalPose().transformPosition(new Vec3((b.minX()+b.maxX()+1.)*.5,(b.minY()+b.maxY()+1.)*.5,(b.minZ()+b.maxZ()+1.)*.5));}
    private static AABB bounds(SubLevel body){var b=body.getPlot().getBoundingBox();AABB result=null;
        for(double x:new double[]{b.minX(),b.maxX()+1.})for(double y:new double[]{b.minY(),b.maxY()+1.})for(double z:new double[]{b.minZ(),b.maxZ()+1.}){var p=body.logicalPose().transformPosition(new Vec3(x,y,z));var point=new AABB(p,p);result=result==null?point:result.minmax(point);}return result;
    }
    private static void process(ServerLevel level,Entry entry,BlockEntity anchor,SubLevel body){
        var at=center(body);var local=body.logicalPose().transformPositionInverse(new Vector3d(at.x,at.y,at.z));
        var before=body.lastPose().transformPosition(new Vector3d(local));var travel=at.subtract(before.x,before.y,before.z);
        // Admin teleports/loading poses are not physical impacts.
        if(!Double.isFinite(travel.lengthSqr())||travel.lengthSqr()>4)return;
        boolean moving=travel.lengthSqr()>1e-6;
        if(!moving&&level.getGameTime()%4!=0)return;
        var area=bounds(body).minmax(boundsLast(body)).inflate(.15);
        entry.damaged.entrySet().removeIf(e->level.getGameTime()-e.getValue()>40);
        entry.carriedUntil.entrySet().removeIf(e->level.getGameTime()>e.getValue());
        entry.samples.entrySet().removeIf(e->level.getGameTime()-e.getValue().tick>3);
        var axes=new double[3][3];for(int i=0;i<3;i++){var n=body.logicalPose().transformNormal(new Vector3d(i==0?1:0,i==1?1:0,i==2?1:0));axes[i]=new double[]{n.x,n.y,n.z};}
        for(var entity:level.getEntitiesOfClass(LivingEntity.class,area,e->e.isAlive()&&!e.isSpectator()&&!e.noPhysics)){
            if(crew(entity,anchor,body))continue;
            var sample=entry.samples.get(entity.getUUID());
            var motion=sample!=null&&sample.tick==level.getGameTime()-1?entity.position().subtract(sample.position):entity.getDeltaMovement();
            if(motion.lengthSqr()>4)motion=Vec3.ZERO;
            var incoming=sample==null?motion.scale(20):sample.velocity;
            boolean tracked=Sable.HELPER.getTrackingSubLevel(entity)==body;
            entry.samples.put(entity.getUUID(),new Sample(entity.position(),motion.scale(20),level.getGameTime(),tracked));
            if(sample!=null&&sample.tracked||interior(anchor,body,entity.position(),sample==null?entity.position():sample.position))
                entry.carriedUntil.put(entity.getUUID(),level.getGameTime()+12);
            if(entry.carriedUntil.getOrDefault(entity.getUUID(),-1L)>=level.getGameTime())continue;
            Contact contact=contact(level,body,entity,axes,motion,entity.getBoundingBox(),false);
            if(contact==null){
                var info=((dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension)entity).sable$getCollisionInfo();
                if(info!=null&&info.firstCollisions!=null&&info.firstCollisions.containsKey(body)&&info.preDeltaMovement!=null){
                    // Sable can already have stepped/carried an outsider up a sloped
                    // hull. Reconstruct the confirmed contact from its incoming
                    // movement, rather than mistaking that first hit for boarding.
                    var start=sample==null?new Vec3(entity.xo,entity.yo,entity.zo):sample.position;
                    var free=info.preDeltaMovement;var expected=start.add(free);
                    if(free.lengthSqr()<=4&&expected.distanceToSqr(entity.position())<=9)
                        contact=contact(level,body,entity,axes,free,entity.getBoundingBox().move(expected.subtract(entity.position())),true);
                }
            }
            if(contact==null)continue;
            var hit=contact.hit;var normal=new Vec3(hit.nx(),hit.ny(),hit.nz());
            // Deck/floor support stays entirely with Sable. Passengers can walk.
            if(Math.abs(normal.y)>.55)continue;
            double horizontal=Math.hypot(normal.x,normal.z);if(horizontal<1e-6)continue;
            normal=new Vec3(normal.x/horizontal,0,normal.z/horizontal);
            // Ordinary world collision still limits separation (no teleport through walls).
            if(!contact.forecast&&hit.correction()>.001){
                var oldPosition=entity.position();entity.move(MoverType.SELF,normal.scale(hit.correction()));
                if(entity instanceof ServerPlayer player&&entity.position().distanceToSqr(oldPosition)>.0025)
                    player.connection.teleport(entity.getX(),entity.getY(),entity.getZ(),entity.getYRot(),entity.getXRot());
            }
            entry.samples.put(entity.getUUID(),new Sample(entity.position(),motion.scale(20),level.getGameTime(),Sable.HELPER.getTrackingSubLevel(entity)==body));
            // deltaMovement is not world velocity after Sable changes reference frames.
            // Use observed motion before the contact, avoiding repeated amplified hits.
            double closing=Math.max(0,contact.velocity.subtract(incoming).dot(normal));
            double vehicleSpeed=contact.velocity.length();
            if(vehicleSpeed<.5||closing<.5)continue;
            double resistance=Math.clamp(entity.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),0,1);
            var old=entity.getDeltaMovement();double outward=old.dot(normal);
            double desired=Math.min(.9,closing/20+.10)*(1-resistance);
            if(desired>outward){var impulse=normal.scale(desired-outward);entity.setDeltaMovement(old.add(impulse).add(0,.08*(1-resistance),0));entity.hasImpulse=true;entity.hurtMarked=true;}
            float damage=VehicleImpactMath.damage(closing,vehicleSpeed);
            if(damage<=0||entry.damaged.containsKey(entity.getUUID())&&level.getGameTime()-entry.damaged.get(entity.getUUID())<10)continue;
            Player driver=driver(level,anchor);
            if(entity instanceof Player victim&&(!level.getServer().isPvpAllowed()||driver!=null&&!driver.canHarmPlayer(victim)))continue;
            var source=new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(IMPACT),driver);
            entry.damaged.put(entity.getUUID(),level.getGameTime());entity.hurt(source,damage);VehicleMetrics.hit("vehicle_impact");
        }
    }
    private static AABB boundsLast(SubLevel body){var b=body.getPlot().getBoundingBox();AABB result=null;for(double x:new double[]{b.minX(),b.maxX()+1.})for(double y:new double[]{b.minY(),b.maxY()+1.})for(double z:new double[]{b.minZ(),b.maxZ()+1.}){var p=body.lastPose().transformPosition(new Vec3(x,y,z));var a=new AABB(p,p);result=result==null?a:result.minmax(a);}return result;}
    private static boolean interior(BlockEntity anchor,SubLevel body,Vec3 now,Vec3 before){
        var origin=anchor instanceof HummerController h?h.origin():anchor instanceof EitanController e?e.origin():((SkatHelmEntity)anchor).origin();
        var p=body.logicalPose().transformPositionInverse(now).subtract(origin.getX(),origin.getY(),origin.getZ());
        var q=body.lastPose().transformPositionInverse(before).subtract(origin.getX(),origin.getY(),origin.getZ());
        // Walking/jumping occupants keep Sable's ordinary interior collision.
        // Requiring BOTH frames prevents a fast hull from treating an outsider
        // swept through its nose as an established occupant.
        return inside(anchor,p)&&inside(anchor,q);
    }
    private static boolean inside(BlockEntity anchor,Vec3 p){
        if(anchor instanceof HummerController)return Math.abs(p.x)<1.05&&p.z> -1.4&&p.z<2.5&&p.y>.35&&p.y<1.7;
        if(anchor instanceof EitanController)return Math.abs(p.x)<1.4&&p.z> -3.5&&p.z<4.2&&p.y>.55&&p.y<2.7;
        return Math.abs(p.x)<4.2&&p.z> -8&&p.z<10&&p.y>.8&&p.y<8;
    }
    private record Contact(VehicleImpactMath.Hit hit,Vec3 velocity,boolean forecast){}
    private static Contact contact(ServerLevel level,SubLevel body,LivingEntity entity,double[][] axes,Vec3 motion,AABB box,boolean forecast){
        var mid=box.getCenter();var half=new double[]{box.getXsize()/2,box.getYsize()/2,box.getZsize()/2};
        AABB localBounds=null;var search=box.minmax(box.move(motion.scale(-1))).inflate(1.6);
        for(double x:new double[]{search.minX,search.maxX})for(double y:new double[]{search.minY,search.maxY})for(double z:new double[]{search.minZ,search.maxZ}){var p=body.logicalPose().transformPositionInverse(new Vec3(x,y,z));var a=new AABB(p,p);localBounds=localBounds==null?a:localBounds.minmax(a);}
        var plot=body.getPlot().getBoundingBox();int x0=Math.max(plot.minX(),(int)Math.floor(localBounds.minX)),x1=Math.min(plot.maxX(),(int)Math.floor(localBounds.maxX));
        int y0=Math.max(plot.minY(),(int)Math.floor(localBounds.minY)),y1=Math.min(plot.maxY(),(int)Math.floor(localBounds.maxY));int z0=Math.max(plot.minZ(),(int)Math.floor(localBounds.minZ)),z1=Math.min(plot.maxZ(),(int)Math.floor(localBounds.maxZ));
        Contact best=null;double score=-Double.MAX_VALUE;var context=CollisionContext.of(entity);
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
            var pos=new BlockPos(x,y,z);var state=level.getBlockState(pos);if(!VehicleAccess.part(state))continue;
            for(var solid:state.getCollisionShape(level,pos,context).toAabbs()){
                var q=solid.getCenter().add(x,y,z);var p=body.logicalPose().transformPosition(q);var last=body.lastPose().transformPosition(q);var travel=p.subtract(last);
                if(travel.lengthSqr()>4)continue;
                var relative=motion.subtract(travel);var delta=mid.subtract(p);
                var hit=VehicleImpactMath.sweep(new double[]{delta.x,delta.y,delta.z},half,new double[]{solid.getXsize()/2,solid.getYsize()/2,solid.getZsize()/2},axes,new double[]{relative.x,relative.y,relative.z});
                if(hit==null||Math.abs(hit.ny())>.55)continue;
                double closing=-(relative.x*hit.nx()+relative.y*hit.ny()+relative.z*hit.nz());
                double rank=closing*10-hit.time()+hit.correction()*.001;
                if(rank>score){score=rank;best=new Contact(hit,travel.scale(20),forecast);}
            }
        }
        return best;
    }
    private static Player driver(ServerLevel level,BlockEntity anchor){
        // Our seats deliberately live in world coordinates, outside the storage
        // plot. Resolve their explicit controller binding for attribution/PvP.
        for(var p:level.players()){
            if(anchor instanceof HummerController c&&p.getVehicle() instanceof HummerSeatEntity seat&&seat.seatIndex()==0&&seat.matches(c))return p;
            if(anchor instanceof EitanController c&&p.getVehicle() instanceof EitanSeatEntity seat&&seat.seatIndex()==0&&seat.matches(c))return p;
            if(anchor instanceof SkatHelmEntity c&&p.getVehicle() instanceof SkatSeatEntity seat&&seat.controls(c))return p;
        }return null;
    }
    private VehicleContacts(){}
}
