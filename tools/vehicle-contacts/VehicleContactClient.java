package pro.erez.launcher.ocean;

import java.nio.file.*;
import java.util.Set;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

/** Isolated full-pack renderer and real client/server player contact. */
@EventBusSubscriber(modid="erez_vehicle_contact_check",value=Dist.CLIENT)
public final class VehicleContactClient {
    static boolean started,closing,finished;static long deadline;static CompletableFuture<?> task;static int frames,shotDelay,nativeStage;static long contactAt;static String shot;static net.minecraft.world.phys.Vec3 initial;static float minClientHealth=200;
    static Minecraft mc(){return Minecraft.getInstance();}
    static void save(){try{Files.writeString(mc().gameDirectory.toPath().resolve("vehicle-contact-validation.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(VehicleContactCheck.report));}catch(Exception e){throw new RuntimeException(e);}}
    @SubscribeEvent public static void render(RenderFrameEvent.Post e){if(shot!=null&&--shotDelay<=0){Screenshot.grab(mc().gameDirectory,shot,mc().getMainRenderTarget(),m->{});shot=null;}}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){var mc=mc();try{
        if(finished)return;
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;VehicleContactCheck.need(mc.gameDirectory.toString().replace('\\','/').contains("/.verification/vehicle-contact-native-"),"Owned native contact profile");
            Files.writeString(mc.gameDirectory.toPath().resolve(".owned-vehicle-contacts"),"Owned native contact check");started=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("contact-owned",new LevelSettings("Vehicle collision acceptance",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261101,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        if(task!=null){if(!task.isDone())return;task.join();task=null;}
        if(closing){if(shot!=null)return;save();finished=true;mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();return;}
        VehicleContactCheck.need(System.nanoTime()<deadline,"Native contact deadline");if(mc.player==null||mc.getSingleplayerServer()==null)return;mc.mouseHandler.releaseMouse();
        if(++frames%60==0&&VehicleContactCheck.phase>=2&&!VehicleContactCheck.done){task=mc.getSingleplayerServer().submit(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(VehicleContactCheck.level,35,193,28,Set.of(),180,24);});}
        if(VehicleContactCheck.done){
            if(!VehicleContactCheck.report.get("passed").getAsBoolean()){closing=true;save();return;}
            if(nativeStage==0){nativeStage=1;task=mc.getSingleplayerServer().submit(()->{
                var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.stopRiding();p.setGameMode(GameType.SURVIVAL);p.getAbilities().flying=false;p.onUpdateAbilities();p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);p.setHealth(200);
                VehicleContactCheck.type=0;VehicleContactCheck.trial=2;var body=VehicleContactCheck.bodies[0];var local=VehicleContactCheck.front();var at=body.logicalPose().transformPosition(local);var n=body.logicalPose().transformNormal(new org.joml.Vector3d(0,0,-1));n.y=0;n.normalize();initial=at.add(n.x*.85,-.7,n.z*.85);p.teleportTo(VehicleContactCheck.level,initial.x,initial.y,initial.z,Set.of(),0,0);p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                VehicleContactCheck.nativeBody=body;VehicleContactCheck.nativeVelocity=new org.joml.Vector3d(n).mul(8);contactAt=VehicleContactCheck.level.getGameTime();VehicleContactCheck.report.addProperty("native_pvp_enabled",VehicleContactCheck.level.getServer().isPvpAllowed());
            });return;}
            if(nativeStage==1){minClientHealth=Math.min(minClientHealth,mc.player.getHealth());if(VehicleContactCheck.level.getGameTime()-contactAt<45)return;nativeStage=2;task=mc.getSingleplayerServer().submit(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();VehicleContactCheck.report.addProperty("native_player_health_after",p.getHealth());VehicleContactCheck.report.addProperty("native_player_displacement_m",p.position().distanceTo(initial));VehicleContactCheck.need(p.isAlive()&&p.getHealth()<200,"Native actual-player impact damage");VehicleContactCheck.need(p.position().distanceTo(initial)>.3,"Native actual-player displacement");VehicleContactCheck.nativeVelocity=new org.joml.Vector3d();contactAt=VehicleContactCheck.level.getGameTime();});return;}
            if(nativeStage==2){minClientHealth=Math.min(minClientHealth,mc.player.getHealth());if(VehicleContactCheck.level.getGameTime()-contactAt<25)return;var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();double gap=mc.player.position().distanceTo(p.position());VehicleContactCheck.report.addProperty("native_client_server_position_gap_m",gap);VehicleContactCheck.report.addProperty("native_client_final_health",mc.player.getHealth());VehicleContactCheck.report.addProperty("native_server_final_health",p.getHealth());VehicleContactCheck.need(mc.player.getHealth()<199&&Math.abs(mc.player.getHealth()-p.getHealth())<1&&gap<1,"Client received damage and position correction");VehicleContactCheck.report.addProperty("native_real_player_contact_passed",true);nativeStage=3;
                task=mc.getSingleplayerServer().submit(()->{p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(VehicleContactCheck.level,35,193,28,Set.of(),180,24);});return;
            }
            mc.setScreen(null);shot="vehicle-three-contacts.png";shotDelay=8;save();closing=true;
        }
    }catch(Throwable error){error.printStackTrace();VehicleContactCheck.report.addProperty("passed",false);VehicleContactCheck.report.addProperty("client_error",error.toString());save();finished=true;mc.stop();}}
}
