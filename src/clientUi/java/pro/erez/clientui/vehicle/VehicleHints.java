package pro.erez.clientui.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import pro.erez.clientui.BrandAssets;
import pro.erez.interstice.ship.*;
import pro.erez.interstice.vehicle.*;
import org.joml.Vector3d;

/** Read the same metadata/hit zones as the core. Does not perform interactions. */
public final class VehicleHints {
    private static long sampled=-1;
    private static String text;
    public static String current(){return text;}
    public static void reset(){sampled=-1;text=null;}
    public static void render(GuiGraphics g){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.screen!=null||mc.options.hideGui||CockpitView.pilot())return;
        long tick=mc.level.getGameTime();if(sampled!=tick){sampled=tick;text=resolve();}
        if(text==null)return;
        String key=mc.options.keyUse.getKey().getName().equals("key.mouse.right")?VehicleTheme.tr("right_click"):mc.options.keyUse.getTranslatedKeyMessage().getString();
        int max=g.guiWidth()-28,keyWidth=Math.min(80,mc.font.width(key)+8),textWidth=Math.min(max-keyWidth-17,mc.font.width(text));
        if(textWidth<16)return;int width=keyWidth+textWidth+17,x=(g.guiWidth()-width)/2,y=Math.min(g.guiHeight()-70,g.guiHeight()/2+23);
        VehicleTheme.panel(g,new VehicleLayout.Rect(x,y,width,22));g.fill(x+5,y+4,x+5+keyWidth,y+18,0xff29333c);VehicleTheme.text(g,key,x+9,y+7,keyWidth-8,BrandAssets.ACCENT);VehicleTheme.text(g,text,x+keyWidth+11,y+7,textWidth,BrandAssets.TEXT);
    }
    private static String resolve(){
        var mc=Minecraft.getInstance();if(!(mc.hitResult instanceof BlockHitResult hit))return null;var state=mc.level.getBlockState(hit.getBlockPos());
        var target=SkatInteractions.target(mc.level,state,hit.getBlockPos(),hit);
        if(target!=null){String label=Component.translatable("interstice.skat."+target.label()).getString();if(target.kind().equals("doors")||target.kind().equals("hatch"))return VehicleTheme.tr(SkatOpeningBlock.isOpen(mc.level,target.origin(),target.kind())?"close_target":"open_target",label);return VehicleTheme.tr("use_target",label);}
        EitanController c=null;
        if(state.getBlock() instanceof EitanBlock)c=EitanBlock.controller(mc.level,hit.getBlockPos(),EitanData.CELLS.get(state.getValue(EitanBlock.CELL)));
        else if(state.getBlock() instanceof EitanBlock.Control&&mc.level.getBlockEntity(hit.getBlockPos()) instanceof EitanController control)c=control;
        if(c==null)return null;
        Vec3 point=hit.getLocation().subtract(c.origin().getX(),c.origin().getY(),c.origin().getZ());
        if(Math.abs(point.x)>32||Math.abs(point.y)>24||Math.abs(point.z)>32){var b=c.body();if(b==null)return null;point=b.logicalPose().transformPositionInverse(hit.getLocation()).subtract(c.origin().getX(),c.origin().getY(),c.origin().getZ());}
        if(mc.player.getMainHandItem().getBurnTime(null)>0&&point.z<=-1.1&&point.z>=-4.1&&point.y>=.5&&point.x>=.15)return VehicleTheme.tr("refuel");
        return eitan(c,point,mc.player.isShiftKeyDown());
    }
    public static String eitan(EitanController c,Vec3 point,boolean shift){
        var controls=EitanData.metadata("controls");
        if(controls!=null)for(var v:controls){var a=v.getAsJsonObject();var center=EitanData.vector(a.getAsJsonArray("center"));var size=EitanData.vector(a.getAsJsonArray("size"));if(Math.abs(point.x-center[0])<=size[0]/2+.04&&Math.abs(point.y-center[1])<=size[1]/2+.06&&Math.abs(point.z-center[2])<=size[2]/2+.04)return VehicleTheme.tr("toggle_target",VehicleTheme.tr(switch(a.get("action").getAsInt()){case 0->"engine";case 1->"lights";case 4->"parking";default->"vehicle_panel";}));}
        for(var v:EitanData.metadata("monitors"))if(monitorHit(v.getAsJsonObject(),point))return VehicleTheme.tr("camera_panel");
        for(var seat:EitanData.SEATS)if(EitanDynamics.seatHit(point.x-seat.x(),point.y-seat.y(),point.z-seat.z(),seat.inward()))return VehicleTheme.tr(shift&&seat.index()>=3?"fold_seat":seat.index()==0?"driver_seat":"crew_seat",seat.index()+1);
        if(point.z>3.1&&point.y>.8&&point.y<2.6&&Math.abs(point.x)<.85){int channel=shift?0:1;String target=VehicleTheme.tr(shift?"ramp":"door");return VehicleTheme.tr(c.target[channel]>.5?"close_target":"open_target",target);}
        if(point.y>2.4){int nearest=-1;double distance=.85*.85;for(var v:EitanData.metadata("groups")){var group=v.getAsJsonObject();int channel=EitanData.CHANNELS.indexOf(group.get("id").getAsString());if(channel<2||channel>5)continue;var a=EitanData.vector(group.getAsJsonArray("pivot"));double d=point.distanceToSqr(new Vec3(a[0],a[2],a[1]));if(d<distance){distance=d;nearest=channel;}}if(nearest>=0)return VehicleTheme.tr(c.target[nearest]>.5?"close_target":"open_target",VehicleTheme.tr("roof"));}
        return VehicleTheme.tr("vehicle_panel");
    }
    private static boolean monitorHit(com.google.gson.JsonObject m,Vec3 point){
        if(m.has("corners")){var a=EitanData.vector(m.getAsJsonArray("corners").get(0).getAsJsonArray());double yaw=Math.toRadians(m.get("yaw_deg").getAsDouble()),dx=point.x-a[0],dy=point.y-a[1],dz=point.z-a[2],u=dx*Math.cos(yaw)-dz*Math.sin(yaw),depth=dx*Math.sin(yaw)+dz*Math.cos(yaw);return u>=-.03&&u<=m.get("width_m").getAsDouble()+.03&&dy>=-.03&&dy<=m.get("height_m").getAsDouble()+.03&&Math.abs(depth)<=.14;}
        var a=EitanData.vector(m.getAsJsonArray("min"));var b=EitanData.vector(m.getAsJsonArray("max"));return point.x>=a[0]-.03&&point.x<=b[0]+.03&&point.y>=a[1]-.03&&point.y<=b[1]+.03&&point.z>=a[2]-.14&&point.z<=b[2]+.14;
    }
    private VehicleHints(){}
}
