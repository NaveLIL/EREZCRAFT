package pro.erez.launcher.ocean;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import pro.erez.interstice.vehicle.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

final class ColdFleetState {
 static BlockEntity find(ServerLevel level,String id){for(var b:SubLevelContainer.getContainer(level).getAllSubLevels()){if(!b.getUniqueId().toString().equals(id))continue;var a=b.getPlot().getBoundingBox();for(int x=a.minX();x<=a.maxX();x++)for(int y=a.minY();y<=a.maxY();y++)for(int z=a.minZ();z<=a.maxZ();z++){var c=level.getBlockEntity(new BlockPos(x,y,z));if(c instanceof HummerController||c instanceof Rd01Controller)return c;}}return null;}
 static CompoundTag stable(BlockEntity c){var all=c.saveWithoutMetadata(c.getLevel().registryAccess());var result=new CompoundTag();for(String k:List.of("Fuel","Engine","Lights","Parking","VehicleAccess","Inventory","HummerSchema","Rd01Schema"))if(all.contains(k))result.put(k,all.get(k).copy());for(int i=0;i<(c instanceof HummerController?6:5);i++)for(String p:List.of("Motion","Target")){var k=p+i;result.put(k,all.get(k).copy());}return result;}
 static void write(ServerLevel level,List<ServerSubLevel> bodies,Path path)throws Exception{var rows=new JsonArray();for(var b:bodies){var c=find(level,b.getUniqueId().toString());if(c==null)throw new IllegalStateException("Missing warm controller "+b.getUniqueId());var v=c instanceof HummerController h?h.world(0,0,0):((Rd01Controller)c).world(0,0,0);var r=new JsonObject();r.addProperty("body",b.getUniqueId().toString());r.addProperty("type",c instanceof HummerController?"hummer":"rd01");r.addProperty("x",v.x);r.addProperty("y",v.y);r.addProperty("z",v.z);r.addProperty("state",stable(c).toString());rows.add(r);}Files.writeString(path,new GsonBuilder().setPrettyPrinting().create().toJson(rows));level.getServer().saveEverything(false,true,true);}
 static void loadChunks(ServerLevel level,JsonArray rows){for(var r:rows){var v=r.getAsJsonObject();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){var p=new net.minecraft.world.level.ChunkPos(Math.floorDiv((int)Math.floor(v.get("x").getAsDouble()),16)+x,Math.floorDiv((int)Math.floor(v.get("z").getAsDouble()),16)+z);level.getChunk(p.x,p.z);SubLevelContainer.getContainer(level).getHoldingChunkMap().updateChunkStatus(p,true);}}}
 static void verify(ServerLevel level,JsonArray rows)throws Exception{if(rows.size()!=4)throw new IllegalStateException("Expected Hummer plus three RD01");for(var r:rows){var v=r.getAsJsonObject();var c=find(level,v.get("body").getAsString());if(c==null)throw new IllegalStateException("Cold body not loaded "+v);var expected=TagParser.parseTag(v.get("state").getAsString());if(!expected.equals(stable(c)))throw new IllegalStateException("Cold state mismatch "+v.get("type")+": "+stable(c)+" expected "+expected);if(c instanceof HummerController h){for(int i=0;i<4;i++)if(h.wheel(i)==null)throw new IllegalStateException("H01 wheel missing");}else {var d=(Rd01Controller)c;for(int i=0;i<6;i++)if(d.wheel(i)==null)throw new IllegalStateException("RD01 wheel missing");}}}
}
