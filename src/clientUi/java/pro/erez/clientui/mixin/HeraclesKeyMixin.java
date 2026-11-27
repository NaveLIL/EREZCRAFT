package pro.erez.clientui.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
@Pseudo
@Mixin(targets="earth.terrarium.heracles.client.HeraclesClient",remap=false)
public abstract class HeraclesKeyMixin {
    @ModifyArg(method="<clinit>",at=@At(value="INVOKE",target="Lnet/minecraft/client/KeyMapping;<init>(Ljava/lang/String;ILjava/lang/String;)V"),index=1)
    private static int erezcraft$questKey(int original) { return org.lwjgl.glfw.GLFW.GLFW_KEY_F10; }
}
