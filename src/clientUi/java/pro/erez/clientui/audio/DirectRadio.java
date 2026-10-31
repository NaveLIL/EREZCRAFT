package pro.erez.clientui.audio;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.audiochannel.*;
import pro.erez.interstice.vehicle.*;
import pro.erez.interstice.ship.*;

/** Minecraft authorizes the station; shared sound bypasses the home server. */
public final class DirectRadio {
    private static final Map<BlockEntity,Boolean> SEEN=Collections.synchronizedMap(new WeakHashMap<>());
    private static BlockEntity current;private static int station;private static boolean seated;private static ClientAudioChannel channel;
    private static volatile ClientAudioChannel output;private static volatile float gain;
    private static DirectRadioStream stream;private static Object level;private static volatile long generation;
    public static volatile long nonzeroSamples,interiorFrames,exteriorFrames;
    public static boolean enabled(){return !Boolean.getBoolean("erezcraft.radio.legacySvc");}
    public static void observe(BlockEntity c){synchronized(SEEN){if(SEEN.size()<128||SEEN.containsKey(c))SEEN.put(c,true);}}
    private static boolean inside(BlockEntity c){var p=Minecraft.getInstance().player;if(p==null)return false;if(c instanceof EitanController e)return p.getVehicle() instanceof EitanSeatEntity s&&s.matches(e);var b=dev.ryanhcode.sable.Sable.HELPER.getContaining(c);return b!=null&&p.getVehicle() instanceof SkatSeatEntity s&&s.ship()!=null&&s.ship().getUniqueId().equals(b.getUniqueId());}
    private static Vec3 speaker(BlockEntity c){if(c instanceof EitanController e)return e.world(-.8,1.8,-2);var h=(SkatHelmEntity)c;var p=new org.joml.Vector3d(h.origin().getX()-1.5,h.origin().getY()+4.8,h.origin().getZ()-3.5);var b=dev.ryanhcode.sable.Sable.HELPER.getContaining(h);if(b!=null)b.logicalPose().transformPosition(p);return new Vec3(p.x,p.y,p.z);}
    private static int preset(BlockEntity c){return c instanceof EitanController e?e.powered()?e.radioStation:0:((SkatHelmEntity)c).radioPowered()?((SkatHelmEntity)c).radioStation:0;}
    public static void tick(VoicechatClientApi api,float value){
        var mc=Minecraft.getInstance();if(level!=mc.level){stop();level=mc.level;}gain=value;
        if(!enabled()||mc.level==null||mc.player==null||api==null||api.isDisconnected()||api.isDisabled()||gain<=0){stop();return;}
        var own=pro.erez.interstice.client.EitanClient.vehicle();if(own!=null)observe(own);
        var ship=pro.erez.clientui.vehicle.VehicleTelemetry.skat();if(ship!=null&&mc.level.getBlockEntity(ship.helm()) instanceof SkatHelmEntity h)observe(h);
        // Only once per second, only nearby loaded ship plots; no block/world scan.
        if(mc.level.getGameTime()%20==0){var container=dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(mc.level);int checked=0;
            if(container!=null)for(var body:container.getAllSubLevels()){if(body.isRemoved()||checked>=8)continue;var box=body.boundingBox();double dx=(box.minX()+box.maxX())*.5-mc.player.getX(),dz=(box.minZ()+box.maxZ())*.5-mc.player.getZ();if(dx*dx+dz*dz>48*48)continue;checked++;
                for(var chunk:body.getPlot().getLoadedChunks())for(var be:chunk.getChunk().getBlockEntities().values())if(be instanceof SkatHelmEntity h&&!h.isRemoved())observe(h);}}
        BlockEntity best=null;double score=Double.MAX_VALUE;List<BlockEntity> candidates;synchronized(SEEN){SEEN.keySet().removeIf(c->c.isRemoved()||c.getLevel()!=mc.level);candidates=List.copyOf(SEEN.keySet());}
        for(var c:candidates){if(preset(c)<1)continue;double d=mc.player.distanceToSqr(speaker(c));if(d>=24*24)continue;double s=inside(c)?-1:d;if(c==current&&s>=0)s-=4;if(s<score){best=c;score=s;}}
        if(best==null){stop();return;}int next=preset(best);boolean cabin=inside(best);
        if(stream!=null&&(current!=best||station!=next))stop();current=best;station=next;
        if(channel==null||seated!=cabin){if(channel!=null)channel.play(new short[0]);seated=cabin;UUID id=new UUID(0x4552455a52445043L,UUID.randomUUID().getLeastSignificantBits());channel=cabin?api.createStaticAudioChannel(id):api.createLocationalAudioChannel(id,api.createPosition(0,0,0));channel.setCategory("erez_radio");output=channel;}
        if(channel instanceof ClientLocationalAudioChannel spatial){Vec3 at=speaker(current);spatial.setLocation(api.createPosition(at.x,at.y,at.z));spatial.setDistance(24);}
        if(stream==null){long ownGeneration=generation;stream=new DirectRadioStream(station,api::createDecoder,pcm->{var target=output;if(target==null||ownGeneration!=generation)return;float g=gain;short[] scaled=new short[pcm.length];for(int i=0;i<pcm.length;i++){scaled[i]=(short)Math.round(pcm[i]*g);if(scaled[i]!=0)nonzeroSamples++;}if(target instanceof ClientStaticAudioChannel)interiorFrames++;else exteriorFrames++;target.play(scaled);});}
    }
    public static String status(){return stream==null?"off":stream.status().equals("playing")?"playing":"connecting";}
    public static DirectRadioStream diagnostics(){return stream;}
    public static boolean centered(){return channel instanceof ClientStaticAudioChannel;}
    private static void stop(){generation++;output=null;if(stream!=null)stream.close();stream=null;if(channel!=null)channel.play(new short[0]);channel=null;current=null;station=0;}
    public static void reset(){stop();SEEN.clear();level=null;}
    private DirectRadio(){}
}
