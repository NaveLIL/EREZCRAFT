package pro.erez.interstice.vehicle;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import pro.erez.interstice.ship.*;

/** Per-controller adapter; geometry, seats and propulsion remain owned by each vehicle. */
record VehicleRadioSource(BlockEntity controller) {
    int station(){return controller instanceof EitanController c?c.radioStation:((SkatHelmEntity)controller).radioStation;}
    boolean powered(){return controller instanceof EitanController c?c.powered():((SkatHelmEntity)controller).radioPowered();}
    dev.ryanhcode.sable.sublevel.SubLevel body(){return dev.ryanhcode.sable.Sable.HELPER.getContaining(controller);}
    net.minecraft.world.level.Level level(){return controller.getLevel();}
    Vec3 world(double x,double y,double z){
        if(controller instanceof EitanController c)return c.world(x,y,z);
        var h=(SkatHelmEntity)controller;var o=h.origin();var p=new org.joml.Vector3d(o.getX()+x,o.getY()+y,o.getZ()+z);var b=body();if(b!=null)b.logicalPose().transformPosition(p);return new Vec3(p.x,p.y,p.z);
    }
    Vec3 centre(){return controller instanceof EitanController?world(0,1,0):world(-1.5,4.8,-3.5);}
    Vec3 speaker(){return controller instanceof EitanController?world(-.8,1.8,-2):world(-1.5,4.8,-3.5);}
    boolean inside(ServerPlayer p){
        if(controller instanceof EitanController c)return p.getVehicle() instanceof EitanSeatEntity s&&s.matches(c);
        var b=body();return b!=null&&p.getVehicle() instanceof SkatSeatEntity s&&s.ship()!=null&&s.ship().getUniqueId().equals(b.getUniqueId());
    }
    void hosted(boolean value){
        if(controller instanceof EitanController c){if(c.radioHosted!=value){c.radioHosted=value;c.sync();}}
        else {var h=(SkatHelmEntity)controller;if(h.radioHosted!=value){h.radioHosted=value;level().sendBlockUpdated(h.getBlockPos(),h.getBlockState(),h.getBlockState(),3);}}
    }
}
