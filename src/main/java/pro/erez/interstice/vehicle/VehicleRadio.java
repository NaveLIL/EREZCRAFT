package pro.erez.interstice.vehicle;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.audiochannel.*;
import de.maxhenkel.voicechat.api.events.*;
import de.maxhenkel.voicechat.api.opus.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Two station decoders/encoders shared by all receivers. No microphone sender or fake player. */
@ForgeVoicechatPlugin
public final class VehicleRadio implements VoicechatPlugin {
    public static final long CHANNEL_FAMILY=0x4552455a52414449L;
    public static final String CATEGORY="erez_radio";
    private static volatile VoicechatServerApi api;
    private static final Map<net.minecraft.world.level.block.entity.BlockEntity,Long> SEEN=new IdentityHashMap<>();
    private static final Map<VehicleRadioSource,Emitter> EMITTERS=new HashMap<>();
    private static final Map<Integer,Station> STATIONS=new HashMap<>();
    private static volatile Map<UUID,VehicleRadioSource> chosen=Map.of();
    private static final Map<UUID,Boolean> PREFERENCES=new HashMap<>();
    private static boolean installed;private static int tick;
    public static volatile long encodedFrames,encodedBytes,encodeNanos;
    public static volatile int activeStations,activeEmitters,maxStations;
    @Override public String getPluginId(){return "interstice_vehicle_radio";}
    @Override public void initialize(VoicechatApi ignored){if(!installed){installed=true;NeoForge.EVENT_BUS.addListener(VehicleRadio::tick);NeoForge.EVENT_BUS.addListener(VehicleRadio::stopped);NeoForge.EVENT_BUS.addListener(VehicleRadio::commands);}}
    @Override public void registerEvents(EventRegistration events){events.registerEvent(VoicechatServerStartedEvent.class,e->{api=e.getVoicechat();api.registerVolumeCategory(api.volumeCategoryBuilder().setId(CATEGORY).setName("EREZ Radio").setDescription("Vehicle radio").build());});}
    /** Keep the descriptor used by the immutable core140 controller. */
    public static void observe(EitanController c){observe((net.minecraft.world.level.block.entity.BlockEntity)c);}
    public static void observe(net.minecraft.world.level.block.entity.BlockEntity c){if(c.getLevel()==null||c.getLevel().isClientSide)return;
        if(SEEN.size()<256||SEEN.containsKey(c))SEEN.put(c,c.getLevel().getGameTime());
        new VehicleRadioSource(c).hosted(api!=null);
    }
    private static UUID channelId(){return new UUID(CHANNEL_FAMILY,UUID.randomUUID().getLeastSignificantBits());}
    public static void listening(UUID player,boolean enabled){if(PREFERENCES.size()<256||PREFERENCES.containsKey(player))PREFERENCES.put(player,enabled);}
    private static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent event){event.getDispatcher().register(net.minecraft.commands.Commands.literal("erezradio").requires(s->s.hasPermission(4)).executes(c->{c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(diagnostics()),false);return 1;}));}
    private static String diagnostics(){
        var o=new com.google.gson.JsonObject();o.addProperty("stations",activeStations);o.addProperty("emitters",activeEmitters);o.addProperty("encodedFrames",encodedFrames);o.addProperty("encodedBytes",encodedBytes);
        var streams=new com.google.gson.JsonArray();for(var entry:STATIONS.entrySet()){var b=entry.getValue().buffer;var s=new com.google.gson.JsonObject();s.addProperty("station",entry.getKey());s.addProperty("status",b.status());s.addProperty("buffer_ms",b.bufferedBytes()*1000L/(RadioBuffer.RATE*2));s.addProperty("connections",b.connections());s.addProperty("underflows",b.underflows());s.addProperty("preroll_frames",b.prerollFrames());s.addProperty("decoded_samples",b.decodedSamples());s.addProperty("last_failure",b.lastFailure());streams.add(s);}o.add("streams",streams);return o.toString();
    }
    private static void stopped(ServerStoppingEvent e){for(var s:STATIONS.values())s.close();STATIONS.clear();EMITTERS.clear();SEEN.clear();PREFERENCES.clear();chosen=Map.of();activeStations=activeEmitters=0;api=null;tick=0;}
    private static void tick(ServerTickEvent.Post event){var service=api;if(service==null)return;
        SEEN.entrySet().removeIf(e->e.getKey().isRemoved()||e.getKey().getLevel()==null||e.getKey().getLevel().getGameTime()-e.getValue()>40);
        // Location follows the actual body every tick; recipient selection runs twice a second.
        for(var e:EMITTERS.values())e.locate(service);
        if(++tick%10!=0)return;
        PREFERENCES.keySet().removeIf(id->event.getServer().getPlayerList().getPlayer(id)==null);
        var next=new HashMap<UUID,VehicleRadioSource>();var listeners=new HashMap<VehicleRadioSource,List<ServerPlayer>>();
        var candidates=SEEN.keySet().stream().map(VehicleRadioSource::new).filter(c->c.body()!=null&&c.powered()&&c.station()>=1&&c.station()<=2).toList();
        for(var p:event.getServer().getPlayerList().getPlayers()){
            var connection=service.getConnectionOf(p.getUUID());if(Boolean.FALSE.equals(PREFERENCES.get(p.getUUID()))||connection==null||!connection.isConnected()||connection.isDisabled())continue;
            VehicleRadioSource best=null;double bestScore=Double.MAX_VALUE;
            for(var c:candidates){if(p.level()!=c.level())continue;double d=p.distanceToSqr(c.centre());if(d>=24*24)continue;double score=c.inside(p)?-1:d;if(score<bestScore){best=c;bestScore=score;}}
            if(best!=null){next.put(p.getUUID(),best);listeners.computeIfAbsent(best,k->new ArrayList<>()).add(p);}
        }
        chosen=Map.copyOf(next);EMITTERS.entrySet().removeIf(e->{if(!listeners.containsKey(e.getKey())){e.getValue().flush();return true;}return false;});
        for(var entry:listeners.entrySet()){var c=entry.getKey();var emitter=EMITTERS.get(c);if(emitter!=null&&emitter.station!=c.station()){emitter.flush();EMITTERS.remove(c);}emitter=EMITTERS.computeIfAbsent(c,k->new Emitter(k,service));emitter.update(service,entry.getValue());}
        for(int station=1;station<=2;station++){
            int id=station;var outputs=EMITTERS.values().stream().filter(e->e.c.station()==id).toList();var source=STATIONS.get(id);
            if(outputs.isEmpty()){if(source!=null){source.close();STATIONS.remove(id);}continue;}
            if(source==null){source=new Station(id,service);STATIONS.put(id,source);}source.outputs=outputs;
        }
        activeStations=STATIONS.size();activeEmitters=EMITTERS.size();maxStations=Math.max(maxStations,activeStations);
    }
    private static final class Emitter {
        final VehicleRadioSource c;final LocationalAudioChannel outside;final int station;
        volatile Map<UUID,StaticAudioChannel> inside=Map.of();volatile Set<UUID> riders=Set.of();
        Emitter(VehicleRadioSource c,VoicechatServerApi service){this.c=c;station=c.station();var at=c.speaker();outside=service.createLocationalAudioChannel(channelId(),service.fromServerLevel(c.level()),service.createPosition(at.x,at.y,at.z));outside.setCategory(CATEGORY);outside.setDistance(24);outside.setFilter(p->c.equals(chosen.get(p.getUuid()))&&!riders.contains(p.getUuid()));}
        void locate(VoicechatServerApi service){if(c.controller().isRemoved()||c.body()==null)return;var at=c.speaker();outside.updateLocation(service.createPosition(at.x,at.y,at.z));}
        void update(VoicechatServerApi service,List<ServerPlayer> players){var seats=new HashSet<UUID>();var channels=new HashMap<UUID,StaticAudioChannel>();
            for(var p:players)if(c.inside(p)){var id=p.getUUID();seats.add(id);var ch=inside.get(id);if(ch==null){var connection=service.getConnectionOf(id);if(connection==null)continue;ch=service.createStaticAudioChannel(channelId(),service.fromServerLevel(c.level()),connection);if(ch==null)continue;ch.setCategory(CATEGORY);}channels.put(id,ch);}
            for(var entry:inside.entrySet())if(!channels.containsKey(entry.getKey()))entry.getValue().flush();riders=Set.copyOf(seats);inside=Map.copyOf(channels);locate(service);
        }
        void send(byte[] packet){outside.send(packet);for(var ch:inside.values())ch.send(packet);}
        void flush(){outside.flush();for(var ch:inside.values())ch.flush();}
    }
    private static final class Station implements AutoCloseable {
        final RadioBuffer buffer;final AudioPlayer player;volatile List<Emitter> outputs=List.of();
        Station(int id,VoicechatServerApi service){buffer=new RadioBuffer(id);var delegate=service.createEncoder(OpusEncoderMode.AUDIO);
            var encoder=new OpusEncoder(){public byte[] encode(short[] pcm){long start=System.nanoTime();byte[] result=delegate.encode(pcm);encodeNanos+=System.nanoTime()-start;encodedFrames++;encodedBytes+=result.length;return result;}public void resetState(){delegate.resetState();}public boolean isClosed(){return delegate.isClosed();}public void close(){delegate.close();}};
            AudioChannel fanout=new AudioChannel(){public UUID getId(){return new UUID(CHANNEL_FAMILY,id);}public void send(byte[] data){for(var e:outputs)e.send(data);}public void send(de.maxhenkel.voicechat.api.packets.MicrophonePacket p){send(p.getOpusEncodedData());}public void setFilter(java.util.function.Predicate<de.maxhenkel.voicechat.api.ServerPlayer> ignored){throw new UnsupportedOperationException();}public void flush(){for(var e:outputs)e.flush();}public boolean isClosed(){return buffer.status().equals("closed");}public String getCategory(){return CATEGORY;}public void setCategory(String ignored){}};
            player=service.createAudioPlayer(fanout,encoder,()->{try{byte[] bytes=buffer.read(1764);if(bytes==null)return null;var pcm=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();short[] out=new short[960];for(int i=0;i<out.length;i++){double pos=i*882d/960;int a=(int)pos,b=Math.min(881,a+1);out[i]=(short)Math.round(pcm.get(a)*(1-(pos-a))+pcm.get(b)*(pos-a));}return out;}catch(Exception failure){return null;}});player.startPlaying();
        }
        @Override public void close(){var old=outputs;outputs=List.of();buffer.close();player.stopPlaying();for(var e:old)e.flush();}
    }
}
