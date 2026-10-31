package pro.erez.interstice.vehicle;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import de.maxhenkel.opus4j.OpusEncoder;

/** One live decoder/encoder per preset. No game code, recordings, microphone or user URLs. */
public final class RadioHub {
 static final Map<Integer,Station> STATIONS=new HashMap<>();
 static final int HISTORY=250,MAX_CLIENTS=20;
 static int clients;
 record Frame(long sequence,long time,byte[] packet){}
 static synchronized Station acquire(int id)throws IOException{
  if(clients>=MAX_CLIENTS)throw new IOException("Listener limit");
  Station s=STATIONS.get(id);if(s==null||s.closed){s=new Station(id);STATIONS.put(id,s);}s.listeners++;clients++;return s;
 }
 static synchronized void release(Station s){s.listeners--;clients--;if(s.listeners==0)s.idleSince=System.nanoTime();}
 static final class Station implements AutoCloseable {
  final int id;final UUID generation=UUID.randomUUID();final long epoch=System.currentTimeMillis();final Frame[] ring=new Frame[HISTORY];final RadioBuffer input;
  volatile long sequence,bytes,lateFrames;volatile boolean closed;int listeners;long idleSince;
  Station(int id){this.id=id;input=new RadioBuffer(id);Thread.ofPlatform().daemon().name("EREZ radio Opus "+id).start(this::produce);}
  void produce(){
   try(var encoder=new OpusEncoder(48000,1,OpusEncoder.Application.AUDIO)){
    long due=System.nanoTime();
    while(!closed){long now=System.nanoTime();if(now<due){LockSupport.parkNanos(due-now);continue;}
     if(now-due>2_000_000_000L)throw new IOException("Audio scheduler stalled");
     // Catch up after short pauses; resetting the deadline would accumulate clock drift.
     if(now-due>200_000_000L)lateFrames++;
     byte[] raw=input.read(1764);if(raw==null)break;short[] pcm=new short[960];
     for(int i=0;i<960;i++){double p=i*882d/960;int a=(int)p,b=Math.min(881,a+1);int va=(short)((raw[a*2]&255)|(raw[a*2+1]<<8)),vb=(short)((raw[b*2]&255)|(raw[b*2+1]<<8));pcm[i]=(short)Math.round(va*(1-(p-a))+vb*(p-a));}
     byte[] packet=encoder.encode(pcm);if(packet.length>1400)throw new IOException("Opus packet bound");
     synchronized(this){long n=sequence++;ring[(int)(n%HISTORY)]=new Frame(n,epoch+n*20,packet);bytes+=packet.length;notifyAll();}
     due+=20_000_000L;
    }
   }catch(Exception error){System.err.println("Station "+id+" stopped: "+error.getClass().getSimpleName());}
   finally{close();}
  }
  synchronized Frame frame(long n)throws InterruptedException,IOException{
   long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
   while(!closed&&n>=sequence){long left=end-System.nanoTime();if(left<=0)throw new IOException("Station stalled");TimeUnit.NANOSECONDS.timedWait(this,left);}
   if(closed||n<sequence-HISTORY)throw new IOException("Listener fell behind");return ring[(int)(n%HISTORY)];
  }
  public synchronized void close(){closed=true;input.close();notifyAll();}
 }
 static void stream(HttpExchange e)throws IOException{
  int id=switch(e.getRequestURI().getPath()){case "/radio/live/1"->1;case "/radio/live/2"->2;default->0;};
  if(!e.getRequestMethod().equals("GET")||e.getRequestURI().getRawQuery()!=null||id==0){e.sendResponseHeaders(404,-1);e.close();return;}
  Station s;try{s=acquire(id);}catch(IOException full){e.sendResponseHeaders(503,-1);e.close();return;}
  try{
   e.getResponseHeaders().set("Content-Type","application/x-erez-radio");e.getResponseHeaders().set("Cache-Control","no-store");e.sendResponseHeaders(200,0);
   var out=new DataOutputStream(e.getResponseBody());out.writeInt(0x45524144);out.writeInt(1);out.writeInt(48000);out.writeInt(960);out.writeLong(System.currentTimeMillis());out.writeLong(s.generation.getMostSignificantBits());out.writeLong(s.generation.getLeastSignificantBits());out.flush();
   long cursor=Math.max(0,s.sequence-50);
   while(!s.closed){Frame f=s.frame(cursor++);out.writeLong(f.sequence);out.writeLong(f.time);out.writeShort(f.packet.length);out.write(f.packet);out.flush();}
  }catch(IOException|InterruptedException disconnected){}finally{e.close();release(s);}
 }
 static synchronized String diagnostics(){
  StringJoiner list=new StringJoiner(",");for(var s:STATIONS.values())list.add("{\"station\":"+s.id+",\"listeners\":"+s.listeners+",\"frames\":"+s.sequence+",\"bytes\":"+s.bytes+",\"input_connections\":"+s.input.connections()+",\"input_underflows\":"+s.input.underflows()+",\"late_frames\":"+s.lateFrames+",\"closed\":"+s.closed+"}");
  return "{\"clients\":"+clients+",\"stations\":["+list+"]}";
 }
 public static void main(String[] args)throws Exception{
  // Twenty long-lived streams, a small bounded accept queue and loopback only.
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",8766),24);
  server.setExecutor(new ThreadPoolExecutor(24,24,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->Thread.ofPlatform().daemon().name("EREZ radio HTTPS").unstarted(r),new ThreadPoolExecutor.AbortPolicy()));
  server.createContext("/radio/live/",RadioHub::stream);
  server.createContext("/health",e->{byte[] b=diagnostics().getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,b.length);try(var o=e.getResponseBody()){o.write(b);}});
  var cleanup=Executors.newSingleThreadScheduledExecutor(r->Thread.ofPlatform().daemon().name("EREZ radio idle").unstarted(r));
  cleanup.scheduleAtFixedRate(()->{synchronized(RadioHub.class){STATIONS.entrySet().removeIf(e->{var s=e.getValue();if(s.closed||s.listeners==0&&System.nanoTime()-s.idleSince>TimeUnit.SECONDS.toNanos(20)){s.close();return true;}return false;});}},5,5,TimeUnit.SECONDS);
  Runtime.getRuntime().addShutdownHook(new Thread(()->{server.stop(0);synchronized(RadioHub.class){for(var s:STATIONS.values())s.close();}}));server.start();System.out.println("EREZ shared radio ready on loopback 8766");
 }
}
