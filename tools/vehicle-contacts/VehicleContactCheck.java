package pro.erez.launcher.ocean;

import com.google.gson.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import pro.erez.interstice.vehicle.*;
import pro.erez.interstice.ship.*;

/** Actual Sable rigid bodies on an owned fixture; controlled contact speeds, not a driving/capacity test. */
@Mod("erez_vehicle_contact_check")
@EventBusSubscriber(modid="erez_vehicle_contact_check")
public final class VehicleContactCheck {
    static final Path ROOT=Path.of("").toAbsolutePath(),REPORT=ROOT.resolve("vehicle-contacts.json");
    static final UUID OWNER=UUID.fromString("a23d0101-1234-4567-9012-340000001501");
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static ServerLevel level;static final ServerSubLevel[] bodies=new ServerSubLevel[3];static final BlockEntityInfo[] anchors=new BlockEntityInfo[3];
    record BlockEntityInfo(net.minecraft.world.level.block.entity.BlockEntity value,BlockPos origin){}
    static int phase,ticks,total,type,trial;static boolean done,initialized;static CompletableFuture<?> task;
    static LivingEntity target;static Vec3 point,normal,initial,initialLocal;static float health;static double peakImpulse,travel,floorY;static int mobTickStart;static JsonObject active;static Vector3d desired;static final JsonArray sources=new JsonArray();
    static ServerSubLevel nativeBody;static Vector3d nativeVelocity;
    @SubscribeEvent public static void hurt(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e){if(e.getEntity()!=target||active==null)return;var j=new JsonObject();j.addProperty("type",e.getSource().getMsgId());j.addProperty("damage",e.getAmount());j.addProperty("tick",level.getGameTime());
        if(trial==6){var diagnostic=new JsonArray();for(int i=0;i<3;i++){var body=bodies[i];var origin=anchors[i].origin();var local=body.logicalPose().transformPositionInverse(target.position()).subtract(origin.getX(),origin.getY(),origin.getZ());var previous=body.lastPose().transformPositionInverse(new Vec3(target.xo,target.yo,target.zo)).subtract(origin.getX(),origin.getY(),origin.getZ());var x=new JsonObject();x.addProperty("vehicle",i);x.addProperty("local_at_hurt",local.toString());x.addProperty("last_local_at_hurt",previous.toString());x.addProperty("tracking_this",Sable.HELPER.getTrackingSubLevel(target)==body);x.addProperty("origin",origin.toShortString());diagnostic.add(x);}j.add("floor_diagnostics",diagnostic);}
        sources.add(j);}
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static void write(){try{report.add("cases",cases);Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;write();}
    static BlockEntityInfo find(ServerSubLevel body){var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++){
        var e=level.getBlockEntity(new BlockPos(x,y,z));if(e instanceof HummerController c)return new BlockEntityInfo(c,c.origin());if(e instanceof EitanController c)return new BlockEntityInfo(c,c.origin());if(e instanceof SkatHelmEntity c)return new BlockEntityInfo(c,c.origin());
    }throw new IllegalStateException("Assembly anchor absent");}
    static Vec3 front(){var body=bodies[type];var bounds=body.getPlot().getBoundingBox();var origin=anchors[type].origin();AABB chosen=null;
        for(int x=bounds.minX();x<=bounds.maxX();x++)for(int y=bounds.minY();y<=bounds.maxY();y++)for(int z=bounds.minZ();z<=bounds.maxZ();z++){
            var at=new BlockPos(x,y,z);var state=level.getBlockState(at);if(!VehicleAccess.part(state))continue;
            for(var q:state.getCollisionShape(level,at).toAabbs()){var a=q.move(x,y,z);var center=a.getCenter();if((trial==4?Math.abs(center.z-origin.getZ()):Math.abs(center.x-origin.getX()))>.85||center.y-origin.getY()<.6||center.y-origin.getY()>2.4)continue;
                if(chosen==null||(trial==3?a.maxZ>chosen.maxZ:trial==4?a.maxX>chosen.maxX:a.minZ<chosen.minZ))chosen=a;
            }
        }need(chosen!=null,"Actual hull collider");return new Vec3(trial==4?chosen.maxX:chosen.getCenter().x,chosen.getCenter().y,trial==3?chosen.maxZ:trial==4?chosen.getCenter().z:chosen.minZ);
    }
    static void passive(Mob mob){try{mob.setNoAi(false);for(String name:new String[]{"goalSelector","targetSelector"}){var field=Mob.class.getDeclaredField(name);field.setAccessible(true);((net.minecraft.world.entity.ai.goal.GoalSelector)field.get(mob)).removeAllGoals(g->true);}mob.getNavigation().stop();mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);mob.setPersistenceRequired();mob.setSilent(true);}catch(Exception e){throw new RuntimeException(e);}}
    static Zombie zombie(Vec3 at){var z=EntityType.HUSK.create(level);need(z!=null,"Husk factory");passive(z);z.setNoGravity(true);z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);z.setHealth(200);z.setPos(at);need(level.addFreshEntity(z),"Add target");return z;}
    static Vec3 floor(){var origin=anchors[type].origin();double x=origin.getX()+.15,z=origin.getZ()+1,top=-Double.MAX_VALUE;
        for(int y=origin.getY()-1;y<=origin.getY()+(type==2?4:1);y++)for(var a:level.getBlockState(BlockPos.containing(x,y,z)).getCollisionShape(level,BlockPos.containing(x,y,z)).toAabbs()){
            var q=a.move(Math.floor(x),y,Math.floor(z));if(x>=q.minX&&x<=q.maxX&&z>=q.minZ&&z<=q.maxZ&&q.maxY<origin.getY()+(type==2?4:1.35))top=Math.max(top,q.maxY);
        }need(top>origin.getY()-1,"Interior floor found");return new Vec3(x,top,z);}
    static ServerPlayer player(){var profile=new com.mojang.authlib.GameProfile(OWNER,"ImpactCrew");var p=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),connection,p,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet){}
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener listener){}
        };p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);level.addNewPlayer(p);return p;}
    static void begin(){var body=bodies[type];var h=RigidBodyHandle.of(body);need(h.isValid(),"Rigid body ready");h.addLinearAndAngularVelocity(new Vector3d(h.getLinearVelocity()).negate(),new Vector3d(h.getAngularVelocity()).negate());
        var local=front();point=body.logicalPose().transformPosition(local);var n=body.logicalPose().transformNormal(new Vector3d(trial==4?1:0,0,trial==3?1:trial==4?0:-1));normal=new Vec3(n.x,0,n.z).normalize();
        double gap=trial==0?-.12:trial==1?.12:.55;
        target=zombie(point.add(normal.scale(.3+gap)).add(0,-.7,0));
        if(trial==5){target.discard();var p=player();var a=anchors[type].value();
            if(a instanceof HummerController c){var s=HummerData.SEATS.getFirst();p.setPos(c.world(s.x(),s.y(),s.z()));need(HummerSeatEntity.mount(c,0,p),"Mount Hummer crew");}
            else if(a instanceof EitanController c){var s=EitanData.SEATS.getFirst();p.setPos(c.world(s.x(),s.y(),s.z()));need(EitanSeatEntity.mount(c,0,p),"Mount Eitan crew");}
            else {var o=anchors[type].origin();p.setPos(body.logicalPose().transformPosition(new Vec3(o.getX()-1.5,o.getY()+4.6,o.getZ()-4.5)));need(SkatSeatEntity.mount(level,o.offset(-2,4,-5),p),"Mount Skat crew");}target=p;
        }
        if(trial==6){target.discard();var localFloor=floor();floorY=localFloor.y;var bird=EntityType.CHICKEN.create(level);need(bird!=null,"Floor walker factory");passive(bird);bird.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);bird.setHealth(200);bird.setPos(body.logicalPose().transformPosition(localFloor.add(0,.04,0)));level.addFreshEntity(bird);target=bird;}
        initial=target.position();initialLocal=body.logicalPose().transformPositionInverse(initial);mobTickStart=target.tickCount;health=target.getHealth();peakImpulse=0;travel=0;sources.asList().clear();
        desired=new Vector3d(normal.x*(trial==0?0:trial==1?1:8),0,normal.z*(trial==0?0:trial==1?1:8));
        active=new JsonObject();active.addProperty("vehicle",new String[]{"hummer","eitan","skat"}[type]);active.addProperty("case",new String[]{"parked_penetration","crawl","moving_front","moving_rear","moving_side","seated_survival_player","standing_interior_floor"}[trial]);active.addProperty("health_before",health);active.addProperty("initial",initial.toString());cases.add(active);write();
    }
    @SubscribeEvent public static void pre(ServerTickEvent.Pre e){if(nativeBody!=null&&nativeVelocity!=null){var h=RigidBodyHandle.of(nativeBody);if(h.isValid())h.addLinearAndAngularVelocity(new Vector3d(nativeVelocity).sub(h.getLinearVelocity()),new Vector3d(h.getAngularVelocity()).negate());}if(done||phase!=3||desired==null)return;var h=RigidBodyHandle.of(bodies[type]);if(h.isValid())h.addLinearAndAngularVelocity(new Vector3d(desired).sub(h.getLinearVelocity()),new Vector3d(h.getAngularVelocity()).negate());}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void post(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(!initialized){need(Files.isRegularFile(ROOT.resolve(".owned-vehicle-contacts")),"Owned isolated marker required");level=server.overworld();initialized=true;report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));report.addProperty("owner_world_used",false);report.addProperty("fixture","Actual Sable rigid bodies; fixed speed via rigid-body velocity, no moving teleports");}
        need(++total<2400,"Tick deadline");if(task!=null){if(!task.isDone())return;task.join();task=null;}ticks++;
        switch(phase){
            case 0->{for(int x=-2;x<=7;x++)for(int z=-5;z<=5;z++)level.setChunkForced(x,z,true);if(ticks<40)return;for(int x=-16;x<=110;x++)for(int z=-65;z<=65;z++)level.setBlock(new BlockPos(x,179,z),Blocks.STONE.defaultBlockState(),2);next();}
            case 1->{if(type==0)task=HummerAssembly.create(level,new BlockPos(0,181,0),OWNER).thenAccept(b->bodies[0]=b);else if(type==1)task=EitanAssembly.create(level,new BlockPos(32,181,0),OWNER).thenAccept(b->bodies[1]=b);else task=SkatAssembly.create(level,new BlockPos(64,182,0),OWNER).thenAccept(b->bodies[2]=b);type++;if(type==3){type=0;next();}}
            case 2->{if(ticks<140)return;for(int i=0;i<3;i++){anchors[i]=find(bodies[i]);VehicleAccess.register(anchors[i].value());}VehicleMetrics.start(60);begin();next();}
            case 3->{if(target!=null){peakImpulse=Math.max(peakImpulse,target.getDeltaMovement().dot(normal));travel=target.position().subtract(initial).dot(normal);active.addProperty("health_after",target.getHealth());active.addProperty("outward_velocity_blocks_tick",peakImpulse);active.addProperty("separation_metres",travel);active.addProperty("tracking",Sable.HELPER.getTrackingSubLevel(target)==bodies[type]);active.addProperty("position",target.position().toString());active.add("damage_sources",sources.deepCopy());active.addProperty("actual_body_mps",RigidBodyHandle.of(bodies[type]).getLinearVelocity().length());if(ticks%5==0)write();}
                if(ticks<35)return;need(target!=null&&target.isAlive(),"Target remains finite/alive");if(trial<2||trial>=5)need(target.getHealth()==health,"No parked/crawl/passenger/floor damage");else {need(target.getHealth()<health,"Actual moving contact damage "+type+"/"+trial);need(sources.asList().stream().anyMatch(j->j.getAsJsonObject().get("type").getAsString().equals("interstice.vehicle_impact")),"Registered vehicle impact damage source");need(peakImpulse>.05||travel>.3,"Actual outward reaction "+type);}if(trial==0)need(travel>.01,"Static hull separation "+type);
                active.addProperty("entity_ticks_elapsed",target.tickCount-mobTickStart);if(target instanceof Mob mob){need(target.tickCount-mobTickStart>=25,"Target actually ticked");need(!mob.isNoAi(),"Ordinary creature movement physics enabled");}
                if(trial==5){var resolver=VehicleContacts.class.getDeclaredMethod("driver",ServerLevel.class,net.minecraft.world.level.block.entity.BlockEntity.class);resolver.setAccessible(true);need(resolver.invoke(null,level,anchors[type].value())==target,"Actual seated driver attribution");active.addProperty("driver_resolved_from_world_seat",true);}
                if(trial==6){var feet=bodies[type].logicalPose().transformPositionInverse(target.position());active.addProperty("floor_error_m",feet.y-floorY);active.addProperty("floor_relative_drift_m",feet.distanceTo(initialLocal));need(Math.abs(feet.y-floorY)<.3&&feet.distanceTo(initialLocal)<2&&target.position().distanceTo(initial)>2,"Standing creature actually carried on floor");}
                target.stopRiding();target.discard();target=null;desired=null;trial++;if(trial==7){trial=0;type++;}if(type==3){report.addProperty("metrics",VehicleMetrics.report());report.addProperty("passed",true);write();done=true;if(server.isDedicatedServer())server.halt(false);return;}begin();ticks=0;
            }
        }
    }catch(Throwable e){e.printStackTrace();report.addProperty("passed",false);report.addProperty("error",e.toString());write();done=true;if(server.isDedicatedServer())server.halt(false);}}
}
