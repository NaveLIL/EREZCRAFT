package pro.erez.createcompat;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
/** Only source positions are protected; unrelated or overwritten containers keep normal drops. */
public final class TransferScope {
 private record Frame(ServerLevel source,Iterable<BlockPos> positions){}
 private static final ThreadLocal<ArrayDeque<Frame>> FRAMES=new ThreadLocal<>();
 public static boolean active(Level level,BlockPos pos){
  var frames=FRAMES.get();if(frames==null)return false;
  for(var frame:frames)if(frame.source==level)for(var sourcePos:frame.positions)if(sourcePos.equals(pos))return true;
  return false;
 }
 public static void enter(ServerLevel source,Iterable<BlockPos> positions){var frames=FRAMES.get();if(frames==null){frames=new ArrayDeque<>();FRAMES.set(frames);}frames.push(new Frame(source,positions));}
 public static void leave(){var frames=FRAMES.get();if(frames==null||frames.isEmpty())throw new IllegalStateException("Unbalanced block transfer");frames.pop();if(frames.isEmpty())FRAMES.remove();}
 private TransferScope(){}
}
