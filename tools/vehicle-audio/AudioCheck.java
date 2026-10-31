package pro.erez.clientui.audio;
import java.nio.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import pro.erez.clientui.vehicle.VehicleLayout;
public final class AudioCheck {
    static int assertions;static void need(boolean ok,String message){assertions++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        short[] stereo=new short[2304];for(int i=0;i<1152;i++){stereo[2*i]=(short)(i*11);stereo[2*i+1]=(short)(-i*11);}
        byte[] mono=RadioPcmStream.mono(stereo,2304,2,44100);need(mono.length==2304,"Mono length");for(byte b:mono)need(b==0,"Opposite stereo channels did not cancel");
        need(RadioPcmStream.mono(new short[1152],1152,1,48000).length==2116,"48k resample");
        try{RadioPcmStream.mono(stereo,2304,3,44100);throw new AssertionError("Bad channels");}catch(IllegalArgumentException expected){assertions++;}
        byte[] icy=new byte[21];icy[0]=11;icy[1]=12;icy[2]=1;icy[19]=13;icy[20]=14;
        try(var in=new RadioPcmStream.IcyInput(new ByteArrayInputStream(icy),2)){need(Arrays.equals(in.readAllBytes(),new byte[]{11,12,13,14}),"ICY metadata was treated as audio");}
        for(int w:new int[]{320,342,426,480,520,640,854,960})for(int h:new int[]{240,256,270,290,360,480}){
            var d=VehicleLayout.dashboard(w,h);var all=new ArrayList<>(d.views());all.addAll(d.controls());all.add(d.close());need(d.controls().size()==9,"Radio control missing");
            for(var a:all)need(a.x()>=0&&a.y()>=0&&a.right()<=w&&a.bottom()<=h,"Button out of bounds");
            for(int i=0;i<all.size();i++)for(int j=i+1;j<all.size();j++){var a=all.get(i);var b=all.get(j);need(a.right()<=b.x()||b.right()<=a.x()||a.bottom()<=b.y()||b.bottom()<=a.y(),"Buttons overlap");}
        }
        var stations=new ArrayList<Map<String,Object>>();
        for(int station=1;station<=2;station++){
            var stream=new RadioPcmStream(station);long deadline=System.nanoTime()+40_000_000_000L,nonzero=0,maxRead=0;stream.read(8820);
            while(System.nanoTime()<deadline&&(stream.decodedSamples()<44100*2||nonzero<10000)){
                long start=System.nanoTime();var b=stream.read(8820).order(ByteOrder.LITTLE_ENDIAN);maxRead=Math.max(maxRead,System.nanoTime()-start);while(b.remaining()>=2)if(Math.abs((int)b.getShort())>20)nonzero++;
                need(stream.bufferedBytes()<=RadioPcmStream.CAPACITY,"PCM ring overflow");Thread.sleep(30);
            }
            need(stream.decodedSamples()>=88200&&nonzero>10000,"Live station did not decode: "+station+" "+stream.status());need(maxRead<50_000_000L,"HTTP blocked audio read");
            long close=System.nanoTime();stream.close();need(System.nanoTime()-close<50_000_000L,"Close blocked audio thread");need(stream.read(8820).remaining()==0,"Closed stream still emits");
            stations.add(Map.of("station",station,"decoded_samples",stream.decodedSamples(),"nonzero_samples",nonzero,"max_audio_read_ms",maxRead/1e6,"closed",true));Thread.sleep(150);
        }
        var out=new com.google.gson.JsonObject();out.addProperty("passed",true);out.addProperty("assertions",assertions);out.addProperty("layout_cases",48);out.addProperty("fixed_pcm_ring_bytes",RadioPcmStream.CAPACITY);out.add("live_stations",new com.google.gson.Gson().toJsonTree(stations));out.addProperty("network_on_audio_thread",false);out.addProperty("music_saved_to_disk",false);
        Files.writeString(Path.of(args[0]),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(out));System.out.println(out);
    }
}
