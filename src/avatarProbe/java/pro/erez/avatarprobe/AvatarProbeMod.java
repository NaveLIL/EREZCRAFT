package pro.erez.avatarprobe;
@net.neoforged.fml.common.Mod("erez_avatar_probe")
public final class AvatarProbeMod {
    public AvatarProbeMod(){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(pro.erez.interstice.test.AvatarNetworkProbe.class);}
}
