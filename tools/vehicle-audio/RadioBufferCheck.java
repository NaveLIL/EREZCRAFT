package pro.erez.interstice.vehicle;

import java.lang.reflect.*;
import java.util.*;

/** Exercise startup, a short gap, recovery, retry notifications and shutdown. No PCM is saved. */
public final class RadioBufferCheck {
 static void require(boolean ok){if(!ok)throw new AssertionError();}
 static void field(RadioBuffer b,String name,Object value)throws Exception{var f=RadioBuffer.class.getDeclaredField(name);f.setAccessible(true);f.set(b,value);}
 public static void main(String[] ignored)throws Exception{
  var put=RadioBuffer.class.getDeclaredMethod("put",byte[].class);put.setAccessible(true);
  var retry=RadioBuffer.class.getDeclaredMethod("awaitRetry",int.class);retry.setAccessible(true);
  try(var b=new RadioBuffer(1)){
   synchronized(b){
    field(b,"head",0);field(b,"size",0);field(b,"buffering",true);field(b,"played",false);
    byte[] half=new byte[44100];Arrays.fill(half,(byte)7);put.invoke(b,(Object)half);
    require(Arrays.equals(b.read(1764),new byte[1764]));require(b.bufferedBytes()==44100);require(b.underflows()==0);
    put.invoke(b,(Object)half);require(b.read(1764)[0]==7);require(b.bufferedBytes()==88200-1764);
    for(int i=1;i<50;i++)require(b.read(1764)[0]==7);
    require(b.bufferedBytes()==0);require(b.read(1764)[0]==0);require(b.underflows()==1);
    put.invoke(b,(Object)half);require(b.read(1764)[0]==0);require(b.bufferedBytes()==44100);
    put.invoke(b,(Object)half);require(b.read(1764)[0]==7);
    try{b.read(88202);throw new AssertionError();}catch(java.io.IOException expected){}
    long start=System.nanoTime();b.close();require(b.read(1764)==null);require(System.nanoTime()-start<50_000_000L);
   }
  }
  try(var b=new RadioBuffer(1)){
   long start=System.nanoTime();var thread=new Thread(()->{try{retry.invoke(b,2);}catch(Exception e){throw new RuntimeException(e);}});thread.start();
   // read() wakes the producer every 20ms; it must not cancel reconnect backoff.
   while(thread.isAlive()){b.read(1764);Thread.sleep(20);}require(System.nanoTime()-start>=1_950_000_000L);
   var cancel=new Thread(()->{try{retry.invoke(b,30);}catch(Exception e){throw new RuntimeException(e);}});cancel.start();Thread.sleep(30);start=System.nanoTime();b.close();cancel.join(500);require(!cancel.isAlive());require(System.nanoTime()-start<100_000_000L);
  }
  System.out.println("{\"passed\":true,\"preroll_and_recovery\":true,\"nonblocking_reads_and_close\":true,\"retry_survives_audio_notifications\":true,\"shutdown_wakes_retry\":true,\"recorded\":false}");
 }
}
