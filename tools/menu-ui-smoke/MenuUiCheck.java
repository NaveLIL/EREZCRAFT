package pro.erez.check;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.nbt.*;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.client.event.*;
import pro.erez.clientui.*;

/** Only title/resource screens and synthetic server-list files in a fresh owned profile. */
@Mod("erez_menu_check")
@EventBusSubscriber(modid="erez_menu_check",value=Dist.CLIENT)
public final class MenuUiCheck {
    private static final JsonObject report=new JsonObject();
    private static final JsonArray shots=new JsonArray();
    private static boolean started,finished,coldShot,reloadShot;
    private static volatile boolean captured=true;
    private static long deadline;private static int stage,ticks,reloadFrames;
    private static CompletableFuture<?> reload;private static String pendingShot;private static int shotDelay;
    private static final AtomicInteger failures=new AtomicInteger();
    private static ErezTitleScreen menu;

    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){
        var mc=Minecraft.getInstance();
        if(!coldShot&&mc.getOverlay() instanceof LoadingOverlay&&BrandAssets.loadingFrames>5){coldShot=true;shot(mc,"cold-loading.png");}
        if(started&&stage==9&&!reloadShot&&mc.getOverlay() instanceof LoadingOverlay&&BrandAssets.loadingFrames>reloadFrames+40){reloadShot=true;shot(mc,"resource-reload.png");}
        if(pendingShot!=null&&--shotDelay<=0){String name=pendingShot;pendingShot=null;Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),m->captured=true);}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        if(finished)return;var mc=Minecraft.getInstance();
        try{
            if(!started){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
                require(mc.gameDirectory.getCanonicalPath().replace('\\','/').contains("/.verification/menu-native-"),"Owned profile guard");
                require(Files.isRegularFile(mc.gameDirectory.toPath().resolve("menu-fixture.json")),"Fixture missing");
                require(mc.screen instanceof ErezTitleScreen,"Branded title missing");
                require(ModList.get().isLoaded("distanthorizons")&&ModList.get().isLoaded("cpm"),"Incomplete full pack");
                report.addProperty("distant_horizons_loaded",true);report.addProperty("mods",ModList.get().getMods().size());
                report.addProperty("client_ui_version",ModList.get().getModContainerById(ClientUi.ID).orElseThrow().getModInfo().getVersion().toString());
                report.addProperty("pid",ProcessHandle.current().pid());report.addProperty("owner_profile_used",false);
                mc.options.pauseOnLostFocus=false;mc.getWindow().setWindowed(1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();
                serverLists(mc);deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);started=true;menu=(ErezTitleScreen)mc.screen;return;
            }
            require(System.nanoTime()<deadline,"Timeout stage "+stage);require(mc.level==null,"No world may be opened");
            require(!BrandAssets.failed,"Brand asset failed: "+BrandAssets.failure);
            if(!captured)return;
            if(stage==9){
                if(!reload.isDone()||mc.getOverlay()!=null)return;reload.join();require(reloadShot,"Actual resource reload was not captured");
                require(mc.screen instanceof ErezTitleScreen,"Reload lost branded menu");report.addProperty("real_resource_reload",true);stage++;ticks=0;return;
            }
            if(stage==3&&mc.screen instanceof GenericMessageScreen)return;
            if(mc.getOverlay()!=null)return;if(++ticks<20)return;ticks=0;
            switch(stage++){
                case 0 -> {bounds(menu);require(!menu.actions.get("server").active&&!menu.actions.get("multiplayer").active,"Offline restrictions bypassed");report.addProperty("offline_multiplayer_guard",true);var focused=new HashSet<String>();for(int i=0;i<20;i++){menu.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB,0,0);if(menu.getFocused() instanceof BrandButton b)focused.add(b.action);}require(focused.containsAll(List.of("singleplayer","options","mods","language","accessibility","quit")),"Keyboard focus traversal");report.addProperty("keyboard_focus_traversal",true);shot(mc,"menu.png");}
                case 1 -> {menu.actions.get("options").onPress();require(mc.screen instanceof OptionsScreen,"Options action");shot(mc,"options.png");}
                case 2 -> {mc.screen.onClose();require(mc.screen==menu,"Options Back");menu.actions.get("singleplayer").onPress();require(mc.screen instanceof SelectWorldScreen||mc.screen instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen||mc.screen instanceof GenericMessageScreen,"World selection action: "+mc.screen.getClass());report.addProperty("singleplayer_initial_screen",mc.screen.getClass().getSimpleName());}
                case 3 -> {require(mc.screen instanceof SelectWorldScreen||mc.screen instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen,"World selection settled: "+mc.screen.getClass());mc.screen.onClose();require(mc.screen instanceof ErezTitleScreen,"World selection Back");menu=(ErezTitleScreen)mc.screen;menu.actions.get("language").onPress();require(mc.screen instanceof LanguageSelectScreen,"Language action");mc.screen.onClose();}
                case 4 -> {require(mc.screen==menu,"Language Back");menu.actions.get("accessibility").onPress();require(mc.screen instanceof AccessibilityOptionsScreen,"Accessibility action");mc.screen.onClose();}
                case 5 -> {menu.actions.get("mods").onPress();require(mc.screen instanceof net.neoforged.neoforge.client.gui.ModListScreen,"Mods action");shot(mc,"mods.png");}
                case 6 -> {mc.screen.onClose();require(mc.screen==menu,"Mods Back");org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1024,768);mc.options.guiScale().set(4);mc.resizeDisplay();shot(mc,"menu-small.png");}
                case 7 -> {bounds(menu);require(menu.width<420&&mc.getWindow().getWidth()==1024,"Narrow native window did not resize");report.addProperty("narrow_gui_width",menu.width);report.addProperty("narrow_framebuffer_width",mc.getWindow().getWidth());org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1600,900);mc.options.guiScale().set(2);mc.resizeDisplay();ClientUi.BRANDED_MENU.set(false);mc.setScreen(new TitleScreen(false));require(mc.screen.getClass()==TitleScreen.class,"Vanilla fallback");shot(mc,"vanilla-menu.png");}
                case 8 -> {ClientUi.BRANDED_MENU.set(true);mc.setScreen(new TitleScreen(false));menu=(ErezTitleScreen)mc.screen;reloadFrames=BrandAssets.loadingFrames;reload=mc.reloadResourcePacks();}
                case 10 -> {ReloadInstance error=new ReloadInstance(){public CompletableFuture<?> done(){return CompletableFuture.completedFuture(null);}public float getActualProgress(){return 1;}public boolean isDone(){return true;}public void checkExceptions(){throw new IllegalStateException("owned-error-fixture");}};mc.setOverlay(new LoadingOverlay(mc,error,result->{require(result.isPresent()&&result.get().getMessage().equals("owned-error-fixture"),"Reload error swallowed");failures.incrementAndGet();},false));}
                case 11 -> {require(failures.get()==1,"Reload callback count");report.addProperty("reload_error_delivered_once",true);ClientUi.BRANDED_LOADING.set(false);reloadFrames=BrandAssets.loadingFrames;ReloadInstance done=new ReloadInstance(){public CompletableFuture<?> done(){return CompletableFuture.completedFuture(null);}public float getActualProgress(){return 1;}public boolean isDone(){return true;}public void checkExceptions(){}};mc.setOverlay(new LoadingOverlay(mc,done,result->{require(result.isEmpty(),"Fallback error");},false));}
                case 12 -> {require(BrandAssets.loadingFrames==reloadFrames,"Loading fallback ignored");report.addProperty("loading_vanilla_fallback",true);ClientUi.BRANDED_LOADING.set(true);require(!BrandAssets.version.equals("EREZCRAFT"),"Build marker missing");report.addProperty("displayed_build",BrandAssets.version);shot(mc,"menu-final.png");}
                case 13 -> {report.addProperty("passed",true);report.addProperty("cold_branded_frames",BrandAssets.loadingFrames);report.addProperty("cold_loading_captured",coldShot);report.addProperty("no_world_opened",true);report.addProperty("screen_navigation",true);report.addProperty("small_layout_bounds",true);report.add("screenshots",shots);write(mc);finished=true;menu.setFocused(menu.actions.get("quit"));require(menu.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0),"Keyboard quit activation");}
                default -> throw new IllegalStateException("Unexpected stage "+(stage-1));
            }
        }catch(Throwable t){report.addProperty("passed",false);report.addProperty("stage",stage);report.addProperty("error",t.toString());t.printStackTrace();write(mc);finished=true;mc.stop();}
    }
    private static void bounds(ErezTitleScreen s){
        var buttons=new ArrayList<>(s.actions.values());
        for(var b:buttons){require(b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=s.width&&b.getY()+b.getHeight()<=s.height,"Offscreen button "+b.action);}
        for(int i=0;i<buttons.size();i++)for(int j=i+1;j<buttons.size();j++){var a=buttons.get(i);var b=buttons.get(j);require(a.getX()+a.getWidth()<=b.getX()||b.getX()+b.getWidth()<=a.getX()||a.getY()+a.getHeight()<=b.getY()||b.getY()+b.getHeight()<=a.getY(),"Overlapping buttons");}
    }
    private static void serverLists(Minecraft mc)throws Exception{
        Path root=mc.gameDirectory.toPath().resolve("nbt-fixtures");Files.createDirectory(root);
        Path missing=root.resolve("missing");Files.createDirectory(missing);require(OfficialServer.ensure(missing),"Create favorite");require(!OfficialServer.ensure(missing),"Idempotent favorite");
        OfficialServer.ensure(mc.gameDirectory.toPath());var list=new ServerList(mc);list.load();require(list.size()==1&&OfficialServer.matches(list.get(0).ip),"Official favorite not visible to vanilla");
        Path hidden=root.resolve("hidden");Files.createDirectory(hidden);var tag=new CompoundTag();tag.putString("unknown-root","preserve");var rows=new ListTag();var other=new CompoundTag();other.putString("ip","friends.example:25566");other.putString("name","Friend");other.putBoolean("hidden",false);other.putByteArray("icon",new byte[]{1,2,3});rows.add(other);var own=new CompoundTag();own.putString("ip","MC.EREZCRAFT.COM");own.putString("name","My custom name");own.putBoolean("hidden",true);own.putString("extra","preserve");rows.add(own);tag.put("servers",rows);NbtIo.write(tag,hidden.resolve("servers.dat"));
        require(OfficialServer.ensure(hidden),"Unhide Quick Play");var after=NbtIo.read(hidden.resolve("servers.dat"));require(after.getString("unknown-root").equals("preserve")&&after.getList("servers",10).getCompound(0).equals(other)&&after.getList("servers",10).getCompound(1).getString("name").equals("My custom name")&&!after.getList("servers",10).getCompound(1).getBoolean("hidden"),"NBT fields/order preserved");byte[] before=Files.readAllBytes(hidden.resolve("servers.dat"));require(!OfficialServer.ensure(hidden)&&Arrays.equals(before,Files.readAllBytes(hidden.resolve("servers.dat"))),"Existing visible unchanged");
        Path corrupt=root.resolve("corrupt");Files.createDirectory(corrupt);byte[] bad={1,2,3,4,5};Files.write(corrupt.resolve("servers.dat"),bad);try{OfficialServer.ensure(corrupt);throw new AssertionError("Corrupt NBT accepted");}catch(java.io.IOException expected){}require(Arrays.equals(bad,Files.readAllBytes(corrupt.resolve("servers.dat"))),"Corrupt file changed");
        Path type=root.resolve("wrong-type");Files.createDirectory(type);var wrong=new CompoundTag();var strings=new ListTag();strings.add(StringTag.valueOf("not a server"));wrong.put("servers",strings);NbtIo.write(wrong,type.resolve("servers.dat"));byte[] original=Files.readAllBytes(type.resolve("servers.dat"));try{OfficialServer.ensure(type);throw new AssertionError("Wrong NBT type accepted");}catch(java.io.IOException expected){}require(Arrays.equals(original,Files.readAllBytes(type.resolve("servers.dat"))),"Wrong-type file changed");
        try(var paths=Files.walk(root)){require(paths.noneMatch(p->p.getFileName().toString().endsWith("_old")||p.getFileName().toString().endsWith(".pending")),"Left backup/temp files");}
        report.addProperty("official_server_visible",true);report.addProperty("server_list_preservation_and_idempotence",true);report.addProperty("corrupt_server_lists_preserved",true);
    }
    private static void shot(Minecraft mc,String name){captured=false;pendingShot=name;shotDelay=3;shots.add(name);System.out.println("MENU_NATIVE_FRAME "+name);}
    private static void write(Minecraft mc){try{Files.writeString(mc.gameDirectory.toPath().resolve("menu-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new IllegalStateException(e);}}
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
