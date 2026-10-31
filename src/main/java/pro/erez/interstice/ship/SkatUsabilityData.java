package pro.erez.interstice.ship;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Small immutable access map; no geometry scan on hover or inventory ticks. */
public final class SkatUsabilityData {
    public record Access(String id,String kind,AABB bounds,String label,int bay,int cell){}
    public record Utility(String kind,int cell,BlockPos anchor){}
    public record Label(String key,double x,double y,double z,float yaw,float pitch,double width){}
    private static final JsonObject SOURCE=source();
    public static final List<Access> ACCESS=access();
    public static final List<Utility> UTILITIES=utilities();
    public static final List<Label> LABELS=labels();
    public static final List<Integer> REFIT=SOURCE.getAsJsonArray("refit_cells").asList().stream().map(JsonElement::getAsInt).toList();
    private static JsonObject source(){try(var in=SkatUsabilityData.class.getResourceAsStream("/data/interstice/skat/sk03.json")){return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject();}catch(IOException e){throw new ExceptionInInitializerError(e);}}
    private static List<Access> access(){var out=new ArrayList<Access>();for(var v:SOURCE.getAsJsonArray("access")){var o=v.getAsJsonObject();var b=o.getAsJsonArray("bounds");out.add(new Access(o.get("id").getAsString(),o.get("kind").getAsString(),new AABB(b.get(0).getAsDouble(),b.get(1).getAsDouble(),b.get(2).getAsDouble(),b.get(3).getAsDouble(),b.get(4).getAsDouble(),b.get(5).getAsDouble()),o.get("label").getAsString(),o.has("bay")?o.get("bay").getAsInt():-1,o.has("cell")?o.get("cell").getAsInt():-1));}return List.copyOf(out);}
    private static List<Utility> utilities(){var out=new ArrayList<Utility>();for(var v:SOURCE.getAsJsonArray("utilities")){var o=v.getAsJsonObject();var p=o.getAsJsonArray("anchor");out.add(new Utility(o.get("kind").getAsString(),o.get("cell").getAsInt(),new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt())));}return List.copyOf(out);}
    private static List<Label> labels(){var out=new ArrayList<Label>();for(var v:SOURCE.getAsJsonArray("labels")){var o=v.getAsJsonObject();var p=o.getAsJsonArray("at");out.add(new Label(o.get("key").getAsString(),p.get(0).getAsDouble(),p.get(1).getAsDouble(),p.get(2).getAsDouble(),o.get("yaw").getAsFloat(),o.has("pitch")?o.get("pitch").getAsFloat():0,o.get("width").getAsDouble()));}return List.copyOf(out);}
    public static Access byId(String id){for(var a:ACCESS)if(a.id().equals(id))return a;return null;}
    public static int cargoIndex(int bay,int button){if(bay<0||bay>3||button<0||button>5)return -1;return (bay%2==0?0:12)+(bay/2)*6+button;}
    private SkatUsabilityData(){}
}
