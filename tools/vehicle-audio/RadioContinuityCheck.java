package pro.erez.interstice.vehicle;
import java.util.*;
import java.util.concurrent.locks.LockSupport;

/** Reads the frozen production decoder at real 20ms cadence; never records PCM. */
public final class RadioContinuityCheck {
 public static void main(String[] args)throws Exception {
  int station=Integer.parseInt(args[0]),seconds=Integer.parseInt(args[1]);if(seconds<5||seconds>180)throw new IllegalArgumentException();
  try(var buffer=new RadioBuffer(station)){
   long start=System.nanoTime(),due=start,total=0,late=0,steadyUnderflows=0,lastUnderflow=0,maxReadNs=0,nonzeroFrames=0;int minBuffered=Integer.MAX_VALUE,maxBuffered=0;long[] perSecond=new long[seconds];
   while(System.nanoTime()-start<seconds*1_000_000_000L){long now=System.nanoTime();if(now<due){LockSupport.parkNanos(due-now);continue;}if(now-due>40_000_000L)late++;int second=Math.min(seconds-1,(int)((now-start)/1_000_000_000L));
    int available=buffer.bufferedBytes();long t=System.nanoTime();byte[] pcm=buffer.read(1764);maxReadNs=Math.max(maxReadNs,System.nanoTime()-t);if(pcm==null)break;total++;boolean audible=false;for(byte b:pcm)if(b!=0){audible=true;break;}if(audible)nonzeroFrames++;
    long under=buffer.underflows();if(under>lastUnderflow){perSecond[second]+=under-lastUnderflow;if(second>=5)steadyUnderflows+=under-lastUnderflow;}lastUnderflow=under;
    if(second>=5){minBuffered=Math.min(minBuffered,available);maxBuffered=Math.max(maxBuffered,available);}due+=20_000_000L;
   }
   System.out.println("{\"station\":"+station+",\"seconds\":"+seconds+",\"frames\":"+total+",\"connections\":"+buffer.connections()+",\"decodedSamples\":"+buffer.decodedSamples()+",\"underflows\":"+buffer.underflows()+",\"steadyUnderflows\":"+steadyUnderflows+",\"lateFrames\":"+late+",\"nonzeroFrames\":"+nonzeroFrames+",\"minimumBufferedBytes\":"+minBuffered+",\"maximumBufferedBytes\":"+maxBuffered+",\"maxReadMs\":"+(maxReadNs/1_000_000d)+",\"underflowsPerSecond\":"+Arrays.toString(perSecond)+",\"recorded\":false}");
  }
 }
}
