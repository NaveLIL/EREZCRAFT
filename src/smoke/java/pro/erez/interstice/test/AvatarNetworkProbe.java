package pro.erez.interstice.test;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import pro.erez.interstice.Interstice;
import pro.erez.avatar.AvatarCompatibility;
import pro.erez.interstice.gear.*;
import pro.erez.interstice.equipment.*;

/** Disposable TCP observer plus a canonical-UUID test actor; never a real login as kizya. */
public final class AvatarNetworkProbe {
    static final boolean ACTIVE=Boolean.getBoolean("erez.avatarProbeServer");
    static final JsonObject REPORT=new JsonObject();static ServerLevel world;static ServerPlayer actor;static EmbeddedChannel channel;static boolean done,viewerPlaced;static long deadline;static int ticks;static String mode="bare";
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static void write(String name)throws Exception{Files.writeString(Path.of(name),new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));}
    @SubscribeEvent public static void commands(RegisterCommandsEvent e){if(!ACTIVE)return;e.getDispatcher().register(Commands.literal("avatarprobe").then(Commands.argument("mode",com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c->{need(world!=null&&c.getSource().getPlayer()!=null&&c.getSource().getPlayer()!=actor,"Owned observer command");change(com.mojang.brigadier.arguments.StringArgumentType.getString(c,"mode"));return 1;})));}
    static void change(String next){mode=next;for(var slot:EquipmentSlot.values())actor.setItemSlot(slot,ItemStack.EMPTY);actor.setShiftKeyDown(false);actor.setSwimming(false);actor.setPos(.5,200,.5);
        if(mode.equals("armor"))for(var slot:RealmArmor.SLOTS){String kind=switch(slot){case HEAD->"helmet";case CHEST->"chestplate";case LEGS->"leggings";default->"boots";};actor.setItemSlot(slot,new ItemStack(RealmArmaments.item("riftsteel_"+kind)));}
        if(mode.equals("elytra"))actor.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.ELYTRA));
        if(mode.equals("crouch"))actor.setShiftKeyDown(true);
        if(mode.equals("done")){REPORT.addProperty("observer_finished",true);finish(world.getServer(),true,"");}
    }
    @SubscribeEvent public static void start(ServerStartedEvent e){if(!ACTIVE)return;try{
        need(Files.readString(Path.of("avatar-owned-profile")).trim().equals("kizya-pk03-disposable"),"Owned server marker");world=e.getServer().overworld();deadline=System.nanoTime()+1800_000_000_000L;
        need(net.neoforged.fml.ModList.get().isLoaded("cpm")&&net.neoforged.fml.ModList.get().isLoaded("distanthorizons"),"CPM and DH required");
        var cfg=com.tom.cpm.shared.config.ModConfig.getWorldConfig().getEntry(com.tom.cpm.shared.config.ConfigKeys.SERVER_SKINS);
        var personal=cfg.getEntry(AvatarCompatibility.KIZYA.toString());need(personal.getBoolean(com.tom.cpm.shared.config.ConfigKeys.FORCED,false),"Automatic persistent assignment was not installed");need(Arrays.equals(AvatarCompatibility.MODEL,Base64.getDecoder().decode(personal.getString(com.tom.cpm.shared.config.ConfigKeys.MODEL,""))),"Wrong automatic model bytes");
        REPORT.addProperty("automatic_uuid_assignment",true);REPORT.addProperty("assigned_uuid",AvatarCompatibility.KIZYA.toString());REPORT.addProperty("real_kizya_login",false);REPORT.addProperty("owner_profile_used",false);REPORT.addProperty("dh_loaded",true);REPORT.addProperty("dedicated",e.getServer().isDedicatedServer());
        REPORT.addProperty("assignment_changed_on_boot",AvatarCompatibility.assignmentChanged);
        world.setDayTime(6000);world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,e.getServer());world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,e.getServer());
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++){world.setBlock(new BlockPos(x,199,z),((x+z)%2==0?Blocks.SMOOTH_STONE:Blocks.POLISHED_ANDESITE).defaultBlockState(),3);for(int y=200;y<208;y++)world.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);}
        var cookie=CommonListenerCookie.createInitial(new GameProfile(AvatarCompatibility.KIZYA,"kizya"),false);actor=new ServerPlayer(e.getServer(),world,cookie.gameProfile(),cookie.clientInformation());var connection=new Connection(PacketFlow.SERVERBOUND);channel=new EmbeddedChannel(connection);NetworkRegistry.configureMockConnection(connection);e.getServer().getPlayerList().placeNewPlayer(connection,actor,cookie);actor.setGameMode(GameType.CREATIVE);actor.teleportTo(world,.5,200,.5,Set.of(),180,0);actor.hasChangedDimension();actor.setNoGravity(true);actor.setInvulnerable(true);
        Files.writeString(Path.of("avatar-network-ready.json"),"{\"ready\":true}\n");
    }catch(Throwable t){finish(e.getServer(),false,t.toString());}}
    @SubscribeEvent public static void tick(ServerTickEvent.Post e){if(!ACTIVE||done||world==null)return;try{
        need(System.nanoTime()<deadline,"Avatar network deadline");if(Files.exists(Path.of("avatar-probe-stop"))){finish(e.getServer(),false,"Owned runner stopped probe");return;}
        if(actor==null)return;actor.connection.tick();Object packet;while((packet=channel.readOutbound())!=null){if(packet instanceof net.minecraft.network.protocol.common.ClientboundKeepAlivePacket p)actor.connection.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(p.getId()));else if(packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket p)actor.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(p.getId()));io.netty.util.ReferenceCountUtil.release(packet);}
        actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);actor.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);float yaw=mode.equals("back")?0:180;actor.setYRot(yaw);actor.setYHeadRot(yaw);actor.yBodyRot=yaw;if(mode.equals("walk"))actor.move(MoverType.SELF,new net.minecraft.world.phys.Vec3(0,0,Math.sin(++ticks*.12)*.025));
        var viewers=e.getServer().getPlayerList().getPlayers().stream().filter(p->p!=actor).toList();if(!viewers.isEmpty()&&!viewerPlaced){var viewer=viewers.getFirst();viewer.setGameMode(GameType.CREATIVE);viewer.teleportTo(world,.5,200,-5,Set.of(),0,0);viewer.getAbilities().flying=true;viewer.onUpdateAbilities();viewerPlaced=true;REPORT.addProperty("actual_tcp_observer",true);}
    }catch(Throwable t){finish(e.getServer(),false,t.toString());}}
    static void finish(net.minecraft.server.MinecraftServer server,boolean pass,String error){if(done)return;done=true;REPORT.addProperty("passed",pass);REPORT.addProperty("error",error);try{write("avatar-network-server.json");if(actor!=null)server.getPlayerList().remove(actor);server.saveEverything(false,true,true);}catch(Exception e){e.printStackTrace();}server.halt(false);}
}
