import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;

/** Read-only progress observation, restricted to the disposable native harness. */
public final class NativeObserveAgent {
 static Object field(Object o,String name)throws Exception{Class<?> c=o instanceof Class<?> k?k:o.getClass();while(c!=null){try{var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o instanceof Class<?>?null:o);}catch(NoSuchFieldException e){c=c.getSuperclass();}}throw new NoSuchFieldException(name);}
 static Object call(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
 public static void agentmain(String arg,Instrumentation instrumentation)throws Exception{
  Class<?> probe=Arrays.stream(instrumentation.getAllLoadedClasses()).filter(c->Set.of("pro.erez.ntmprobe.NativeBlastCheck","pro.erez.ntmprobe.NativeNetworkCheck").contains(c.getName())).findFirst().orElseThrow();
  var m=probe.getDeclaredMethod("mc");m.setAccessible(true);Object mc=m.invoke(null);
  Path root=((java.io.File)field(mc,"gameDirectory")).toPath().toAbsolutePath().normalize();
  if(!root.toString().replace('\\','/').contains("/.verification/ntm-native-")||!Files.isRegularFile(root.resolve(".owned-ntm-native")))throw new IllegalStateException("Owned profile required");
  ((Executor)mc).execute(()->{try{if(probe.getName().endsWith("NativeNetworkCheck")){
   var text=new StringBuilder();for(String n:List.of("stage","started","done"))text.append(n).append('=').append(field(probe,n)).append('\n');
   Object screen=field(mc,"screen");text.append("screen=").append(screen==null?null:screen.getClass().getName()).append('\n');
   if(screen!=null){text.append("title=").append(call(call(screen,"getTitle"),"getString")).append('\n');text.append("narration=").append(call(call(screen,"getNarrationMessage"),"getString")).append('\n');try{Object details=field(screen,"details");text.append("reason=").append(call(call(details,"reason"),"getString")).append('\n');}catch(NoSuchFieldException ignored){}}
   text.append("player_present=").append(field(mc,"player")!=null).append('\n');Files.writeString(root.resolve("native-observed.txt"),text);return;
  }Object server=call(mc,"getSingleplayerServer");((Executor)server).execute(()->{try{
   var text=new StringBuilder();for(String n:List.of("stage","round","quiet","done","sawLogic","detonated"))text.append(n).append('=').append(field(probe,n)).append('\n');
   Object logic=field(probe,"logic");text.append("logic_removed=").append(logic==null?null:call(logic,"isRemoved")).append('\n');
   if(logic!=null)for(String n:List.of("tickCount","initialized","radius","explosion"))text.append("logic_").append(n).append('=').append(field(logic,n)).append('\n');
   for(Object rain:(List<?>)field(probe,"rains")){text.append("rain_removed=").append(call(rain,"isRemoved"));for(String n:List.of("pendingChunks","publishedChunks","ticketedChunks","chunksInFlight","waitingRoom","failure")){Object v=field(rain,n);text.append(' ').append(n).append('=').append(v instanceof Collection<?> c?c.size():v instanceof Map<?,?> map?map.size():v);}text.append('\n');}
   Files.writeString(root.resolve("native-observed.txt"),text);
  }catch(Exception e){e.printStackTrace();}});}catch(Exception e){e.printStackTrace();}});
 }
}
