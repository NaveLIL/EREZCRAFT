package pro.erez.comfortcheck;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import earth.terrarium.heracles.Heracles;
import earth.terrarium.heracles.client.HeraclesClient;
import earth.terrarium.heracles.client.handlers.*;
import earth.terrarium.heracles.common.network.NetworkHandler;
import earth.terrarium.heracles.common.network.packets.quests.OpenQuestPacket;
import earth.terrarium.heracles.common.network.packets.tasks.CheckTaskPacket;
import com.illusivesoulworks.polymorph.api.client.PolymorphWidgets;
import com.misterpemodder.shulkerboxtooltip.ShulkerBoxTooltip;
import com.misterpemodder.shulkerboxtooltip.api.PreviewContext;
import com.misterpemodder.shulkerboxtooltip.api.provider.PreviewProviderRegistry;
import dzwdz.chat_heads.ChatHeads;
@EventBusSubscriber(modid="erez_comfort_check",value=Dist.CLIENT)
public final class NativeCheck {
 static int stage,ticks;static boolean started,done,previousAlwaysOn,cold;static long deadline;
 static final JsonArray cases=new JsonArray(),screenshots=new JsonArray();static final JsonObject report=new JsonObject();
 static Minecraft mc(){return Minecraft.getInstance();}
 static void need(boolean ok,String name){var v=new JsonObject();v.addProperty("case",name);v.addProperty("passed",ok);cases.add(v);if(!ok)throw new IllegalStateException(name);}
 static void capture(String name){Screenshot.grab(mc().gameDirectory,name+".png",mc().getMainRenderTarget(),ignored->{});screenshots.add(name);}
 static void save()throws Exception{report.add("cases",cases);report.add("screenshots",screenshots);Files.writeString(mc().gameDirectory.toPath().resolve("comfort53-validation.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}
 static void next(){stage++;ticks=0;}
 static void config(String id){var container=ModList.get().getModContainerById(id).orElseThrow();mc().setScreen(container.getCustomExtension(IConfigScreenFactory.class).orElseThrow().createScreen(container,null));}
 static void shaders(boolean on)throws Exception{var iris=Class.forName("net.irisshaders.iris.Iris");var cfg=iris.getMethod("getIrisConfig").invoke(null);cfg.getClass().getMethod("setShadersEnabled",boolean.class).invoke(cfg,on);cfg.getClass().getMethod("save").invoke(cfg);iris.getMethod("reload").invoke(null);var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");need((boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null))==on,"Actual shader state "+on);}
 static class HoverInventory extends InventoryScreen {
  HoverInventory(){super(mc().player);}
  @Override public void render(GuiGraphics g,int x,int y,float p){var slot=menu.getSlot(36);super.render(g,leftPos+slot.x+2,topPos+slot.y+2,p);}
 }
 @SubscribeEvent public static void tick(ClientTickEvent.Post event){if(done)return;try{var mc=mc();
  if(!started){
   if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
   need(Files.exists(mc.gameDirectory.toPath().resolve(".owned-comfort53")),"Owned private TCP profile");need(Files.readString(mc.gameDirectory.toPath().resolve(".comfort-address")).trim().equals("127.0.0.1:26753"),"Fixed loopback tunnel only");
   need(Heracles.getRegistryAccess()!=null,"Heracles client registry initialized before any server");
   need(HeraclesClient.OPEN_QUESTS.getKey().getValue()==org.lwjgl.glfw.GLFW.GLFW_KEY_F10,"Quest default key F10");
   need(Arrays.stream(mc.options.keyMappings).filter(k->k!=HeraclesClient.OPEN_QUESTS&&k.getKey().equals(HeraclesClient.OPEN_QUESTS.getKey())).findAny().isEmpty(),"F10 does not collide with another installed action");
   need(I18n.get("item.heracles.quest_book").equals("Книга заданий"),"Russian Heracles loaded");need(I18n.get("text.autoconfig.chat_heads.option.drawShadow").equals("Рисовать тень"),"Chat Heads translation overlay");
   try(var reader=new java.io.InputStreamReader(NativeCheck.class.getResourceAsStream("/comfort-expected-ru.json"),java.nio.charset.StandardCharsets.UTF_8)){
    var expected=JsonParser.parseReader(reader).getAsJsonObject();
    for(var entry:expected.entrySet()){
     String text=entry.getValue().getAsString();int count=(int)java.util.regex.Pattern.compile("%[0-9$]*[sd]").matcher(text).results().count();Object[] args=new Object[count];Arrays.fill(args,7);
     if(!I18n.get(entry.getKey(),args).equals(String.format(text,args)))throw new IllegalStateException("Translation mismatch: "+entry.getKey());
    }
    need(expected.size()==431,"All 431 upstream language keys rendered in Russian");
   }
   cold=Files.exists(mc.gameDirectory.toPath().resolve(".cold-check"));report.addProperty("cold",cold);DisplayConfig.showTutorial=false;started=true;deadline=System.nanoTime()+1_000_000_000L*700;
   org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);
   ConnectScreen.startConnecting(mc.screen,mc,ServerAddress.parseString("127.0.0.1:26753"),new ServerData("Owned comfort acceptance","127.0.0.1:26753",ServerData.Type.OTHER),false,null);return;
  }
  if(System.nanoTime()>deadline)throw new IllegalStateException("TCP stage "+stage+" / "+(mc.screen==null?null:mc.screen.getClass().getName()));
  if(mc.screen instanceof DisconnectedScreen)throw new IllegalStateException("Dedicated disconnect: "+mc.screen.getNarrationMessage().getString());
  if(mc.getOverlay()!=null||mc.player==null||mc.level==null||++ticks<45)return;
  mc.mouseHandler.releaseMouse();
  switch(stage){
   case 0->{report.addProperty("received_quests",ClientQuests.entries().size());report.addProperty("received_groups",ClientQuests.groups().size());if(ClientQuests.entries().size()!=14||ClientQuests.groups().size()!=3)return;need(mc.getSingleplayerServer()==null&&!mc.getConnection().getConnection().isMemoryConnection(),"Actual dedicated TCP connection");need(mc.player.connection.getConnectionType().toString().contains("NEOFORGE"),"NeoForge network handshake");need(ClientQuests.entries().size()==14,"Fourteen quests decoded over TCP");need(ClientQuests.groups().size()==3,"Three Russian chapters decoded");need(ClientQuests.getQuest("erez_welcome").orElseThrow().display().title().getString().equals("Добро пожаловать в Междуморье"),"Russian quest title survives codec and TCP");need(I18n.get("gui.erezcraft_ui.heracles.groups").equals("Главы"),"Hardcoded UI label translation present");mc.setScreen(new earth.terrarium.heracles.client.screens.QuestTutorialScreen());next();}
   case 1->{capture(cold?"cold-tutorial":"russian-tutorial");DisplayConfig.showTutorial=false;HeraclesClient.lastGroup="Начало в EREZCRAFT";KeyMapping.click(HeraclesClient.OPEN_QUESTS.getKey());next();}
   case 2->{need(mc.screen!=null&&mc.screen.getClass().getName().contains("heracles"),"Quest key opens server-backed menu");capture(cold?"cold-quests":"russian-quests");NetworkHandler.CHANNEL.sendToServer(new OpenQuestPacket("Начало в EREZCRAFT","erez_welcome"));next();}
   case 3->{if(ClientQuests.getProgress("erez_welcome")==null)return;if(cold)need(ClientQuests.getProgress("erez_welcome").isComplete(),"Cold quest progress synchronized after opening quest");capture("russian-quest-details" );NetworkHandler.CHANNEL.sendToServer(new CheckTaskPacket("erez_welcome","read"));next();}
   case 4->{need(ClientQuests.getProgress("erez_welcome").isComplete(),"Checkbox acknowledged by dedicated server");capture("quest-completed");mc.player.closeContainer();mc.player.connection.sendCommand("qoltest craft");next();}
   case 5->{if(!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen))return;var widget=PolymorphWidgets.getInstance().getCurrentWidget();need(widget!=null,"Polymorph crafting widget available");need(widget.getSelectionWidget().getOutputWidgets().size()==2,"Both conflicting recipes offered");widget.getSelectionWidget().setActive(true);next();}
   case 6->{capture("polymorph-choices");PolymorphWidgets.getInstance().getCurrentWidget().selectRecipe(ResourceLocation.parse("erez_qol_test:craft_b"));next();}
   case 7->{need(mc.player.containerMenu.getSlot(0).getItem().is(Items.COAL),"Alternative crafting output synchronized");capture("polymorph-selected");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,0,0,ClickType.QUICK_MOVE,mc.player);next();}
   case 8->{need(mc.player.getInventory().countItem(Items.COAL)==1,"Crafted selected item once");mc.player.closeContainer();var box=mc.player.getInventory().getItem(0);var provider=PreviewProviderRegistry.getInstance().get(box);var context=PreviewContext.builder(box).withOwner(mc.player).withRegistryLookup(mc.level.registryAccess()).build();need(provider!=null&&provider.getInventory(context).stream().filter(s->s.is(Items.DIAMOND)).mapToInt(s->s.getCount()).sum()==7,"Shulker preview reads seven original diamonds");previousAlwaysOn=ShulkerBoxTooltip.config.preview.alwaysOn;ShulkerBoxTooltip.config.preview.alwaysOn=true;mc.setScreen(new HoverInventory());next();}
   case 9->{capture("shulker-preview");ShulkerBoxTooltip.config.preview.alwaysOn=previousAlwaysOn;mc.setScreen(null);var message=Component.translatable("chat.type.text",mc.player.getDisplayName(),Component.literal("Привет из EREZCRAFT!"));var info=mc.getConnection().getPlayerInfo(mc.player.getUUID());need(info!=null,"Real online player info for chat head");ChatHeads.handleAddedMessage(message,ChatType.bind(ChatType.CHAT,mc.level.registryAccess(),mc.player.getDisplayName()),info);mc.gui.getChat().addMessage(message);mc.setScreen(new ChatScreen(""));next();}
   case 10->{var field=net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");field.setAccessible(true);var list=(List<?>)field.get(mc.gui.getChat());var data=ChatHeads.getHeadData((GuiMessage)list.getFirst());need(data!=null&&data.playerInfo()!=null&&data.playerInfo().getProfile().getId().equals(mc.player.getUUID()),"Chat head matches sender UUID");capture("chat-heads");config("shulkerboxtooltip");next();}
   case 11->{capture("shulker-russian-settings");config("chat_heads");next();}
   case 12->{capture("chat-heads-russian-settings");mc.setScreen(null);shaders(true);HeraclesClient.openQuestScreen();next();}
   case 13->{capture("quests-shaders");mc.reloadResourcePacks();next();}
   case 14->{need(mc.getConnection().getConnection().isConnected(),"Dedicated connection survived resource reload");capture("quests-reload");HeraclesClient.openQuestScreen();next();}
   case 15->{need(mc.screen!=null&&mc.screen.getClass().getName().contains("heracles"),"Quest network still works after reload");mc.player.closeContainer();mc.player.connection.sendCommand("qoltest done");stage=18;ticks=0;}
   case 18->{report.addProperty("passed",true);report.addProperty("dedicated_tcp",true);report.addProperty("dh_loaded",ModList.get().isLoaded("distanthorizons"));save();done=true;mc.stop();}
  }
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());try{save();}catch(Exception ignored){}done=true;mc().stop();}}
}
