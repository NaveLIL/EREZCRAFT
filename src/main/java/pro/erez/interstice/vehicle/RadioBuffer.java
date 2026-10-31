package pro.erez.interstice.vehicle;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.concurrent.*;
import javax.sound.sampled.AudioFormat;
import javazoom.jl.decoder.*;


/** One bounded decoder executor. Audio-thread reads never wait for HTTP or decoding. */
final class RadioBuffer implements AutoCloseable {
    public static final int RATE=44100,CAPACITY=RATE*2*3;
    private static final int PREROLL=RATE*2;
    public static final String[] URLS={"","https://files.erezcraft.com/radio/galgalatz.mp3","https://files.erezcraft.com/radio/galei-tzahal.mp3"};
    private static final ThreadPoolExecutor DECODER=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2),r->{var t=new Thread(r,"EREZCRAFT server radio decoder");t.setDaemon(true);return t;},new ThreadPoolExecutor.DiscardOldestPolicy());
    private final byte[] ring=new byte[CAPACITY];private int head,size;
    private boolean buffering=true,played;
    private final int station;
    private volatile boolean closed;
    private volatile String status="connecting";
    private volatile long decodedSamples,underflows,prerollFrames;
    private volatile int connections;
    private volatile String lastFailure="";
    public RadioBuffer(int station){if(station<1||station>2)throw new IllegalArgumentException("Unknown station");this.station=station;DECODER.execute(this::decode);}
    public String status(){return status;}
    public long decodedSamples(){return decodedSamples;}
    public long underflows(){return underflows;}
    public int connections(){return connections;}
    public long prerollFrames(){return prerollFrames;}
    public String lastFailure(){return lastFailure;}
    public synchronized int bufferedBytes(){return size;}
    public synchronized byte[] read(int requested)throws IOException {
        if(requested<0||requested>RATE*2)throw new IOException("Radio read bound");
        if(closed)return null;int n=requested&~1;byte[] out=new byte[n];if(n==0)return out;
        // Keep one second in reserve. A network gap must not turn into alternating tiny fragments.
        if(size<n)buffering=true;
        if(buffering&&size<Math.max(PREROLL,n)){if(played)underflows++;else prerollFrames++;return out;}
        buffering=false;played=true;status="playing";
        for(int i=0;i<n;i++)out[i]=ring[(head+i)%ring.length];head=(head+n)%ring.length;size-=n;notifyAll();return out;
    }
    private synchronized void put(byte[] pcm)throws InterruptedException {
        int at=0;while(at<pcm.length&&!closed){while(size==ring.length&&!closed)wait(250);int n=Math.min(pcm.length-at,ring.length-size);for(int i=0;i<n;i++)ring[(head+size+i)%ring.length]=pcm[at+i];size+=n;at+=n;}
    }
    private void decode(){int backoff=2;
        while(!closed){HttpURLConnection connection=null;
            try{
                URI uri=URI.create(URLS[station]);if(!uri.getScheme().equals("https")||!uri.getHost().equals("files.erezcraft.com"))throw new IOException("Station host rejected");
                connection=(HttpURLConnection)uri.toURL().openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(5000);connection.setReadTimeout(10000);connection.setRequestProperty("User-Agent","EREZCRAFT/1.0");connection.setRequestProperty("Accept","audio/mpeg");
                if(connection.getResponseCode()!=200||!String.valueOf(connection.getContentType()).toLowerCase(java.util.Locale.ROOT).startsWith("audio/mpeg"))throw new IOException("Station response unavailable");
                connections++;var raw=new BufferedInputStream(connection.getInputStream(),8192);
                String interval=connection.getHeaderField("icy-metaint");InputStream input=interval==null?raw:new IcyInput(raw,Integer.parseInt(interval));
                var bits=new Bitstream(input);var decoder=new Decoder();
                try{while(!closed){Header frame=bits.readFrame();if(frame==null)throw new EOFException("Station ended");var samples=(SampleBuffer)decoder.decodeFrame(frame,bits);byte[] mono=mono(samples.getBuffer(),samples.getBufferLength(),samples.getChannelCount(),samples.getSampleFrequency());bits.closeFrame();put(mono);decodedSamples+=mono.length/2;backoff=2;}}
                finally{bits.close();}
            }catch(Exception error){if(!closed){status="reconnecting";Throwable cause=error;for(int i=0;i<8&&cause.getCause()!=null;i++)cause=cause.getCause();lastFailure=cause.getClass().getSimpleName();awaitRetry(backoff);backoff=Math.min(30,backoff*2);}}
            finally{if(connection!=null)connection.disconnect();}
        }
        status="closed";
    }
    private synchronized void awaitRetry(int seconds){
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while(!closed){long remaining=deadline-System.nanoTime();if(remaining<=0)return;
            try{TimeUnit.NANOSECONDS.timedWait(this,remaining);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}}
    }
    public static byte[] mono(short[] input,int length,int channels,int rate){
        if((channels!=1&&channels!=2)||rate<8000||rate>96000||length<0||length>input.length||length>8192)throw new IllegalArgumentException("MP3 PCM bound");
        int frames=length/channels,outFrames=(int)Math.round(frames*(double)RATE/rate);byte[] out=new byte[outFrames*2];
        for(int i=0;i<outFrames;i++){double position=i*(double)rate/RATE;int a=Math.min(frames-1,(int)position),b=Math.min(frames-1,a+1);double f=position-a;int va=0,vb=0;for(int c=0;c<channels;c++){va+=input[a*channels+c];vb+=input[b*channels+c];}int value=(int)Math.round((va*(1-f)+vb*f)/channels);out[2*i]=(byte)value;out[2*i+1]=(byte)(value>>8);}
        return out;
    }
    @Override public synchronized void close(){closed=true;size=0;status="closed";notifyAll();}
    /** ICY blocks are optional; no station metadata is executed or persisted. */
    static final class IcyInput extends FilterInputStream {
        final int interval;int remaining;
        IcyInput(InputStream in,int interval)throws IOException{super(in);if(interval<1||interval>1024*1024)throw new IOException("ICY interval bound");remaining=this.interval=interval;}
        @Override public int read()throws IOException{if(remaining==0){int n=super.read();if(n<0)return -1;int bytes=n*16;while(bytes-->0)if(super.read()<0)return -1;remaining=interval;}int v=super.read();if(v>=0)remaining--;return v;}
        @Override public int read(byte[] b,int off,int len)throws IOException{if(len==0)return 0;if(remaining==0){int first=read();if(first<0)return -1;b[off]=(byte)first;return 1;}int n=super.read(b,off,Math.min(len,remaining));if(n>0)remaining-=n;return n;}
    }
}
