import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import java.time.Instant;
import jdk.jfr.consumer.*;

/** Streaming analysis avoids expanding hundreds of thousands of parked threads into JSON. */
public final class JfrSummary {
    static final Map<String,Long> execution=new HashMap<>(),server=new HashMap<>(),render=new HashMap<>(),hbm=new HashMap<>();
    static final PriorityQueue<JsonObject> waits=new PriorityQueue<>(Comparator.comparingLong(v->v.get("duration_ns").getAsLong()));
    static final PriorityQueue<JsonObject> gc=new PriorityQueue<>(Comparator.comparingLong(v->v.get("duration_ns").getAsLong()));
    static final PriorityQueue<JsonObject> io=new PriorityQueue<>(Comparator.comparingLong(v->v.get("duration_ns").getAsLong()));
    static void add(Map<String,Long> m,String s){m.merge(s,1L,Long::sum);}
    static void keep(PriorityQueue<JsonObject> q,JsonObject row){q.add(row);if(q.size()>20)q.poll();}
    static JsonArray top(Map<String,Long> m,int limit){var out=new JsonArray();m.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(limit).forEach(e->{var row=new JsonObject();row.addProperty("method",e.getKey());row.addProperty("samples",e.getValue());out.add(row);});return out;}
    static JsonArray rows(PriorityQueue<JsonObject> q){var out=new JsonArray();q.stream().sorted(Comparator.comparingLong((JsonObject v)->v.get("duration_ns").getAsLong()).reversed()).forEach(out::add);return out;}
    public static void main(String[] args)throws Exception{
        long events=0,executionSamples=0,allocationStalls=0,stallNs=0;
        boolean peak=args.length==3&&args[2].equals("peak");
        boolean framePeak=args.length==3&&args[2].equals("framepeak");
        Instant first=null;long window=args.length==3&&!peak&&!framePeak?Long.parseLong(args[2]):Long.MAX_VALUE;
        Instant from=args.length>3?Instant.parse(args[2]):Instant.MIN;
        Instant until=args.length>3?Instant.parse(args[3]):Instant.MAX;
        if(peak){long maximum=0;try(var rec=new RecordingFile(Path.of(args[0]))){while(rec.hasMoreEvents()){var e=rec.readEvent();if(e.getEventType().getName().equals("erez.NtmTick")&&e.getDuration().toNanos()>maximum){maximum=e.getDuration().toNanos();from=e.getStartTime();until=e.getEndTime();}}}if(maximum==0)throw new IllegalStateException("Missing probe tick event");}
        if(framePeak){long maximum=0;try(var rec=new RecordingFile(Path.of(args[0]))){while(rec.hasMoreEvents()){var e=rec.readEvent();if(e.getEventType().getName().equals("erez.NtmFrameInterval")&&e.getInt("stage")==4&&e.getDuration().toNanos()>maximum){maximum=e.getDuration().toNanos();from=e.getStartTime();until=e.getEndTime();}}}if(maximum==0)throw new IllegalStateException("Missing actual detonation frame event");}
        try(var recording=new RecordingFile(Path.of(args[0]))){while(recording.hasMoreEvents()){
            var e=recording.readEvent();events++;var type=e.getEventType().getName();
            if(first==null)first=e.getStartTime();
            if(e.getStartTime().isBefore(from)||e.getStartTime().isAfter(until))continue;
            if(window!=Long.MAX_VALUE&&e.getStartTime().isAfter(first.plusSeconds(window)))continue;
            if(!Set.of("jdk.ExecutionSample","jdk.NativeMethodSample","jdk.ThreadPark","jdk.JavaMonitorEnter","jdk.GCPhasePause","jdk.GarbageCollection","jdk.ZAllocationStall","jdk.FileRead","jdk.FileWrite","jdk.FileForce").contains(type))continue;
            boolean sample=type.equals("jdk.ExecutionSample")||type.equals("jdk.NativeMethodSample");
            var thread=sample?e.getThread("sampledThread"):e.getThread();var threadName=thread==null?"?":thread.getJavaName();
            var stack=e.getStackTrace();var names=new ArrayList<String>();
            if(stack!=null)for(var frame:stack.getFrames()){var method=frame.getMethod();names.add(method.getType().getName().replace('/','.')+"."+method.getName());}
            if(sample){
                executionSamples++;if(!names.isEmpty())add(execution,threadName+" | "+names.getFirst());
                for(var name:new HashSet<>(names)){if(threadName.equals("Server thread"))add(server,name);if(threadName.equals("Render thread"))add(render,name);if(name.startsWith("com.hbm.")||name.startsWith("pro.erez.ntmcompat."))add(hbm,threadName+" | "+name);}
            }else{
                var row=new JsonObject();row.addProperty("type",type);row.addProperty("thread",threadName);row.addProperty("time",e.getStartTime().toString());row.addProperty("duration_ns",e.getDuration().toNanos());
                if(e.hasField("cause"))row.addProperty("cause",e.getString("cause"));
                var trace=new JsonArray();names.stream().limit(12).forEach(trace::add);row.add("stack",trace);
                if(type.equals("jdk.ZAllocationStall")){allocationStalls++;stallNs+=e.getDuration().toNanos();}
                if(type.startsWith("jdk.File"))keep(io,row);
                else if(type.equals("jdk.ZAllocationStall")||type.equals("jdk.GarbageCollection")||type.equals("jdk.GCPhasePause"))keep(gc,row);
                else if(threadName.equals("Server thread")||threadName.equals("Render thread"))keep(waits,row);
            }
        }}
        var result=new JsonObject();result.addProperty("events",events);result.addProperty("execution_samples",executionSamples);result.addProperty("allocation_stalls",allocationStalls);result.addProperty("allocation_stall_thread_seconds",stallNs/1e9);
        result.addProperty("first_event_time",first.toString());if(window!=Long.MAX_VALUE)result.addProperty("first_seconds_only",window);
        if(args.length>3||peak||framePeak){result.addProperty("from",from.toString());result.addProperty("until",until.toString());}
        result.addProperty("recording_sha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(args[0])))));
        result.add("top_execution",top(execution,25));result.add("server_inclusive",top(server,35));result.add("render_inclusive",top(render,45));result.add("hbm_inclusive",top(hbm,30));result.add("largest_gc_events",rows(gc));result.add("server_and_render_waits",rows(waits));result.add("largest_io_events",rows(io));
        Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(result));System.out.println("JFR_STREAMED "+events+" events, "+executionSamples+" execution samples, "+allocationStalls+" allocation stalls");
    }
}
