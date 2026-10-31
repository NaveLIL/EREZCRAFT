package pro.erez.clientui.audio;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import pro.erez.clientui.ClientUi;
import pro.erez.interstice.vehicle.*;

/** Observe controllers, not mesh blocks. Four nearby vehicles and one radio stream at most. */
public final class VehicleAudio {
    private static final Map<EitanController,Long> SEEN=new IdentityHashMap<>();
    private static final Map<EitanController,State> ACTIVE=new IdentityHashMap<>();
    private static RadioSound radio;private static net.minecraft.client.multiplayer.ClientLevel level;
    public static long loopsStarted,oneShots;public static int maxActive;
    public static void observe(EitanController c){var mc=Minecraft.getInstance();if(c.getLevel()!=null&&c.getLevel()==mc.level){DirectRadio.observe(c);if(SEEN.size()<64||SEEN.containsKey(c))SEEN.put(c,mc.level.getGameTime());}}
    public static boolean hosted(EitanController c){return c.radioHosted&&net.neoforged.fml.ModList.get().isLoaded("voicechat");}
    public static String radioStatus(){var c=pro.erez.interstice.client.EitanClient.vehicle();return c!=null&&hosted(c)?VoiceRadioClient.status():radio==null?"off":radio.stream.status();}
    public static long radioSamples(){return radio==null?0:radio.stream.decodedSamples();}
    public static int activeVehicles(){return ACTIVE.size();}
    public static boolean radioPlaying(){return radio!=null&&Minecraft.getInstance().getSoundManager().isActive(radio);}
    public static boolean centeredRadio(){return radio!=null&&radio.isRelative()&&radio.getX()==0&&radio.getZ()==0;}
    public static int soundingLoops(){int n=0;for(var s:ACTIVE.values())for(var loop:new Loop[]{s.idle,s.driving,s.tyres,s.hydraulic})if(loop!=null&&Minecraft.getInstance().getSoundManager().isActive(loop))n++;return n;}
    public static float audioRpm(EitanController c){var s=ACTIVE.get(c);return s==null?0:s.rpm;}
    public static boolean centeredInterior(EitanController c){var s=ACTIVE.get(c);return s!=null&&s.idle!=null&&s.idle.isRelative()&&s.idle.getX()==0&&s.idle.getZ()==0;}
    public static void tick(){
        var mc=Minecraft.getInstance();if(mc.level!=level){reset();level=mc.level;}
        if(mc.level==null||mc.player==null||!ClientUi.SPEC.isLoaded())return;
        if(net.neoforged.fml.ModList.get().isLoaded("voicechat"))VoiceRadioClient.tick();
        long tick=mc.level.getGameTime();SEEN.entrySet().removeIf(e->e.getKey().isRemoved()||e.getKey().getLevel()!=mc.level||tick-e.getValue()>40);
        var nearby=SEEN.keySet().stream().filter(c->mc.player.distanceToSqr(c.world(0,1,0))<48*48).sorted(Comparator.comparingDouble(c->mc.player.distanceToSqr(c.world(0,1,0)))).limit(4).toList();
        boolean effects=ClientUi.VEHICLE_SOUNDS.get()&&ClientUi.VEHICLE_SOUND_VOLUME.get()>0;
        ACTIVE.entrySet().removeIf(e->{if(!effects||!nearby.contains(e.getKey())){e.getValue().end();return true;}return false;});
        if(effects)for(var c:nearby)ACTIVE.computeIfAbsent(c,State::new).update();maxActive=Math.max(maxActive,ACTIVE.size());
        EitanController choice=null;
        boolean allowed=ClientUi.VEHICLE_RADIO.get()&&ClientUi.RADIO_VOLUME.get()>0&&mc.options.getSoundSourceVolume(SoundSource.MASTER)>0&&mc.options.getSoundSourceVolume(SoundSource.RECORDS)>0;
        if(allowed){var own=pro.erez.interstice.client.EitanClient.vehicle();if(own!=null&&!hosted(own)&&own.powered()&&own.radioStation>0)choice=own;else for(var c:nearby)if(!hosted(c)&&c.powered()&&c.radioStation>0&&mc.player.distanceToSqr(c.world(0,1,0))<24*24){choice=c;break;}}
        if(radio!=null&&(radio.controller!=choice||choice==null||radio.station!=choice.radioStation||radio.seated!=inside(choice))){radio.end();mc.getSoundManager().stop(radio);radio=null;}
        if(radio==null&&choice!=null){radio=new RadioSound(choice);mc.getSoundManager().play(radio);}
    }
    public static void reset(){DirectRadio.reset();for(var s:ACTIVE.values())s.end();ACTIVE.clear();SEEN.clear();if(radio!=null){radio.end();Minecraft.getInstance().getSoundManager().stop(radio);radio=null;}}
    private static ResourceLocation id(String name){return ResourceLocation.fromNamespaceAndPath(ClientUi.ID,"vehicle."+name);}
    private static boolean inside(EitanController c){var p=Minecraft.getInstance().player;return p!=null&&p.getVehicle() instanceof EitanSeatEntity seat&&seat.matches(c);}
    private static void shot(EitanController c,String name,Vec3 at,float volume,float pitch){Minecraft.getInstance().getSoundManager().play(new OneShot(c,name,at,volume,pitch));oneShots++;}
    private static final class OneShot extends AbstractSoundInstance {
        OneShot(EitanController c,String name,Vec3 at,float gain,float tone){super(id(name),SoundSource.BLOCKS,RandomSource.create());relative=inside(c);x=relative?0:at.x;y=relative?0:at.y;z=relative?.5:at.z;volume=gain;pitch=tone;}
    }
    public static final class State {
        final EitanController c;boolean alive=true,initial=true,engine,seated;
        final float[] previous=new float[6],targets=new float[6];
        Vec3 engineAt=Vec3.ZERO,rampAt=Vec3.ZERO;float rpm=720,load,roadGain,gain;
        Loop idle,driving,tyres,hydraulic;
        State(EitanController c){this.c=c;System.arraycopy(c.progress,0,previous,0,6);System.arraycopy(c.target,0,targets,0,6);engine=c.powered();}
        void update(){
            boolean in=inside(c);if(in!=seated){idle=stop(idle);driving=stop(driving);tyres=stop(tyres);hydraulic=stop(hydraulic);seated=in;}
            engineAt=c.world(.7,1.1,-2);rampAt=c.world(0,1.4,3.8);gain=ClientUi.VEHICLE_SOUND_VOLUME.get().floatValue();
            float speed=Math.max(0,Float.isFinite(c.speed)?c.speed:0);load=Math.min(1,Math.abs(c.driveEffort)/7.5f);
            // A bounded automatic audio powertrain; game simulation has wheel effort, not diesel RPM.
            int gear=Math.min(6,(int)(speed/1.8));float target=720+(c.brake?0:350*load)+Math.min(1300,(speed-gear*1.8f)*550)+550*load;
            rpm+=(Math.max(650,Math.min(2400,target))-rpm)*.12f;roadGain=Math.min(.20f,speed*.018f);
            boolean on=c.powered();if(!initial&&on!=engine)shot(c,on?"engine_start":"engine_stop",engineAt,.55f*gain,1);engine=on;
            if(on){if(idle==null)idle=start("engine_idle",0);if(driving==null)driving=start("engine_load",1);}else{idle=stop(idle);driving=stop(driving);}
            if(speed>.12){if(tyres==null)tyres=start("tyres",2);}else tyres=stop(tyres);
            boolean rampMoving=Math.abs(c.progress[0]-c.target[0])>.001&&(c.blockedMask&1)==0;
            if(rampMoving){if(hydraulic==null)hydraulic=start("hydraulic",3);}else hydraulic=stop(hydraulic);
            for(int i=0;i<6;i++){
                if(!initial&&Math.abs(c.target[i]-targets[i])>.1&&(c.blockedMask&(1<<i))==0){if(i>0)shot(c,"hinge",i==1?rampAt:c.world(i==2?-.8:i==3?.8:0,2.8,i>=4?1:-2),.38f*gain,.92f+.025f*i);}
                if(!initial&&Math.abs(previous[i]-c.target[i])>.001&&Math.abs(c.progress[i]-c.target[i])<=.001)shot(c,"latch",i<2?rampAt:c.world(0,2.8,i>=4?1:-2),.48f*gain,1);
                previous[i]=c.progress[i];targets[i]=c.target[i];
            }
            initial=false;
        }
        Loop start(String name,int kind){var loop=new Loop(this,name,kind);Minecraft.getInstance().getSoundManager().play(loop);loopsStarted++;return loop;}
        Loop stop(Loop loop){if(loop!=null){loop.end();Minecraft.getInstance().getSoundManager().stop(loop);}return null;}
        void end(){alive=false;idle=stop(idle);driving=stop(driving);tyres=stop(tyres);hydraulic=stop(hydraulic);}
    }
    private static final class Loop extends AbstractTickableSoundInstance {
        final State owner;final int kind;
        Loop(State s,String name,int kind){super(SoundEvent.createVariableRangeEvent(id(name)),SoundSource.BLOCKS,RandomSource.create());owner=s;this.kind=kind;looping=true;delay=0;volume=0;tick();}
        @Override public boolean canStartSilent(){return true;}
        void end(){stop();}
        @Override public void tick(){if(!owner.alive||owner.c.isRemoved()||owner.c.getLevel()!=Minecraft.getInstance().level){stop();return;}var at=kind==3?owner.rampAt:owner.engineAt;relative=inside(owner.c);x=relative?0:at.x;y=relative?0:at.y;z=relative?(kind==3?1:0):at.z;
            pitch=kind<2?Math.max(.7f,Math.min(1.75f,owner.rpm/1100)):kind==2?.75f+Math.min(.6f,owner.c.speed*.04f):1;
            volume=owner.gain*switch(kind){case 0->.30f*(1-.55f*owner.load);case 1->.36f*owner.load;case 2->owner.roadGain;default->.55f;};}
    }
    public static final class RadioSound extends AbstractTickableSoundInstance {
        final EitanController controller;final int station;final RadioPcmStream stream;final boolean seated;
        RadioSound(EitanController c){super(SoundEvent.createVariableRangeEvent(id("radio")),SoundSource.RECORDS,RandomSource.create());controller=c;station=c.radioStation;stream=new RadioPcmStream(station);seated=inside(c);relative=seated;looping=false;tick();}
        @Override public boolean canStartSilent(){return true;}
        @Override public java.util.concurrent.CompletableFuture<net.minecraft.client.sounds.AudioStream> getStream(net.minecraft.client.sounds.SoundBufferLibrary library,net.minecraft.client.resources.sounds.Sound sound,boolean repeat){return java.util.concurrent.CompletableFuture.completedFuture(stream);}
        void end(){stream.close();stop();}
        @Override public void tick(){var mc=Minecraft.getInstance();if(controller.isRemoved()||controller.getLevel()!=mc.level||!controller.powered()||controller.radioStation!=station){end();return;}var at=controller.world(-.8,1.8,-2);x=seated?0:at.x;y=seated?0:at.y;z=seated?0:at.z;volume=ClientUi.RADIO_VOLUME.get().floatValue()*(seated?1:.62f);pitch=1;}
    }
    private VehicleAudio(){}
}
