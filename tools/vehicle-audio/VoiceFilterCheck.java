package pro.erez.clientui.audio;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;

/** Uses the actual SVC event interfaces and the frozen client handler. No game or microphone. */
public final class VoiceFilterCheck {
 public static void main(String[] args)throws Exception{
  var method=VoiceRadioClient.class.getDeclaredMethod("receive",ClientReceiveSoundEvent.class);method.setAccessible(true);
  var gain=VoiceRadioClient.class.getDeclaredField("gain");gain.setAccessible(true);int cases=0;
  for(var type:List.of(ClientReceiveSoundEvent.StaticSound.class,ClientReceiveSoundEvent.LocationalSound.class))for(float volume:new float[]{0,.25f,.45f,.8f,1})for(boolean radio:new boolean[]{false,true}){
   gain.setFloat(null,volume);short[] original={-32768,-20000,-1,0,1,20000,32767};short[][] result={original};int[] calls={0,0};
   UUID id=radio?new UUID(0x4552455a52414449L,123):UUID.fromString("11112222-3333-4444-8888-999900001111");
   Object event=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(p,m,a)->switch(m.getName()){
    case "getId"->id;case "getRawAudio"->{calls[0]++;yield result[0];}case "setRawAudio"->{calls[1]++;result[0]=(short[])a[0];yield null;}default->throw new AssertionError("Unexpected voice API access: "+m.getName());});
   method.invoke(null,event);
   if(!radio){if(calls[0]!=0||calls[1]!=0||result[0]!=original)throw new AssertionError("Ordinary voice altered");}
   else for(int i=0;i<original.length;i++)if(result[0][i]!=(short)Math.round(original[i]*volume))throw new AssertionError("Radio gain mismatch");
   cases++;
  }
  Files.writeString(Path.of(args[0]),"{\"passed\":true,\"cases\":"+cases+",\"ordinary_static_and_locational_voice_untouched\":true,\"only_radio_family_pcm_scaled\":true,\"actual_svc_event_interfaces\":true,\"microphone_not_opened\":true}\n");
  System.out.println("VOICE_FILTER_VERIFIED "+cases);
 }
}
