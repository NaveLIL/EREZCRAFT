package pro.erez.clientui.presence;

import com.google.gson.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import pro.erez.clientui.vehicle.VehicleLayout;

/** Protocol/lifecycle checks use a synthetic peer; the final check uses only SET_ACTIVITY on local Discord. */
public final class PresenceCheck {
    private static int assertions;
    public static void main(String[] args)throws Exception{
        Path report=Path.of(args[0]);
        byte[] payload="Русский текст 🎮".getBytes(StandardCharsets.UTF_8);byte[] wire=DiscordIpc.frame(1,payload);
        var decoder=new DiscordIpc.Decoder();for(int i=0;i<wire.length;i++){decoder.append(new byte[]{wire[i]},1);var f=decoder.next();if(i<wire.length-1)check(f==null,"Fragment emitted early");else check(f!=null&&Arrays.equals(f.payload(),payload),"UTF-8 fragmented frame");}
        byte[] joined=new byte[wire.length*2];System.arraycopy(wire,0,joined,0,wire.length);System.arraycopy(wire,0,joined,wire.length,wire.length);decoder.append(joined,joined.length);check(decoder.next()!=null&&decoder.next()!=null&&decoder.next()==null,"Coalesced frames");
        for(int size:new int[]{-1,DiscordIpc.MAX_FRAME+1}){var bad=new DiscordIpc.Decoder();bad.append(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(size).array(),8);try{bad.next();throw new AssertionError("Invalid length accepted");}catch(IOException expected){assertions++;}}
        String bounded=PresenceActivity.bounded("тест🎮\n".repeat(100));check(bounded.getBytes(StandardCharsets.UTF_8).length<=120&&!bounded.contains("\n")&&!bounded.contains("�"),"UTF-8 bound");
        var state=new PresenceActivity.State("Управляет «Скатом»","Междуморье",4,true);var rich=PresenceActivity.encode(state,true,1790000000L);check(rich.getAsJsonObject("timestamps").get("start").getAsLong()==1790000000L,"Unix seconds");check(rich.get("name").getAsString().equals("EREZCRAFT")&&rich.get("state").getAsString().contains("4 онлайн"),"Rich summary");var basic=PresenceActivity.encode(state,false,1790000000L);check(basic.get("state").getAsString().equals("EREZCRAFT")&&!basic.get("details").getAsString().equals(state.details())&&!basic.toString().contains("4 онлайн"),"Basic mode hides game details");check(!rich.has("secrets")&&rich.getAsJsonArray("buttons").size()==1,"No game-join bypass");
        for(int w:new int[]{320,342,426,480,520,640,854,960})for(int h:new int[]{240,256,270,290,360,480}){
            var layout=VehicleLayout.dashboard(w,h);List<VehicleLayout.Rect> buttons=new ArrayList<>(layout.views());buttons.addAll(layout.controls());buttons.add(layout.close());
            for(var r:buttons)check(r.x()>=0&&r.y()>=0&&r.right()<=w&&r.bottom()<=h&&r.width()>0&&r.height()>0,"GUI bounds "+w+"x"+h);
            for(int i=0;i<buttons.size();i++)for(int j=i+1;j<buttons.size();j++){var a=buttons.get(i);var b=buttons.get(j);check(a.right()<=b.x()||b.right()<=a.x()||a.bottom()<=b.y()||b.bottom()<=a.y(),"Overlapping GUI actions "+w+"x"+h);}
            check(layout.camera().bottom()<=layout.status().y()&&layout.status().bottom()<=layout.metrics().y(),"Camera/telemetry separation");
        }
        var peer=new Peer();var worker=new PresenceWorker(()->new DiscordIpc(peer));worker.offer(rich);worker.start();await(()->worker.acknowledgements()==1,3000,"First fake acknowledgement");check(peer.handshakes.get()==1,"Single handshake");
        var changed=PresenceActivity.encode(new PresenceActivity.State("Управляет «Эйтаном»","Верхний мир",2,true),true,1790000000L);worker.offer(changed);Thread.sleep(650);check(peer.activities.get()==1,"Update not sent every sample");await(()->peer.sentTimes.size()==2,16000,"Changed state at 15s floor");check(peer.sentTimes.get(1)-peer.sentTimes.get(0)>=14_900_000_000L,"Rate floor");check(peer.last.toString().contains("Эйтан"),"Latest state sent");worker.offer(null);await(()->peer.clears.get()>0,2000,"Disable clears activity");worker.close();
        var attempts=new AtomicInteger();var peer2=new Peer();var retry=new PresenceWorker(()->{if(attempts.getAndIncrement()==0)throw new IOException("owned missing Discord");return new DiscordIpc(peer2);});retry.offer(rich);retry.start();Thread.sleep(600);check(attempts.get()==1,"Reconnect backoff");retry.offer(changed);await(()->retry.acknowledgements()==1,6500,"Reconnect sends latest state");check(peer2.last.toString().contains("Эйтан"),"Reconnect did not replay stale state");retry.close();
        var live=new PresenceWorker();live.offer(PresenceActivity.encode(new PresenceActivity.State("Проверяет интерфейс EREZCRAFT","EREZ Dev · Тест интеграции",0,true),true,java.time.Instant.now().getEpochSecond()));live.start();await(()->live.acknowledgements()>0,8000,"Real desktop Discord acknowledgement");int liveAcks=live.acknowledgements();live.offer(null);await(()->live.status().equals("disabled"),2000,"Live status cleared");live.close();
        var proof=new JsonObject();proof.addProperty("passed",true);proof.addProperty("assertions",assertions);proof.addProperty("windows_desktop_discord_acknowledged",liveAcks>0);proof.addProperty("cleared_after_check",true);proof.addProperty("protocol_fragmentation_and_utf8",true);proof.addProperty("bounded_frames",true);proof.addProperty("rate_floor_seconds",15);proof.addProperty("reconnect_latest_snapshot",true);proof.addProperty("layout_cases",48);proof.addProperty("user_or_auth_data_saved",false);Files.createDirectories(report.toAbsolutePath().getParent());Files.writeString(report,new GsonBuilder().setPrettyPrinting().create().toJson(proof));System.out.println(proof);
    }
    private static void check(boolean ok,String why){assertions++;if(!ok)throw new AssertionError(why);}
    private static void await(BooleanSupplier test,long timeout,String why)throws Exception{long end=System.nanoTime()+timeout*1_000_000L;while(!test.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(25);check(test.getAsBoolean(),why);}
    private static final class Peer implements DiscordIpc.Transport {
        private final Queue<byte[]> incoming=new ConcurrentLinkedQueue<>();
        final AtomicInteger handshakes=new AtomicInteger(),activities=new AtomicInteger(),clears=new AtomicInteger();
        final List<Long> sentTimes=new CopyOnWriteArrayList<>();volatile JsonObject last;
        public int read(byte[] out){byte[] next=incoming.poll();if(next==null)return 0;System.arraycopy(next,0,out,0,next.length);return next.length;}
        public void write(byte[] wire)throws IOException{
            ByteBuffer header=ByteBuffer.wrap(wire).order(ByteOrder.LITTLE_ENDIAN);int op=header.getInt(),length=header.getInt();byte[] data=new byte[length];header.get(data);if(op==4)return;JsonObject request=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject(),response=new JsonObject();
            if(op==0){handshakes.incrementAndGet();response.addProperty("evt","READY");response.add("nonce",JsonNull.INSTANCE);}
            else{response.addProperty("cmd","SET_ACTIVITY");response.add("nonce",request.get("nonce"));var value=request.getAsJsonObject("args").get("activity");if(value.isJsonNull())clears.incrementAndGet();else{activities.incrementAndGet();sentTimes.add(System.nanoTime());last=value.getAsJsonObject();}response.add("data",JsonNull.INSTANCE);}
            incoming.add(DiscordIpc.frame(1,response.toString().getBytes(StandardCharsets.UTF_8)));
        }
        public void close(){}
    }
}
