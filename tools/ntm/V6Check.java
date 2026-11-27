package pro.erez.ntmprobe;

import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Compare actual fresh V6 FULL chunks in the base and candidate, without player worlds. */
@Mod("erez_ntm_v6")
@EventBusSubscriber(modid="erez_ntm_v6")
public final class V6Check {
    static final int[][] COORDS={{0,0},{1,0},{0,1},{-2,-2},{50,-70},{-70,50},{80,80},{-80,-80},{128,-128}};
    static final JsonObject report=new JsonObject();static final JsonArray chunks=new JsonArray();
    static final Map<BlockState,byte[]> cache=new IdentityHashMap<>();
    static int ticks,index;static boolean done;
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        if(done)return;
        try{
            if(++ticks<100)return;
            if(!Files.isRegularFile(Path.of(".owned-ntm-probe")))throw new IllegalStateException("Owned root required");
            var server=event.getServer();var key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("interstice:islands_v6"));var level=server.getLevel(key);
            if(level==null)throw new IllegalStateException("Actual V6 missing");
            if(index<COORDS.length){
                int cx=COORDS[index][0],cz=COORDS[index][1];var chunk=level.getChunk(cx,cz);var hash=MessageDigest.getInstance("SHA-256");
                int ntm=0,air=0,fluid=0;var pos=new BlockPos.MutableBlockPos();
                for(int y=level.getMinBuildHeight();y<level.getMaxBuildHeight();y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    var state=chunk.getBlockState(pos.set(cx*16+x,y,cz*16+z));
                    hash.update(cache.computeIfAbsent(state,s->(s.toString()+"\n").getBytes(StandardCharsets.UTF_8)));
                    if(state.isAir())air++;if(!state.getFluidState().isEmpty())fluid++;
                    if(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("hbm"))ntm++;
                }
                var row=new JsonObject();row.addProperty("x",cx);row.addProperty("z",cz);row.addProperty("blocks_sha256",HexFormat.of().formatHex(hash.digest()));row.addProperty("air",air);row.addProperty("fluid",fluid);row.addProperty("ntm_blocks",ntm);
                hash.reset();for(var section:chunk.getSections())for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)hash.update((section.getBiomes().get(x,y,z).unwrapKey().orElseThrow().location()+"\n").getBytes(StandardCharsets.UTF_8));
                row.addProperty("biomes_sha256",HexFormat.of().formatHex(hash.digest()));chunks.add(row);index++;return;
            }
            report.addProperty("passed",true);report.addProperty("dimension",level.dimension().location().toString());report.addProperty("seed",level.getSeed());report.addProperty("min_y",level.getMinBuildHeight());report.addProperty("max_y",level.getMaxBuildHeight());report.addProperty("ntm_loaded",net.neoforged.fml.ModList.get().isLoaded("hbm"));report.add("chunks",chunks);
            Files.writeString(Path.of("ntm-v6.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));done=true;server.saveEverything(false,true,true);server.halt(false);
        }catch(Throwable failure){failure.printStackTrace();report.addProperty("passed",false);report.addProperty("error",failure.toString());try{Files.writeString(Path.of("ntm-v6.json"),report.toString());}catch(Exception ignored){}done=true;event.getServer().halt(false);}
    }
}
