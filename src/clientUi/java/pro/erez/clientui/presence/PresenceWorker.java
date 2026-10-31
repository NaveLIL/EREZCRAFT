package pro.erez.clientui.presence;

import com.google.gson.*;
import java.io.*;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/** One daemon, latest-state mailbox, 15s update floor and exponential reconnect backoff. */
public final class PresenceWorker implements AutoCloseable,Runnable {
    public interface Connector {DiscordIpc connect()throws IOException;}
    private final Connector connector;
    private final AtomicReference<JsonObject> desired=new AtomicReference<>();
    private final long pid=ProcessHandle.current().pid();
    private final Thread thread;
    private volatile boolean stopped;
    private volatile DiscordIpc active;
    private volatile String status="waiting";
    private volatile int acknowledgements,connections;
    private volatile JsonObject acknowledgedActivity;
    public PresenceWorker(){this(DiscordIpc::connect);}
    public PresenceWorker(Connector connector){this.connector=connector;thread=new Thread(this,"EREZCRAFT Discord presence");thread.setDaemon(true);}
    public void start(){thread.start();}
    public void offer(JsonObject activity){desired.set(activity==null?null:activity.deepCopy());}
    public String status(){return status;}
    public int acknowledgements(){return acknowledgements;}
    public int connections(){return connections;}
    public JsonObject acknowledgedActivity(){var value=acknowledgedActivity;return value==null?null:value.deepCopy();}
    @Override public void run(){
        long retryAt=0;int backoff=5;
        while(!stopped){
            if(desired.get()==null){disconnect(true);status="disabled";pause(250);continue;}
            if(System.nanoTime()<retryAt){pause(250);continue;}
            try(DiscordIpc ipc=connector.connect()){
                active=ipc;status="connecting";ipc.handshake();long readyDeadline=System.nanoTime()+5_000_000_000L;
                boolean ready=false;String lastSent=null,pending=null;long nextSend=0,ackDeadline=0;
                while(!stopped&&desired.get()!=null){
                    for(int n=0;n<32;n++){
                        DiscordIpc.Frame frame=ipc.poll();if(frame==null)break;
                        if(frame.opcode()==3){ipc.send(4,frame.payload());continue;}
                        if(frame.opcode()==2)throw new EOFException("Discord closed IPC");
                        if(frame.opcode()==4)continue;
                        if(frame.opcode()!=1)throw new IOException("Unexpected Discord opcode");
                        JsonObject response=JsonParser.parseString(new String(frame.payload(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                        String event=response.has("evt")&&!response.get("evt").isJsonNull()?response.get("evt").getAsString():"";
                        if(event.equals("ERROR"))throw new IOException("Discord rejected activity");
                        if(event.equals("READY")&&!ready){ready=true;connections++;backoff=5;status="ready";}
                        if(pending!=null&&response.has("nonce")&&!response.get("nonce").isJsonNull()&&pending.equals(response.get("nonce").getAsString())&&response.has("cmd")&&response.get("cmd").getAsString().equals("SET_ACTIVITY")){pending=null;acknowledgements++;acknowledgedActivity=JsonParser.parseString(lastSent).getAsJsonObject();status="active";}
                    }
                    long now=System.nanoTime();
                    if(!ready&&now>readyDeadline)throw new IOException("Discord handshake timeout");
                    if(pending!=null&&now>ackDeadline)throw new IOException("Discord acknowledgement timeout");
                    JsonObject wanted=desired.get();
                    if(ready&&wanted!=null&&pending==null&&now>=nextSend&&!wanted.toString().equals(lastSent)){
                        pending="erez-"+acknowledgements+"-"+now;ipc.activity(wanted,pending,pid);lastSent=wanted.toString();nextSend=now+15_000_000_000L;ackDeadline=now+5_000_000_000L;
                    }
                    pause(100);
                }
                disconnect(true);
            }catch(Exception|LinkageError error){disconnect(false);status="unavailable";retryAt=System.nanoTime()+backoff*1_000_000_000L;backoff=Math.min(60,backoff*2);}
        }
        disconnect(true);status="closed";
    }
    private void pause(long millis){try{Thread.sleep(millis);}catch(InterruptedException ignored){}}
    private void disconnect(boolean clear){
        DiscordIpc ipc=active;active=null;if(ipc==null)return;
        try{if(clear)ipc.activity(null,"erez-clear",pid);}catch(IOException ignored){}
        try{ipc.close();}catch(IOException ignored){}
    }
    @Override public void close(){stopped=true;disconnect(true);thread.interrupt();}
}
