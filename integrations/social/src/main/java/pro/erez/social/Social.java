package pro.erez.social;

import com.google.gson.Gson;
import java.nio.file.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

@Mod(Social.ID)
public final class Social {
    public static final String ID="erez_social";
    public record Config(boolean economyBridge,boolean chatBridge,String packVersion){}
    public static Config config=new Config(false,false,"unpublished");
    public Social(){
        NeoForge.EVENT_BUS.addListener(SocialCommands::register);
        NeoForge.EVENT_BUS.addListener(Social::starting);
        NeoForge.EVENT_BUS.addListener(CouplesSleep::onSleepFinished);
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent event)->WorldDataGuard.check(event.getServer()));
    }
    private static void starting(ServerStartingEvent event){
        Path file=FMLPaths.CONFIGDIR.get().resolve("erez-social.json");
        try {
            if(!Files.exists(file))Files.writeString(file,new Gson().toJson(config)+"\n",StandardOpenOption.CREATE_NEW);
            if(Files.size(file)>4096)throw new IllegalStateException("Invalid social config");
            var next=new Gson().fromJson(Files.readString(file),Config.class);
            if(next==null||next.packVersion()==null||!next.packVersion().matches("[A-Za-z0-9._-]{1,80}"))throw new IllegalStateException("Invalid social config");
            config=next;
        }catch(Exception error){throw new IllegalStateException("Cannot load EREZ Social configuration",error);}
    }
}
