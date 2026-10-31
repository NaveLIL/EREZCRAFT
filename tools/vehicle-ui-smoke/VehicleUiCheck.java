package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.clientui.*;
import pro.erez.clientui.presence.*;
import pro.erez.clientui.vehicle.*;
import pro.erez.interstice.client.*;
import pro.erez.interstice.ship.*;
import pro.erez.interstice.vehicle.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

/** Fresh owned flat world, exact released core, real Sable vehicles and normal packets. */
@Mod("erez_vehicle_check")
@EventBusSubscriber(modid="erez_vehicle_check",value=Dist.CLIENT)
public final class VehicleUiCheck {
    static final JsonObject report=new JsonObject();static final JsonArray shots=new JsonArray();
    static boolean started,closing,done;static int phase,ticks,frames;static long deadline;
    static CompletableFuture<?> work;static ServerLevel level;static EitanController serverEitan;
    static SkatHelmEntity serverHelm;static String pendingShot;static int delay;
    static NativeChunkSettler.Session settling;static int ackBefore;static boolean engineBefore,parkingBefore;
    static int lightBefore;static long roleSince;static String cargoAccess;
    static Minecraft mc(){return Minecraft.getInstance();}
    static void need(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    static ServerPlayer player(){return mc().getSingleplayerServer().getPlayerList().getPlayers().getFirst();}
    static void submit(Runnable r){work=mc().getSingleplayerServer().submit(r);}
    static void next(){phase++;ticks=0;System.out.println("VEHICLE_UI_PHASE "+phase);write();}
    static void shot(String name){pendingShot=name;delay=4;shots.add(name);}
    static void write(){try{report.addProperty("phase",phase);report.addProperty("owner_profile_used",false);report.add("screenshots",shots);Files.writeString(mc().gameDirectory.toPath().resolve("vehicle-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void finish(boolean ok,String error){if(closing)return;report.addProperty("passed",ok);report.addProperty("error",error);write();KeyMapping.releaseAll();if(mc().screen!=null)mc().screen.onClose();settling=new NativeChunkSettler.Session("vehicle-ui-shutdown",300);closing=true;}
    static EitanController clientEitan(){var c=EitanClient.vehicle();need(c!=null,"Native Eitan passenger/controller missing");return c;}
    static EitanDashboard dashboard(){try{var f=mc().screen.getClass().getDeclaredField("erez$dashboard");f.setAccessible(true);return (EitanDashboard)f.get(mc().screen);}catch(Exception e){throw new RuntimeException(e);}}
    static void bounds(Screen screen){for(var child:screen.children())if(child instanceof AbstractWidget b)need(b.getX()>=0&&b.getY()>=0&&b.getRight()<=screen.width&&b.getBottom()<=screen.height,"Native widget out of screen: "+b.getMessage());}
    static void role(String key){need(ClientPresence.current()!=null&&ClientPresence.current().details().equals(Component.translatable("presence.erezcraft_ui."+key).getString()),"Presence role mismatch: "+ClientPresence.current());}
    static void resized(int w,int h,int scale){org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc().getWindow().getWindow(),w,h);mc().options.guiScale().set(scale);mc().resizeDisplay();}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){if(pendingShot!=null&&--delay<=0){String n=pendingShot;pendingShot=null;Screenshot.grab(mc().gameDirectory,n,mc().getMainRenderTarget(),m->{});}}
    @SubscribeEvent public static void server(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event){if(settling!=null&&!done)settling.tick(event.getServer());}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;var mc=mc();try{
        if(closing){if(settling.ready()||settling.failed()){report.add("shutdown_settle",settling.report());write();done=true;if(mc.level!=null)mc.level.disconnect();mc.disconnect(new TitleScreen());mc.stop();}return;}
        if(!started){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
            need(mc.gameDirectory.getCanonicalPath().replace('\\','/').contains("/.verification/vehicle-native-"),"Owned profile guard");
            need(ModList.get().isLoaded("distanthorizons"),"DH missing");need(ModList.get().getModContainerById(ClientUi.ID).orElseThrow().getModInfo().getVersion().toString().equals("0.3.0"),"Wrong candidate");
            report.addProperty("dh_loaded",true);report.addProperty("started_utc",java.time.Instant.now().toString());report.addProperty("client_ui_version","0.3.0");
            mc.options.pauseOnLostFocus=false;resized(1600,900,2);deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);started=true;
            need(!Files.exists(mc.gameDirectory.toPath().resolve("saves/vehicle-ui-owned")),"Fresh world required");var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0,null);
            mc.createWorldOpenFlows().createFreshLevel("vehicle-ui-owned",new LevelSettings("Owned vehicle UI verification",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261031L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;
        }
        need(System.nanoTime()<deadline,"Native deadline at phase "+phase);
        if(mc.screen instanceof BackupConfirmScreen){for(var child:mc.screen.children())if(child instanceof Button b&&b.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text&&text.getKey().equals("selectWorld.backupJoinSkipButton")){b.onPress();return;}}
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;
        mc.mouseHandler.releaseMouse();if(work!=null){if(!work.isDone())return;work.join();work=null;}
        if(pendingShot!=null)return;ticks++;
        switch(phase){
            case 0 -> {if(mc.screen!=null)return;submit(()->{level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);var origin=new BlockPos(0,100,0);for(int x=-12;x<=12;x++)for(int z=-14;z<=14;z++){level.getChunkAt(origin.offset(x,0,z));level.setBlock(origin.offset(x,-1,z),Blocks.SMOOTH_STONE.defaultBlockState(),3);}player().teleportTo(level,8,101,0,Set.of(),90,0);player().getAbilities().flying=true;player().onUpdateAbilities();});next();}
            case 1 -> {work=mc.getSingleplayerServer().submit(()->EitanAssembly.create(level,new BlockPos(0,100,0),player().getUUID())).thenCompose(f->f).thenAccept(body->{var box=body.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof EitanController c)serverEitan=c;need(serverEitan!=null,"Relocated controller missing");need(EitanSeatEntity.mount(serverEitan,0,player()),"Actual driver mount rejected");});next();}
            case 2 -> {if(ticks<100||EitanClient.vehicle()==null)return;need(mc.player.getVehicle() instanceof EitanSeatEntity,"Not a real passenger");role("eitan_driver");ackBefore=ClientPresence.worker().acknowledgements();roleSince=System.nanoTime();mc.setScreen(new EitanScreen(clientEitan(),-1));need(dashboard()!=null,"Dashboard mixin absent");bounds(mc.screen);shot("eitan-dashboard.png");next();}
            case 3 -> {if(ticks<20)return;dashboard().actions.get("view_left").onPress();need(((EitanScreen)mc.screen).monitorView()==0,"Left view action");dashboard().actions.get("view_panorama").onPress();engineBefore=clientEitan().engine;parkingBefore=clientEitan().parking();dashboard().actions.get("engine").onPress();dashboard().actions.get("parking").onPress();dashboard().actions.get("lights").onPress();next();}
            case 4 -> {if(ticks<30)return;need(clientEitan().engine!=engineBefore&&clientEitan().parking()!=parkingBefore,"Core engine/parking packet did not sync");report.addProperty("eitan_original_network_actions",true);dashboard().actions.get("ramp").onPress();dashboard().actions.get("door").onPress();dashboard().actions.get("roof").onPress();next();}
            case 5 -> {if(ticks<60)return;if(ticks==60){var c=clientEitan();need(c.target[0]>.5&&c.target[1]<.5,"Rear interlock not preserved: "+Arrays.toString(c.target));need(java.util.stream.IntStream.range(2,6).anyMatch(i->c.target[i]>.5),"Roof action rejected for every empty hatch");report.addProperty("original_rear_interlock_preserved",true);dashboard().actions.get("ramp").onPress();return;}if(ticks<140)return;if(ticks==140){need(clientEitan().progress[0]<.01,"Ramp did not close");dashboard().actions.get("door").onPress();return;}if(ticks<180)return;need(clientEitan().target[1]>.5,"Door packet failed after ramp closed");need(EitanCameras.captures>0&&EitanCameras.failure.isEmpty(),"Existing live camera failed: "+EitanCameras.failure);report.addProperty("existing_live_camera_captures",EitanCameras.captures);shot("eitan-powered-dashboard.png");phase=50;ticks=0;}
            case 50 -> {if(ticks<20)return;dashboard().actions.get("access").onPress();phase=6;ticks=0;}
            case 6 -> {if(ticks<20)return;need(mc.screen instanceof VehicleAccessScreen,"Real access request did not open core dialog");bounds(mc.screen);shot("vehicle-access.png");phase=60;ticks=0;}
            case 60 -> {mc.setScreen(new EitanScreen(clientEitan(),-1));resized(1024,768,4);phase=7;ticks=0;}
            case 7 -> {if(ticks<15)return;need(mc.screen.width<420,"Narrow window resize missing");bounds(mc.screen);shot("eitan-narrow.png");report.addProperty("narrow_gui_width",mc.screen.width);phase=70;ticks=0;}
            case 70 -> {resized(1600,900,2);phase=8;ticks=0;}
            case 8 -> {if(ticks<15)return;var screen=(EitanScreen)mc.screen;screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_W,0,0);need(screen.forward()==1,"Dashboard lost held driving key handling");screen.keyReleased(org.lwjgl.glfw.GLFW.GLFW_KEY_W,0,0);need(screen.forward()==0,"Driving key stuck");report.addProperty("held_driving_keys_preserved",true);mc.screen.onClose();shot("eitan-hud.png");next();}
            case 9 -> {if(System.nanoTime()-roleSince<TimeUnit.SECONDS.toNanos(18))return;var accepted=ClientPresence.worker().acknowledgedActivity();need(accepted!=null&&accepted.get("details").getAsString().equals(Component.translatable("presence.erezcraft_ui.eitan_driver").getString()),"Minecraft driver activity not acknowledged");report.add("acknowledged_driver_activity",accepted);report.addProperty("native_discord_driver_ack",true);ClientUi.VEHICLE_UI.set(false);mc.setScreen(new EitanScreen(clientEitan(),-1));need(dashboard()==null,"Vanilla vehicle fallback missing");shot("eitan-core-fallback.png");ClientUi.VEHICLE_UI.set(true);mc.screen.onClose();submit(()->{player().stopRiding();need(EitanSeatEntity.mount(serverEitan,2,player()),"Actual crew seat mount rejected");});next();}
            case 10 -> {if(ticks<50)return;role("eitan_crew");report.addProperty("real_crew_presence",true);submit(()->{player().stopRiding();player().teleportTo(level,35,101,0,Set.of(),0,0);player().getAbilities().flying=true;player().onUpdateAbilities();for(int x=43;x<=67;x++)for(int z=-16;z<=16;z++){level.getChunkAt(new BlockPos(x,100,z));level.setBlock(new BlockPos(x,99,z),Blocks.SMOOTH_STONE.defaultBlockState(),3);}});next();}
            case 11 -> {work=mc.getSingleplayerServer().submit(()->SkatAssembly.create(level,new BlockPos(55,100,0),o->{if(level.getBlockEntity(o.offset(0,4,-6)) instanceof SkatHelmEntity h){h.security.claim(player().getUUID());}for(int side:new int[]{-3,3})if(level.getBlockEntity(o.offset(side,6,9)) instanceof SkatEngineEntity e)e.addFuel(new ItemStack(Items.COAL,8),true,8);})).thenCompose(f->f).thenAccept(body->{var box=body.getPlot().getBoundingBox();for(int x=box.minX();x<=box.maxX();x++)for(int y=box.minY();y<=box.maxY();y++)for(int z=box.minZ();z<=box.maxZ();z++)if(level.getBlockEntity(new BlockPos(x,y,z)) instanceof SkatHelmEntity h)serverHelm=h;need(serverHelm!=null,"Actual Skat helm missing");need(SkatSeatEntity.mount(level,serverHelm.origin().offset(-2,4,-5),player()),"Actual Skat pilot seat rejected");serverHelm.interact(player());});next();}
            case 12 -> {if(ticks<100||VehicleTelemetry.skat()==null)return;role("skat_driver");report.addProperty("real_skat_presence",true);var state=VehicleTelemetry.skat();lightBefore=serverHelm.lighting();mc.setScreen(new SkatLightingScreen(state.helm(),lightBefore));need(((SkatLightingScreen)mc.screen).switchFor(2) instanceof VehicleTheme.StateButton,"Skat composed dashboard missing");bounds(mc.screen);shot("skat-dashboard.png");next();}
            case 13 -> {if(ticks<20)return;((SkatLightingScreen)mc.screen).switchFor(2).onPress();next();}
            case 14 -> {if(ticks<30)return;need((serverHelm.lighting()&2)!=(lightBefore&2),"Original Skat lighting packet failed");need(((SkatLightingScreen)mc.screen).lighting()==serverHelm.lighting(),"Skat lighting sync lost");report.addProperty("skat_original_network_action",true);resized(1024,768,4);next();}
            case 15 -> {if(ticks<15)return;bounds(mc.screen);shot("skat-narrow.png");phase=150;ticks=0;}
            case 150 -> {resized(1600,900,2);mc.screen.onClose();shot("skat-hud.png");phase=16;ticks=0;}
            case 16 -> {if(ticks<20)return;cargoAccess=SkatUsabilityData.ACCESS.stream().filter(a->a.kind().equals("cargo")).findFirst().orElseThrow().id();mc.setScreen(new SkatCargoPanelScreen(serverHelm.origin(),cargoAccess));bounds(mc.screen);need(mc.screen.children().size()==6,"Core cargo choices changed");shot("skat-cargo-selector.png");next();}
            case 17 -> {if(ticks<20)return;mc.screen.onClose();submit(()->{var cell=SkatData.CELLS.stream().filter(c->c.cargo()==0).findFirst().orElseThrow();var p=serverHelm.origin().offset(cell.pos());var cargo=(SkatCargoEntity)level.getBlockEntity(p);var world=dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getPlot(new net.minecraft.world.level.ChunkPos(p)).getSubLevel().logicalPose().transformPosition(new org.joml.Vector3d(p.getX()+.5,p.getY()+1,p.getZ()+.5));player().stopRiding();player().teleportTo(level,world.x,world.y,world.z,Set.of(),0,0);player().getAbilities().flying=true;player().onUpdateAbilities();player().openMenu(cargo,p);});phase=20;ticks=0;}
            case 20 -> {if(ticks<25)return;need(mc.screen instanceof SkatCargoScreen,"Actual cargo menu missing: "+mc.screen);need(mc.player.containerMenu.slots.size()==90,"Core cargo slots changed");shot("skat-fuel-inventory.png");report.addProperty("real_cargo_inventory_90_slots",true);phase=21;ticks=0;}
            case 21 -> {if(ticks<20)return;mc.player.closeContainer();ClientUi.DISCORD_PRESENCE.set(false);phase=18;ticks=0;}
            case 18 -> {if(ticks<35)return;need(ClientPresence.worker().status().equals("disabled"),"Presence off did not clear/close");report.addProperty("native_presence_disabled",true);ClientUi.DISCORD_PRESENCE.set(true);ClientUi.DISCORD_DETAILS.set(false);next();}
            case 19 -> {if(ticks<35)return;need(ClientPresence.worker().status().equals("active"),"Basic presence reconnect failed");report.addProperty("native_basic_presence_reconnect",true);ClientUi.DISCORD_DETAILS.set(true);report.addProperty("real_eitan_and_skat_sable_bodies",true);report.addProperty("not_survival_or_capacity_test",true);finish(true,"");}
            default -> throw new IllegalStateException("Unknown phase "+phase);
        }
    }catch(Throwable failure){failure.printStackTrace();finish(false,failure.toString());}}
}
