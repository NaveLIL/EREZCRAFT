package pro.erez.launcher.ocean;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
@Mod("erez_create_expansion_check")
@EventBusSubscriber(modid="erez_create_expansion_check")
public final class SmokeCheck {
 static int ticks;static boolean done,cold;static final JsonObject report=new JsonObject();static final Path FILE=Path.of("expansion-smoke.json");static final BlockPos CHEST=new BlockPos(0,110,0);
 static void need(boolean v,String why){if(!v)throw new IllegalStateException(why);}
 static void save(){try{Files.writeString(FILE,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var s=event.getServer();try{
  if(ticks++==0){need(Files.isRegularFile(Path.of(".owned-create-expansion")),"Own dedicated smoke marker");cold=Files.exists(FILE);report.addProperty("cold",cold);s.overworld().setChunkForced(0,0,true);}
  if(ticks==40){var versions=new JsonObject();for(String id:List.of("tfmg","createbigcannons","create_winery","brewery","farm_and_charm","architectury","ritchiesprojectilelib","foundation","create","sable","distanthorizons")){need(ModList.get().isLoaded(id),"Loaded "+id);versions.addProperty(id,ModList.get().getModContainerById(id).orElseThrow().getModInfo().getVersion().toString());}need(versions.get("foundation").getAsString().equals("1.0.7"),"JarJar highest compatible Foundation");report.add("versions",versions);
   var counts=new JsonObject();for(String ns:List.of("tfmg","createbigcannons","create_winery","brewery","farm_and_charm")){long count=s.getRecipeManager().getRecipes().stream().filter(r->r.id().getNamespace().equals(ns)).count();need(count>0,"Loaded recipes "+ns);counts.addProperty(ns,count);}need(s.getRecipeManager().getRecipes().stream().filter(r->r.id().toString().startsWith("interstice:industrial/")).count()==9,"Preserve I1 recipes");report.add("recipes",counts);
   var l=s.overworld();if(!cold){l.setBlockAndUpdate(CHEST,Blocks.CHEST.defaultBlockState());var c=(ChestBlockEntity)l.getBlockEntity(CHEST);int slot=0;for(String ns:List.of("tfmg","createbigcannons","create_winery","brewery","farm_and_charm")){var item=BuiltInRegistries.ITEM.stream().filter(i->BuiltInRegistries.ITEM.getKey(i).getNamespace().equals(ns)&&i!=Items.AIR).findFirst().orElseThrow();c.setItem(slot++,new ItemStack(item,7));}report.addProperty("inventory",c.saveWithoutMetadata(l.registryAccess()).getList("Items",10).toString());}
   else {var old=JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();need(old.get("passed").getAsBoolean()&&!old.get("cold").getAsBoolean(),"One accepted warm save");var c=(ChestBlockEntity)l.getBlockEntity(CHEST);need(c!=null&&c.saveWithoutMetadata(l.registryAccess()).getList("Items",10).toString().equals(old.get("inventory").getAsString()),"Cold new item persistence");report.addProperty("item_persistence",true);}
  }
  if(ticks<160)return;report.addProperty("passed",true);save();done=true;s.saveEverything(false,true,true);s.halt(false);
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;s.halt(false);}}
}
