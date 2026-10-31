package pro.erez.launcher.ocean;

import java.util.*;
import java.nio.*;
import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import de.maxhenkel.voicechat.api.audiochannel.*;
import de.maxhenkel.voicechat.api.opus.*;
import pro.erez.clientui.audio.RadioPcmStream;
import pro.erez.interstice.vehicle.EitanController;

/** Isolated comparison fixture only; not included in any production artifact. */
@ForgeVoicechatPlugin
public final class VoiceRadioComparison implements VoicechatPlugin {
    static volatile VoicechatServerApi api;
    static final UUID ID=UUID.fromString("11112222-3333-4444-8888-999900001111");
    static volatile long received,nonzero,openal,encodedBytes,encodedFrames,encodeNanos,firstSent,firstReceived;
    static volatile float distance;static volatile double receivedX;
    static RadioPcmStream stream;static AudioPlayer player;static LocationalAudioChannel channel;
    @Override public String getPluginId(){return "erez_radio_comparison_owned";}
    @Override public void registerEvents(EventRegistration events){
        events.registerEvent(VoicechatServerStartedEvent.class,e->api=e.getVoicechat());
        events.registerEvent(ClientReceiveSoundEvent.LocationalSound.class,e->{if(!e.getId().equals(ID))return;received++;for(short s:e.getRawAudio())if(s!=0)nonzero++;if(firstReceived==0)firstReceived=System.nanoTime();distance=e.getDistance();receivedX=e.getPosition().getX();});
        events.registerEvent(OpenALSoundEvent.Post.class,e->{if(ID.equals(e.getChannelId()))openal++;});
    }
    static void start(EitanController c){
        if(api==null)throw new IllegalStateException("SVC plugin not initialized");
        var connection=api.getConnectionOf(c.getLevel().getServer().getPlayerList().getPlayers().getFirst().getUUID());if(connection==null||!connection.isConnected()||connection.isDisabled())throw new IllegalStateException("SVC listening setup incomplete");
        api.registerVolumeCategory(api.volumeCategoryBuilder().setId("erez_radio_test").setName("EREZ Radio").setDescription("Owned test").build());
        var pos=c.world(0,1.5,0);channel=api.createLocationalAudioChannel(ID,api.fromServerLevel(c.getLevel()),api.createPosition(pos.x,pos.y,pos.z));
        channel.setCategory("erez_radio_test");channel.setDistance(24);stream=new RadioPcmStream(1);
        OpusEncoder delegate=api.createEncoder(OpusEncoderMode.AUDIO);
        var encoder=new OpusEncoder(){public byte[] encode(short[] pcm){long t=System.nanoTime();byte[] b=delegate.encode(pcm);encodeNanos+=System.nanoTime()-t;encodedBytes+=b.length;encodedFrames++;if(firstSent==0)firstSent=System.nanoTime();return b;}public void resetState(){delegate.resetState();}public boolean isClosed(){return delegate.isClosed();}public void close(){delegate.close();}};
        player=api.createAudioPlayer(channel,encoder,()->{
            try{ByteBuffer raw=stream.read(1764).order(ByteOrder.LITTLE_ENDIAN);if(!raw.hasRemaining())return null;short[] input=new short[882];raw.asShortBuffer().get(input);short[] out=new short[960];for(int i=0;i<out.length;i++){double p=i*882d/960;int a=(int)p,b=Math.min(881,a+1);out[i]=(short)Math.round(input[a]*(1-(p-a))+input[b]*(p-a));}return out;}
            catch(Exception failure){throw new RuntimeException(failure);}
        });player.startPlaying();
    }
    static void location(EitanController c,boolean far){var p=c.world(far?100:0,1.5,0);channel.updateLocation(api.createPosition(p.x,p.y,p.z));}
    static void stop(){if(stream!=null)stream.close();if(player!=null)player.stopPlaying();if(channel!=null)channel.flush();}
    static com.google.gson.JsonObject diagnostics(EitanController c,net.minecraft.server.level.ServerPlayer p){var d=new com.google.gson.JsonObject();d.addProperty("encoded_frames",encodedFrames);d.addProperty("encoded_bytes",encodedBytes);d.addProperty("player_running",player!=null&&player.isPlaying());d.addProperty("stream_status",stream==null?"none":stream.status());d.addProperty("mp3_samples",stream==null?0:stream.decodedSamples());d.addProperty("pcm_buffer",stream==null?0:stream.bufferedBytes());d.addProperty("received_packets",received);d.addProperty("received_nonzero_samples",nonzero);d.addProperty("openal_sources",openal);var at=channel.getLocation();d.addProperty("source_position",at.getX()+","+at.getY()+","+at.getZ());d.addProperty("player_position",p.position().toString());d.addProperty("players_in_range",api.getPlayersInRange(api.fromServerLevel(c.getLevel()),at,24).size());var connection=api.getConnectionOf(p.getUUID());d.addProperty("voice_connection_present",connection!=null);d.addProperty("channel_closed",channel.isClosed());return d;}
}
