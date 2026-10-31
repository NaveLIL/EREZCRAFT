package pro.erez.clientui.audio;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import java.util.function.*;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;

/** Shared Opus over TLS, independently paced into SVC's client audio channels. */
public final class DirectRadioStream implements AutoCloseable {
    private static final int CAPACITY=200;
    private static final ThreadPoolExecutor RECEIVERS=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),r->Thread.ofPlatform().daemon().name("EREZ direct radio HTTPS").unstarted(r),new ThreadPoolExecutor.DiscardOldestPolicy());
    private record Frame(long sequence,long due,short[] pcm){}
    private final Frame[] ring=new Frame[CAPACITY];private int head,size;
    private volatile boolean closed;private volatile String status="connecting";
    private final int station;private final Supplier<OpusDecoder> factory;private final Consumer<short[]> sink;
    public volatile long connections,playedFrames,underflows,lateFrames,receivedFrames,lastSequence=-1,firstSequence=-1,closeNanos;
    public volatile String lastFailure="";
    private final Thread playback;
    public DirectRadioStream(int station,Supplier<OpusDecoder> factory,Consumer<short[]> sink){
        if(station<1||station>2)throw new IllegalArgumentException("Unknown station");this.station=station;this.factory=factory;this.sink=sink;
        playback=Thread.ofPlatform().daemon().name("EREZ direct radio playback").unstarted(this::play);RECEIVERS.execute(this::receive);playback.start();
    }
    public String status(){return status;}
    public synchronized int bufferedFrames(){return size;}
    private synchronized void offer(Frame frame){if(closed)return;if(size==CAPACITY){ring[head]=null;head=(head+1)%CAPACITY;size--;lateFrames++;}ring[(head+size)%CAPACITY]=frame;size++;notifyAll();}
    private void receive(){int retry=2;
        while(!closed){HttpURLConnection c=null;
            try{
                URI uri=URI.create("https://files.erezcraft.com/radio/live/"+station);
                c=(HttpURLConnection)uri.toURL().openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(10000);c.setRequestProperty("Accept","application/x-erez-radio");c.setRequestProperty("User-Agent","EREZCRAFT/1.0");
                long before=System.nanoTime();if(c.getResponseCode()!=200||!"application/x-erez-radio".equals(c.getContentType()))throw new IOException("Radio response rejected");
                var decoder=factory.get();try(var in=new DataInputStream(new BufferedInputStream(c.getInputStream(),8192))){
                    if(in.readInt()!=0x45524144||in.readInt()!=1||in.readInt()!=48000||in.readInt()!=960)throw new IOException("Radio format rejected");
                    long clock=in.readLong();in.readLong();in.readLong();long now=System.nanoTime();
                    long offset=now-clock*1_000_000L-Math.min(500_000_000L,(now-before)/2);
                    synchronized(this){for(int i=0;i<ring.length;i++)ring[i]=null;head=size=0;}connections++;long previous=-1;
                    while(!closed){long sequence=in.readLong(),time=in.readLong();int length=in.readUnsignedShort();if(length<1||length>1400||sequence<=previous)throw new IOException("Radio frame rejected");previous=sequence;
                        byte[] packet=in.readNBytes(length);if(packet.length!=length)throw new EOFException();short[] pcm=decoder.decode(packet);if(pcm.length!=960)throw new IOException("Radio PCM rejected");
                        long due=offset+time*1_000_000L+2_000_000_000L;if(Math.abs(due-System.nanoTime())>10_000_000_000L)throw new IOException("Radio clock rejected");
                        offer(new Frame(sequence,due,pcm));receivedFrames++;retry=2;
                    }
                }finally{decoder.close();}
            }catch(Exception error){if(!closed){lastFailure=error.getClass().getSimpleName();status="reconnecting";long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(retry);while(!closed&&System.nanoTime()<end)LockSupport.parkNanos(50_000_000L);retry=Math.min(20,retry*2);}}
            finally{if(c!=null)c.disconnect();}
        }
    }
    private void play(){long nextEmpty=0;
        while(!closed){Frame frame;long now=System.nanoTime(),delay=0;
            synchronized(this){frame=size==0?null:ring[head];if(frame!=null&&frame.due<=now){ring[head]=null;head=(head+1)%CAPACITY;size--;}else if(frame!=null)delay=Math.min(5_000_000L,frame.due-now);}
            if(delay>0){LockSupport.parkNanos(delay);continue;}
            if(frame==null){if(playedFrames>0&&now>=nextEmpty){underflows++;nextEmpty=now+20_000_000L;}LockSupport.parkNanos(5_000_000L);continue;}
            if(now-frame.due>80_000_000L){lateFrames++;continue;}
            try{sink.accept(frame.pcm);if(firstSequence<0)firstSequence=frame.sequence;lastSequence=frame.sequence;playedFrames++;status="playing";nextEmpty=now+40_000_000L;}catch(RuntimeException unavailable){status="audio_unavailable";LockSupport.parkNanos(20_000_000L);}
        }
    }
    @Override public synchronized void close(){long start=System.nanoTime();closed=true;status="closed";for(int i=0;i<ring.length;i++)ring[i]=null;head=size=0;playback.interrupt();notifyAll();closeNanos=System.nanoTime()-start;}
}
