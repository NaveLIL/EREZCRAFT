package pro.erez.launcher.ocean;

import java.lang.reflect.*;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.*;
import pro.erez.interstice.vehicle.HummerController;

/** Pure production beam math and pre-body lifecycle, without a renderer/world. */
public final class HummerBeamCheck {
    static void need(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception {
        var unsafeField=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");unsafeField.setAccessible(true);
        var unsafe=(sun.misc.Unsafe)unsafeField.get(null);
        // Allocate only to represent a controller not yet attached to a Level.
        // No registry, world, renderer, network or game state is touched.
        var controller=(HummerController)unsafe.allocateInstance(HummerController.class);
        var beamClass=Class.forName("pro.erez.interstice.client.HummerEffects$Beam");
        var constructor=beamClass.getDeclaredConstructor(HummerController.class);constructor.setAccessible(true);
        var beam=constructor.newInstance(controller);
        var bounds=beamClass.getDeclaredMethod("getBoundingBox");bounds.setAccessible(true);
        need(bounds.invoke(beam)!=null,"Pre-body dynamic-light bounding box");
        var sample=beamClass.getDeclaredMethod("lightAtPos",BlockPos.class,double.class);sample.setAccessible(true);
        var field=beamClass.getDeclaredField("field");field.setAccessible(true);
        var fieldClass=Class.forName("pro.erez.interstice.client.HummerEffects$Field");
        var ctor=fieldClass.getDeclaredConstructors()[0];ctor.setAccessible(true);
        double[] ranges=new double[18];Arrays.fill(ranges,22);
        field.set(beam,ctor.newInstance(new Vector3d(),new Matrix3d(),new AABB(-7,-3,-25,7,5,0),true,ranges));
        double forward=(double)sample.invoke(beam,new BlockPos(0,0,-8),0d);
        need(forward>3,"Forward headlight illuminates road");
        need((double)sample.invoke(beam,new BlockPos(0,0,8),0d)==0,"No rearward headlight");
        need((double)sample.invoke(beam,new BlockPos(12,0,-8),0d)==0,"Cone rejects lateral road");
        need((double)sample.invoke(beam,new BlockPos(0,0,-30),0d)==0,"Range is bounded");
        Arrays.fill(ranges,3);
        need((double)sample.invoke(beam,new BlockPos(0,0,-8),0d)==0,"Occluded beam stops at obstacle");
        need((double)sample.invoke(beam,new BlockPos(0,0,-8),12d)==12,"Preserve existing brighter lighting");
        System.out.println("{\"passed\":true,\"checks\":7,\"front\":"+forward+",\"native_gameplay\":false}");
    }
}
