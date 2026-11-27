package pro.erez.launcher.ocean;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.vehicle.*;

@Mod("erez_hummer_command_check")
@EventBusSubscriber(modid="erez_hummer_command_check")
public final class HummerCommandCheck {
    static final Path REPORT=Path.of("hummer-command-check.json");static int phase,ticks;static boolean done;static int oldCount;
    static final UUID NEAR=UUID.fromString("b7000001-0042-4147-9000-000000000001"),EXACT=UUID.fromString("b7000001-0042-4147-9000-000000000002");
    static void need(boolean b,String m){if(!b)throw new IllegalStateException(m);}
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();var level=server.overworld();try{
        need(Files.isRegularFile(Path.of(".owned-eitan-r14")),"Owned probe only");if(phase==0&&Files.exists(REPORT)){done=true;return;}ticks++;
        if(phase==0){
            oldCount=VehicleCommands.loaded(server).size();for(int x=-1;x<=3;x++)for(int z=-2;z<=1;z++)level.setChunkForced(x,z,true);
            for(int x=-16;x<=48;x++)for(int z=-20;z<=12;z++)level.setBlock(new BlockPos(x,139,z),Blocks.STONE.defaultBlockState(),3);
            var fake=FakePlayerFactory.get(level,new GameProfile(NEAR,"H01CommandProbe"));fake.setPos(0,140,-12);var source=fake.createCommandSourceStack();var dispatcher=server.getCommands().getDispatcher();
            boolean denied=false;try{dispatcher.execute("erezvehicle admin spawn hummer",source.withPermission(3));}catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){denied=true;}need(denied,"Non-admin command must reject");
            need(dispatcher.execute("erezvehicle admin spawn hummer",source.withPermission(4))==1,"Nearby spawn accepted");
            need(dispatcher.execute("erezvehicle admin spawn hummer 24 140 0 "+EXACT,server.createCommandSourceStack().withLevel(level))==1,"Coordinate spawn accepted");phase=1;ticks=0;return;
        }
        if(ticks<65)return;
        var all=VehicleCommands.loaded(server);need(all.stream().filter(e->e instanceof HummerController h&&(NEAR.equals(h.security.owner())||EXACT.equals(h.security.owner()))).count()==2,"Exactly two new Hummers");
        need(all.stream().anyMatch(e->e instanceof HummerController c&&NEAR.equals(c.security.owner())),"Nearby player owner");
        need(all.stream().anyMatch(e->e instanceof HummerController c&&EXACT.equals(c.security.owner())),"Explicit owner");
        level.setBlock(new BlockPos(36,140,0),Blocks.STONE.defaultBlockState(),3);var dispatcher=server.getCommands().getDispatcher();var source=server.createCommandSourceStack().withLevel(level);
        need(dispatcher.execute("erezvehicle admin spawn hummer 36 140 0 "+EXACT,source)==0,"Blocked site rejected");need(level.getBlockState(new BlockPos(36,140,0)).is(Blocks.STONE),"Obstacle preserved");
        need(dispatcher.execute("erezvehicle admin spawn hummer 24 140 0 "+EXACT,source)==0,"Duplicate site rejected");need(VehicleCommands.loaded(server).stream().filter(e->e instanceof HummerController h&&(NEAR.equals(h.security.owner())||EXACT.equals(h.security.owner()))).count()==2,"No duplicate vehicles after rejection");
        var snapshot=JsonParser.parseString(VehicleCommands.snapshot(server)).getAsJsonArray();long count=0;for(var v:snapshot){var o=v.getAsJsonObject();if(o.get("owner").getAsString().equals(NEAR.toString())||o.get("owner").getAsString().equals(EXACT.toString())){need(o.get("type").getAsString().equals("hummer")&&o.has("fuel"),"Hummer list type and telemetry");count++;}}
        need(count==2,"Both new vehicles listed");
        var report=new JsonObject();report.addProperty("passed",true);report.addProperty("nearby_spawn",true);report.addProperty("coordinate_spawn",true);report.addProperty("admin_permission",true);report.addProperty("ownership",true);report.addProperty("blocked_and_duplicate_rejected",true);report.addProperty("terrain_preserved",true);report.addProperty("snapshot_type",true);report.addProperty("created_count",2);report.addProperty("owner_world_used",false);
        Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));done=true;server.saveEverything(false,true,true);server.halt(false);
    }catch(Throwable e){e.printStackTrace();try{Files.writeString(REPORT,"{\"passed\":false,\"error\":"+new Gson().toJson(e.toString())+"}");}catch(Exception ignored){}done=true;server.halt(false);}}
}
