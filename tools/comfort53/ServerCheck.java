package pro.erez.comfortcheck;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import earth.terrarium.heracles.common.handlers.quests.QuestHandler;
import earth.terrarium.heracles.common.handlers.progress.QuestProgressHandler;
import xaero.pac.common.server.api.OpenPACServerAPI;
@Mod("erez_comfort_check")
@EventBusSubscriber(modid="erez_comfort_check")
public final class ServerCheck {
 static boolean validated,done;static int ticks,stopAt;static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
 static final UUID OTHER=UUID.fromString("52345678-1234-4234-9234-1234567890ab");
 static void need(boolean ok,String name){var row=new JsonObject();row.addProperty("case",name);row.addProperty("passed",ok);cases.add(row);if(!ok)throw new IllegalStateException(name);}
 static void save(){try{report.add("cases",cases);Files.writeString(Path.of("comfort-server.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static void fail(Throwable t,MinecraftServer s){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;stopAt=ticks+1;}
 @SubscribeEvent public static void tick(ServerTickEvent.Post e){ticks++;try{
  if(!validated&&ticks>40){
   need(Files.isRegularFile(Path.of(".owned-comfort53")),"Owned disposable server");
   need(!QuestHandler.failedToLoad,"Heracles quest loading succeeded");
   var files=Files.list(Path.of("config/heracles/quests")).filter(p->p.toString().endsWith(".json")).toList();need(files.size()==14,"Fourteen Russian starter quests");
   for(var p:files){String id=p.getFileName().toString().replace(".json","");var q=QuestHandler.get(id);need(q!=null&&q.tasks().size()==1&&q.settings().individualProgress()&&!q.settings().repeatable()&&q.rewards().isEmpty(),"Valid individual quest without repeatable rewards: "+id);}
   report.addProperty("cold",Files.exists(Path.of(".comfort-warm")));validated=true;save();
  }
  if(done&&ticks>=stopAt){e.getServer().saveEverything(false,true,true);e.getServer().halt(false);}
  if(ticks>30000&&!done)fail(new IllegalStateException("Owned fixture deadline"),e.getServer());
 }catch(Throwable t){fail(t,e.getServer());}}
 @SubscribeEvent public static void join(PlayerEvent.PlayerLoggedInEvent e){if(!(e.getEntity() instanceof ServerPlayer p)||!p.getGameProfile().getName().equals("SocialProbe"))return;try{
  need(validated,"Dedicated fixtures initialized before login");need(!p.hasPermissions(2),"Quest reader is not an operator");
  var l=p.serverLevel();l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);l.setDayTime(6000);
  for(int x=-3;x<=5;x++)for(int z=-4;z<=3;z++)l.setBlock(new BlockPos(x,64,z),Blocks.SMOOTH_STONE.defaultBlockState(),2);
  l.setBlockAndUpdate(new BlockPos(0,65,0),Blocks.CRAFTING_TABLE.defaultBlockState());p.teleportTo(l,0.5,65,-2,Set.of(),0,0);p.setGameMode(GameType.SURVIVAL);p.getInventory().clearContent();
  var shulker=new ItemStack(Items.PURPLE_SHULKER_BOX);shulker.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND,7),new ItemStack(Items.BREAD,3))));p.getInventory().setItem(0,shulker);p.inventoryMenu.broadcastChanges();
  var api=OpenPACServerAPI.get(p.server);var claim=api.getServerClaimsManager().claim(l.dimension().location(),OTHER,0,4,4,false);
  need(claim!=null,"Test foreign claim registered");need(!api.getChunkProtection().hasChunkAccess(p.getUUID(),l.dimension().location(),4,4),"Quest reader has no foreign claim access");need(api.getChunkProtection().hasChunkAccess(OTHER,l.dimension().location(),4,4),"Claim owner retains access");
  var event=new BlockEvent.BreakEvent(l,new BlockPos(65,64,65),Blocks.STONE.defaultBlockState(),p);NeoForge.EVENT_BUS.post(event);need(event.isCanceled(),"Foreign block break remains denied");
  api.getServerClaimsManager().unclaim(l.dimension().location(),4,4);
  if(Files.exists(Path.of(".comfort-warm")))need(QuestProgressHandler.getProgress(p.server,p.getUUID()).isComplete("erez_welcome"),"Quest progress survived dedicated restart");
  save();
 }catch(Throwable t){fail(t,p.server);}}
 @SubscribeEvent public static void commands(RegisterCommandsEvent e){e.getDispatcher().register(Commands.literal("qoltest").requires(s->s.getEntity() instanceof ServerPlayer p&&p.getGameProfile().getName().equals("SocialProbe")&&Files.exists(Path.of(".owned-comfort53")))
  .then(Commands.literal("craft").executes(c->{var p=c.getSource().getPlayerOrException();p.openMenu(new SimpleMenuProvider((id,inventory,player)->new CraftingMenu(id,inventory,ContainerLevelAccess.create(p.level(),new BlockPos(0,65,0))),net.minecraft.network.chat.Component.literal("Проверка выбора рецепта")));p.containerMenu.getSlot(1).set(new ItemStack(Items.ECHO_SHARD));p.containerMenu.getSlot(2).set(new ItemStack(Items.POISONOUS_POTATO));p.containerMenu.slotsChanged(p.containerMenu.getSlot(1).container);p.containerMenu.broadcastChanges();return 1;}))
  .then(Commands.literal("done").executes(c->{var p=c.getSource().getPlayerOrException();try{
   need(QuestProgressHandler.getProgress(p.server,p.getUUID()).isComplete("erez_welcome"),"Real checkbox packet completed welcome quest");
   need(!QuestProgressHandler.getProgress(p.server,OTHER).isComplete("erez_welcome"),"Other player's progress remains separate");
   need(p.getInventory().countItem(Items.COAL)==1,"Selected alternative was crafted once over TCP");
   need(p.getInventory().countItem(Items.ECHO_SHARD)==0&&p.getInventory().countItem(Items.POISONOUS_POTATO)==0,"Crafting consumed each ingredient once");
   Files.writeString(Path.of(".comfort-warm"),"Successful owned network run\n");report.addProperty("passed",true);save();done=true;stopAt=ticks+80;
  }catch(Throwable t){fail(t,p.server);}return 1;})));
 }
}
