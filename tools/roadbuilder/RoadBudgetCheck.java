import net.minecraft.server.MinecraftServer;
import pro.erez.interstice.vehicle.RoadBudget;

/** Compile against a minimal tick-counter fixture, never against the game runtime. */
public final class RoadBudgetCheck {
    public static void main(String[] args)throws Exception{
        var server=new MinecraftServer();var jobs=new Object[]{new Object(),new Object(),new Object()};int[] turns=new int[3];
        for(int tick=1;tick<=120;tick++){
            server.tick=tick;int grants=0;
            for(int i=0;i<3;i++)if(RoadBudget.begin(server,jobs[i])){
                grants++;turns[i]++;int writes=0;while(RoadBudget.write(server)){if(++writes>48)throw new AssertionError("Global write cap");}
                RoadBudget.end(server,jobs[i]);
            }
            if(grants>1)throw new AssertionError("More than one builder slice per tick");
        }
        for(int turnsForJob:turns)if(turnsForJob<38||turnsForJob>42)throw new AssertionError("Starved builder "+java.util.Arrays.toString(turns));
        var solo=new MinecraftServer();var job=new Object();solo.tick=1;
        if(!RoadBudget.begin(solo,job))throw new AssertionError("Initial slice");RoadBudget.end(solo,job);
        Thread.sleep(8);
        if(!RoadBudget.begin(solo,job)||!RoadBudget.available(solo))throw new AssertionError("Unrelated server work consumed road budget");
        Thread.sleep(4);
        if(RoadBudget.available(solo))throw new AssertionError("Elapsed construction slice ignored");RoadBudget.end(solo,job);
        server.tick=130;var fresh=new Object();
        if(!RoadBudget.begin(server,fresh))throw new AssertionError("Old jobs retained after expiry");RoadBudget.end(server,fresh);
        System.out.println("ROAD_BUDGET_PASS turns="+java.util.Arrays.toString(turns)+" cap=48 idle_excluded=true expired_jobs_removed=true");
    }
}
