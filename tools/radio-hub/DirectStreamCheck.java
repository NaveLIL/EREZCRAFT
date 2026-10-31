package pro.erez.radio.check;
import pro.erez.clientui.audio.DirectRadioStream;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicLong;

public final class DirectStreamCheck {
 static OpusDecoder decoder(){try{var d=new de.maxhenkel.opus4j.OpusDecoder(48000,1);return new OpusDecoder(){public short[] decode(byte[] b){return d.decode(b);}public short[][] decode(byte[] b,int n){return d.decode(b,n);}public void resetState(){d.resetState();}public boolean isClosed(){return d.isClosed();}public void close(){d.close();}};}catch(Exception e){throw new RuntimeException(e);}}
 public static void main(String[] args)throws Exception{
  int station=Integer.parseInt(args[0]),seconds=Integer.parseInt(args[1]);boolean pair=args.length>3;AtomicLong nz=new AtomicLong(),nz2=new AtomicLong();
  var a=new DirectRadioStream(station,DirectStreamCheck::decoder,p->{for(short s:p)if(s!=0)nz.incrementAndGet();});
  DirectRadioStream b=pair?new DirectRadioStream(station,DirectStreamCheck::decoder,p->{for(short s:p)if(s!=0)nz2.incrementAndGet();}):null;
  long end=System.nanoTime()+seconds*1_000_000_000L;int maxQueue=0;
  while(System.nanoTime()<end){maxQueue=Math.max(maxQueue,a.bufferedFrames());Thread.sleep(100);}
  String out="{\"station\":"+station+",\"seconds\":"+seconds+",\"connections\":"+a.connections+",\"frames\":"+a.playedFrames+",\"underflows\":"+a.underflows+",\"lateFrames\":"+a.lateFrames+",\"nonzeroSamples\":"+nz+",\"maxQueue\":"+maxQueue+",\"lastFailure\":\""+a.lastFailure+"\",\"paired\":"+pair+",\"pairedConnections\":"+(pair?b.connections:0)+",\"pairedUnderflows\":"+(pair?b.underflows:0)+",\"pairedLate\":"+(pair?b.lateFrames:0)+",\"pairedNonzero\":"+nz2+",\"pairedSequenceSkew\":"+(pair?Math.abs(b.lastSequence-a.lastSequence):0)+"}";
  a.close();if(b!=null)b.close();Files.writeString(Path.of(args[2]),out+"\n");System.out.println(out);
  if(a.connections!=1||a.underflows>1||a.lateFrames>1||a.playedFrames<(seconds-5)*50||nz.get()<48000)throw new AssertionError("Continuity failed");
  if(pair&&(b.connections!=1||b.underflows>1||b.lateFrames>1||Math.abs(a.lastSequence-b.lastSequence)>25||nz2.get()<48000))throw new AssertionError("Shared source failed");
 }
}
