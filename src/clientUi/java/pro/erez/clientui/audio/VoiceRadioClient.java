package pro.erez.clientui.audio;
import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import pro.erez.clientui.ClientUi;

/** This category never changes microphone state, player channels or their volume. */
@ForgeVoicechatPlugin
public final class VoiceRadioClient implements VoicechatPlugin {
    private static final long FAMILY=0x4552455a52414449L;
    private static volatile VoicechatClientApi api;private static volatile float gain=.45f;
    public static volatile long receivedSamples,lastPacket,interiorPackets,exteriorPackets;
    private static Object connection;private static boolean known;private static Boolean sent;private static long nextPreference;
    @Override public String getPluginId(){return "erezcraft_vehicle_radio_client";}
    @Override public void registerEvents(EventRegistration events){events.registerEvent(ClientVoicechatInitializationEvent.class,e->api=e.getVoicechat());events.registerEvent(ClientReceiveSoundEvent.LocationalSound.class,VoiceRadioClient::receive);events.registerEvent(ClientReceiveSoundEvent.StaticSound.class,VoiceRadioClient::receive);}
    private static void receive(ClientReceiveSoundEvent event){if(event.getId().getMostSignificantBits()!=FAMILY)return;lastPacket=System.nanoTime();if(event instanceof ClientReceiveSoundEvent.StaticSound)interiorPackets++;else exteriorPackets++;short[] pcm=event.getRawAudio();receivedSamples+=pcm.length;float value=gain;if(value==1)return;short[] adjusted=pcm.clone();for(int i=0;i<adjusted.length;i++)adjusted[i]=(short)Math.round(adjusted[i]*value);event.setRawAudio(adjusted);}
    public static float effectiveGain(){return gain;}
    public static void tick(){var mc=Minecraft.getInstance();if(mc.level==null){DirectRadio.reset();receivedSamples=lastPacket=0;return;}var current=mc.getConnection();if(connection!=current){connection=current;known=false;sent=null;nextPreference=0;lastPacket=0;}
        gain=ClientUi.VEHICLE_RADIO.get()?(float)(ClientUi.RADIO_VOLUME.get()*mc.options.getSoundSourceVolume(SoundSource.MASTER)*mc.options.getSoundSourceVolume(SoundSource.RECORDS)):0;
        DirectRadio.tick(api,gain);
        var own=pro.erez.interstice.client.EitanClient.vehicle();known|=lastPacket>0||own!=null&&own.radioHosted||DirectRadio.diagnostics()!=null;var ship=pro.erez.clientui.vehicle.VehicleTelemetry.skat();if(ship!=null&&mc.level.getBlockEntity(ship.helm()) instanceof pro.erez.interstice.ship.SkatHelmEntity h)known|=h.radioHosted;boolean listen=!DirectRadio.enabled()&&gain>0&&(api==null||!api.isDisabled());long now=System.nanoTime();
        if(current!=null&&known&&(sent==null||sent!=listen)&&now>=nextPreference){net.neoforged.neoforge.network.PacketDistributor.sendToServer(new pro.erez.interstice.vehicle.VehicleRadioNetwork.Listen(listen));sent=listen;nextPreference=now+2_000_000_000L;}
    }
    public static String status(){if(!ClientUi.VEHICLE_RADIO.get()||gain<=0)return "disabled";var connection=api;if(connection==null||connection.isDisconnected())return "voice_disconnected";if(connection.isDisabled())return "voice_disabled";if(DirectRadio.enabled())return DirectRadio.status();return System.nanoTime()-lastPacket<3_000_000_000L?"playing":"connecting";}
    public VoiceRadioClient(){}
}
