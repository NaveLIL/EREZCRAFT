package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.interstice.vehicle.*;

/** Actual client driver, real tyres and a deliberately removed prepared roadway. */
@Mod("erez_rd01_check")
@EventBusSubscriber(modid="erez_rd01_check",value=Dist.CLIENT)
public final class Rd01BrakeCheck {
    static final JsonObject report=new JsonObject();static boolean started,closing,done,observedBlock;
    static long deadline;static int phase,ticks,hole,frames;static double injectedDistance,initialY;static String stoppedInventory,pending;
    static ServerLevel level;static Rd01Controller c;static CompletableFuture<?> work;static NativeChunkSettler.Session settling;
    static Minecraft mc(){return Minecraft.getInstance();}static ServerPlayer p(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static void save(){try{Files.writeString(mc().gameDirectory.toPath().resolve("rd01-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}static void next(){phase++;ticks=0;report.addProperty("phase",phase);save();}
    static void shot(String name){pending=name;frames=8;}
    // Measure the actual forward-most collider, rather than calling the chassis
    // origin's distance a bumper clearance. The near edge of the hole is half a
    // block before its first row centre.
    static double frontClearance(){
        double front=Double.NEGATIVE_INFINITY;var job=c.job;int[] poses=c.collisionStates();
        for(var cell:Rd01Data.CELLS)for(var box:Rd01Data.shape(cell,poses).toAabbs())
            for(double x:new double[]{box.minX,box.maxX})for(double y:new double[]{box.minY,box.maxY})for(double z:new double[]{box.minZ,box.maxZ}){
                var at=c.world(cell.pos().getX()+x,cell.pos().getY()+y,cell.pos().getZ()+z);
                double distance=(at.x-job.start.getX()-.5)*job.direction.getStepX()+(at.z-job.start.getZ()-.5)*job.direction.getStepZ();
                front=Math.max(front,distance);
            }
        return hole-.5-front;
    }
    static void finish(boolean passed,String error){report.addProperty("passed",passed);report.addProperty("error",error);save();settling=new NativeChunkSettler.Session("rd01-braking-shutdown",300);closing=true;}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){if(pending!=null&&--frames<=0){Screenshot.grab(mc().gameDirectory,"rd01-"+pending+".png",mc().getMainRenderTarget(),m->{});pending=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){var mc=mc();try{
        if(done)return;
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/rd01-native-"),"Owned root");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(10);report.addProperty("scenario","real client driver, dynamic braking before a removed 3 m roadway section");report.addProperty("owner_world_used",false);report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/rd01-owned-brake")),"Fresh owned brake world");mc.createWorldOpenFlows().createFreshLevel("rd01-owned-brake",new LevelSettings("RD01 actual braking",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
        if(mc.getSingleplayerServer()==null||mc.player==null)return;mc.mouseHandler.releaseMouse();
        if(work!=null){if(!work.isDone())return;work.join();work=null;}
        if(closing){if(pending!=null)return;if(settling.ready()||settling.failed()){report.add("shutdown",settling.report());save();done=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}else submit(()->settling.tick(mc.getSingleplayerServer()));return;}
        need(System.nanoTime()<deadline,"Brake test deadline phase "+phase);if(pending!=null)return;ticks++;
        switch(phase){
            case 0->{if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);for(int cx=-1;cx<=1;cx++)for(int cz=-5;cz<=1;cz++)level.setChunkForced(cx,cz,true);for(int x=-8;x<=8;x++)for(int z=-70;z<=12;z++)level.setBlock(new BlockPos(x,99,z),Blocks.DIRT.defaultBlockState(),3);p().teleportTo(level,6,104,6,Set.of(),180,10);p().getAbilities().flying=true;p().onUpdateAbilities();});next();}
            case 1->{work=mc.getSingleplayerServer().submit(()->Rd01Assembly.create(level,new BlockPos(0,100,0),p().getUUID())).thenCompose(f->f).thenAccept(body->{var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof Rd01Controller value)c=value;need(c!=null,"Brake controller");});next();}
            case 2->{if(ticks<100)return;submit(()->need(Rd01SeatEntity.mount(c,0,p()),"Real brake driver mount"));next();}
            case 3->{if(ticks<60)return;submit(()->{for(int i=0;i<9;i++){c.inventory.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));c.inventory.setStackInSlot(9+i,new ItemStack(Items.GRAVEL,64));c.inventory.setStackInSlot(18+i,new ItemStack(Rd01Vehicles.MIX.get(),64));}c.engine=true;c.automatic=true;c.job=RoadJob.begin(c,32,0);});next();}
            case 4->{if(c.job.phase==RoadJob.Phase.SURVEY)return;need(c.job.phase==RoadJob.Phase.READY,"Brake route survey "+c.status);submit(()->c.action(p(),6,0));next();}
            case 5->{need(ticks<700,"Could not reach braking test speed "+c.speed+" "+c.status);need(c.working,"Premature stop "+c.status);if(c.speed<4||c.job.prepared-c.job.distance()<16)return;submit(()->{injectedDistance=c.job.distance();initialY=c.world(0,0,0).y;hole=(int)Math.ceil(injectedDistance)+11;need(hole+2<c.job.prepared,"Hole must be in completed runway");report.addProperty("speed_at_removal_kmh",c.speed*3.6);report.addProperty("hole_row",hole);report.addProperty("distance_at_removal",injectedDistance);int y=Math.floorDiv(c.job.top16-1,16);for(int a=-2;a<=2;a++)for(int i=hole;i<hole+3;i++){var at=c.job.start.offset(c.job.direction.getStepX()*i-c.job.direction.getStepZ()*a,y-c.job.start.getY(),c.job.direction.getStepZ()*i+c.job.direction.getStepX()*a);need(level.getBlockState(at).getBlock() instanceof RoadSurfaceBlock,"Prepared hole cell");level.setBlock(at,Blocks.AIR.defaultBlockState(),3);}});next();}
            case 6->{need(ticks<200,"Brake reaction timeout "+c.status);need(c.body().logicalPose().transformNormal(new org.joml.Vector3d(0,1,0)).y>.9&&Math.abs(c.world(0,0,0).y-initialY)<.15,"RD01 fell or rolled at hole");if(c.job.phase==RoadJob.Phase.BLOCKED){need(c.status.equals("foundation_changed"),"Wrong stop cause "+c.status);observedBlock=true;}if(!observedBlock||c.speed>.1)return;need(!c.working&&c.brake&&c.parking(),"Stop did not engage parking brake");double remaining=hole-c.job.distance(),front=frontClearance();need(remaining>5,"Insufficient origin stop distance "+remaining);need(front>1,"Front collider too close to gap "+front);report.addProperty("coast_after_removal_m",c.job.distance()-injectedDistance);report.addProperty("origin_to_hole_row_centre_m",remaining);report.addProperty("front_collider_to_hole_edge_m",front);report.addProperty("actual_braking_before_hole",true);submit(()->stoppedInventory=c.inventory.serializeNBT(level.registryAccess()).toString());next();}
            case 7->{if(ticks<100)return;submit(()->{need(stoppedInventory.equals(c.inventory.serializeNBT(level.registryAccess()).toString()),"Construction continued after blocking");need(c.job.phase==RoadJob.Phase.BLOCKED&&c.job.distance()<hole-5,"Stopped machine crept into gap");report.addProperty("blocked_inventory_stable_100_ticks",true);level.getServer().saveEverything(false,true,true);});shot("braked-driver");next();}
            case 8->{submit(()->{var at=c.world(10,6,-4);var aim=c.world(0,0,-6);p().stopRiding();double dx=aim.x-at.x,dy=aim.y-at.y-p().getEyeHeight(),dz=aim.z-at.z;p().teleportTo(level,at.x,at.y,at.z,Set.of(),(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));p().getAbilities().flying=true;p().onUpdateAbilities();});next();}
            case 9->{if(ticks<40)return;shot("braked-gap-exterior");next();}
            case 10->{finish(true,"");}
        }
    }catch(Throwable error){error.printStackTrace();finish(false,error.toString());}}
}
