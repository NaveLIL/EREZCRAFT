package pro.erez.interstice.client;

import java.util.*;
import dev.lambdaurora.lambdynlights.api.*;
import dev.lambdaurora.lambdynlights.api.behavior.*;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import pro.erez.interstice.vehicle.*;
import org.joml.Vector3d;
import org.joml.Matrix3d;
import org.joml.Quaterniond;

/** Client-only, bounded to four nearby vehicles. No light blocks or audio packets. */
public final class HummerEffects {
    private static final Map<HummerController,Long> SEEN=new IdentityHashMap<>();
    private static final Map<HummerController,State> ACTIVE=new IdentityHashMap<>();
    private static Object world;private static DynamicLightBehaviorManager manager;
    public static int sources(){return ACTIVE.size();}
    public static double sample(BlockPos p){double value=0;for(var s:ACTIVE.values())value=s.light.lightAtPos(p,value);return value;}
    public static int engineLoops(){int n=0;for(var s:ACTIVE.values()){if(s.idle!=null)n++;if(s.load!=null)n++;}return n;}
    public static void observe(HummerController c){if(c.getLevel()!=null)SEEN.put(c,c.getLevel().getGameTime());}
    public static void tick(){var mc=Minecraft.getInstance();if(world!=mc.level){for(var s:ACTIVE.values())s.end();ACTIVE.clear();SEEN.clear();world=mc.level;}
        if(mc.level==null||mc.player==null)return;var own=HummerClient.vehicle();if(own!=null)observe(own);
        if(manager==null&&(net.neoforged.fml.ModList.get().isLoaded("lambdynlights")||net.neoforged.fml.ModList.get().isLoaded("lambdynlights_runtime")))try{manager=((DynamicLightsContext)Class.forName("dev.lambdaurora.lambdynlights.LambDynLights").getMethod("get").invoke(null)).dynamicLightBehaviorManager();}catch(ReflectiveOperationException e){throw new IllegalStateException("Pinned dynamic-light API changed",e);}
        long time=mc.level.getGameTime();SEEN.entrySet().removeIf(e->e.getKey().isRemoved()||e.getKey().getLevel()!=mc.level||time-e.getValue()>40);
        var near=SEEN.keySet().stream().filter(c->mc.player.distanceToSqr(c.world(0,1,0))<48*48).sorted(Comparator.comparingDouble(c->mc.player.distanceToSqr(c.world(0,1,0)))).limit(4).toList();
        ACTIVE.entrySet().removeIf(e->{if(!near.contains(e.getKey())){e.getValue().end();return true;}return false;});
        for(var c:near)ACTIVE.computeIfAbsent(c,State::new).tick(time);
    }
    private static boolean inside(HummerController c){var p=Minecraft.getInstance().player;return p!=null&&p.getVehicle() instanceof HummerSeatEntity s&&s.matches(c);}
    private static ResourceLocation id(String name){return ResourceLocation.fromNamespaceAndPath("interstice","hummer."+name);}
    private static final class State {
        final HummerController c;final Beam light;Loop idle,load;boolean in,alive=true;float rpm=730;long idleStartedAt,loadStartedAt;
        final float[] last=new float[6],targets=new float[6];boolean initialized;
        State(HummerController c){this.c=c;light=new Beam(c);if(manager!=null)manager.add(light);}
        void tick(long time){boolean cabin=inside(c);var sound=Minecraft.getInstance().getSoundManager();if(cabin!=in){stop();in=cabin;}
            float effort=Math.min(1,Math.abs(c.driveEffort)/7);int gear=Math.min(4,(int)(c.speed/2.5));float desired=730+effort*440+Math.min(1300,Math.max(0,c.speed-gear*2.5f)*450);rpm+=(desired-rpm)*.12f;
            if(c.powered()){if(idle==null||time-idleStartedAt>20&&!sound.isActive(idle)){idle=new Loop(this,"idle",false);sound.play(idle);idleStartedAt=time;}if(load==null||time-loadStartedAt>20&&!sound.isActive(load)){load=new Loop(this,"load",true);sound.play(load);loadStartedAt=time;}}else stop();
            for(int i=0;i<6;i++){if(initialized&&Math.abs(targets[i]-c.target[i])>.5)shot("hinge",i);if(initialized&&Math.abs(last[i]-c.target[i])>.001&&Math.abs(c.progress[i]-c.target[i])<.001)shot("latch",i);last[i]=c.progress[i];targets[i]=c.target[i];}initialized=true;
            if(time%4==0)light.update();
        }
        void shot(String name,int index){var p=c.world(index<4?(index%2==0?-1:1):0,1,index==4?-1.8:index==5?2.2:index<2?-.5:.6);var s=new SimpleSoundInstance(id(name),SoundSource.BLOCKS,name.equals("latch")?.38f:.18f,1,RandomSource.create(),false,0,SoundInstance.Attenuation.LINEAR,inside(c)?0:p.x,inside(c)?0:p.y,inside(c)?0:p.z,inside(c));Minecraft.getInstance().getSoundManager().play(s);}
        void stop(){if(idle!=null){idle.end();Minecraft.getInstance().getSoundManager().stop(idle);idle=null;}if(load!=null){load.end();Minecraft.getInstance().getSoundManager().stop(load);load=null;}}
        void end(){alive=false;stop();light.removed=true;if(manager!=null)manager.remove(light);}
    }
    private static final class Loop extends AbstractTickableSoundInstance {
        final State state;final boolean loaded;
        Loop(State s,String name,boolean loaded){super(SoundEvent.createVariableRangeEvent(id(name)),SoundSource.BLOCKS,RandomSource.create());state=s;this.loaded=loaded;looping=true;delay=0;tick();}
        public boolean canStartSilent(){return true;}void end(){stop();}
        @Override public void tick(){if(!state.alive||state.c.isRemoved()||!state.c.powered()){stop();return;}var p=state.c.world(0,.85,-1.5);relative=inside(state.c);x=relative?0:p.x;y=relative?0:p.y;z=relative?0:p.z;float effort=Math.min(1,Math.abs(state.c.driveEffort)/7);pitch=Math.clamp(state.rpm/(loaded?1300:820),.75f,1.75f);volume=loaded?.30f*effort:.32f*(1-.4f*effort);}
    }
    private record Field(Vector3d origin,Matrix3d inverse,AABB bounds,boolean on,double[] ranges){}
    private static final class Beam implements DynamicLightBehavior {
        final HummerController c;volatile Field field=new Field(new Vector3d(),new Matrix3d(),new AABB(0,0,0,0,0,0),false,new double[18]);volatile boolean removed;long revision,seen;
        Beam(HummerController c){this.c=c;update();}
        void update(){var body=c.body();if(body==null)return;var o=c.origin();var origin=body.logicalPose().transformPosition(new Vector3d(o.getX(),o.getY(),o.getZ()));var inverse=new Quaterniond(body.logicalPose().orientation()).conjugate().get(new Matrix3d());boolean on=c.powered()&&c.lights&&c.progress[4]<.02;var old=field;
            double rotation=0;if(old!=null)for(int row=0;row<3;row++)for(int col=0;col<3;col++)rotation=Math.max(rotation,Math.abs(old.inverse.get(row,col)-inverse.get(row,col)));
            if(old!=null&&old.on==on&&old.origin.distanceSquared(origin)<.0225&&rotation<.005&&c.getLevel().getGameTime()%20!=0)return;
            double[] ranges=new double[18];Arrays.fill(ranges,22);
            if(on)for(int side=0;side<2;side++)for(int i=0;i<9;i++){double yaw=(i%3-1)*.23,pitch=(i/3-1)*.12;var from=c.world(side==0?-.72:.72,.94,-2.27);var to=c.world((side==0?-.72:.72)+Math.sin(yaw)*22,.94+(-.045+pitch)*22,-2.27-Math.cos(yaw)*22);var cast=new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,net.minecraft.world.phys.shapes.CollisionContext.empty());((ClipContextExtension)cast).sable$setIgnoredSubLevel(body);var hit=c.getLevel().clip(cast);if(hit.getType()!=HitResult.Type.MISS)ranges[side*9+i]=from.distanceTo(hit.getLocation())+.7;}
            AABB bounds=null;for(double x:new double[]{-7,7})for(double y:new double[]{-3,5})for(double z:new double[]{-25,0}){var p=c.world(x,y,z);var b=new AABB(p,p);bounds=bounds==null?b:bounds.minmax(b);}field=new Field(origin,inverse,bounds,on,ranges);revision++;
        }
        @Override public double lightAtPos(BlockPos pos,double previous){var f=field;if(f==null||!f.on||removed)return previous;var p=new Vector3d(pos.getX()+.5-f.origin.x,pos.getY()+.5-f.origin.y,pos.getZ()+.5-f.origin.z);f.inverse.transform(p);double best=0;
            for(int side=0;side<2;side++){double x=p.x-(side==0?-.72:.72),d=-p.z-2.27,y=p.y-.94;if(d<-.1||d>22)continue;double horizontal=.22+d*.255,vertical=.18+d*.145;double edge=Math.max(Math.abs(x)/horizontal,Math.abs(y+d*.045)/vertical);if(edge>=1)continue;int column=Math.clamp((int)Math.round(x/Math.max(.1,d)/.23)+1,0,2),row=Math.clamp((int)Math.round((y/Math.max(.1,d)+.045)/.12)+1,0,2);if(Math.sqrt(x*x+y*y+d*d)>f.ranges[side*9+row*3+column])continue;best=Math.max(best,(15-d*.59)*Math.min(1,(1-edge)*3));}
            return Math.max(previous,best);
        }
        @Override public BoundingBox getBoundingBox(){var b=field.bounds;return new BoundingBox((int)Math.floor(b.minX),(int)Math.floor(b.minY),(int)Math.floor(b.minZ),(int)Math.ceil(b.maxX),(int)Math.ceil(b.maxY),(int)Math.ceil(b.maxZ));}
        @Override public boolean hasChanged(){if(seen==revision)return false;seen=revision;return true;}
        @Override public boolean isRemoved(){return removed||c.isRemoved();}
    }
    private HummerEffects(){}
}
