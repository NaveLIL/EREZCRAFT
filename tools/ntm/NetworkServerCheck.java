package pro.erez.ntmprobe;
import com.google.gson.*;
import com.hbm.blockentity.machine.*;
import com.hbm.blocks.multiblock.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod("erez_ntm_network") @EventBusSubscriber(modid="erez_ntm_network")
public final class NetworkServerCheck {
 static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
 static final Set<String> menus=new HashSet<>();static int ticks,stopAt;static boolean joined,done;
 static ServerLevel level;static BlockEntityReactorZirnox reactor;static BlockEntityMachineShredder shredder;
 static void need(boolean ok,String name){var r=new JsonObject();r.addProperty("name",name);r.addProperty("passed",ok);cases.add(r);if(!ok)throw new IllegalStateException(name);}
 static void save(){try{report.add("cases",cases);Files.writeString(Path.of("ntm-network.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static Item item(String id){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));}
 static void place(BlockPos pos,String id){var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));if(block instanceof BlockMultiblockCore core)MultiblockHandlerXR.placeAssembled(level,pos,core,Direction.NORTH);else level.setBlockAndUpdate(pos,block.defaultBlockState());}
 @SubscribeEvent public static void join(PlayerEvent.PlayerLoggedInEvent e){if(!(e.getEntity() instanceof ServerPlayer p)||!p.getGameProfile().getName().equals("NtmProbe"))return;try{
  need(Files.isRegularFile(Path.of(".owned-ntm-probe")),"Owned dedicated world");need(!joined,"One synthetic player login");joined=true;level=p.serverLevel();
  level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);level.setDayTime(6000);
  for(int x=-12;x<=24;x++)for(int z=-12;z<=12;z++)level.setBlock(new BlockPos(x,100,z),Blocks.SMOOTH_STONE.defaultBlockState(),2);
  place(new BlockPos(0,101,0),"hbm:reactor_zirnox");place(new BlockPos(10,101,0),"hbm:machine_shredder");
  reactor=(BlockEntityReactorZirnox)level.getBlockEntity(new BlockPos(0,101,0));shredder=(BlockEntityMachineShredder)level.getBlockEntity(new BlockPos(10,101,0));
  need(reactor!=null&&shredder!=null,"Actual dedicated NTM block entities");
  reactor.setItem(0,new ItemStack(item("hbm:rod_zirnox_natural_uranium_fuel")));reactor.isOn=false;reactor.setChanged();
  shredder.setItem(0,new ItemStack(Items.APPLE,8));shredder.setItem(27,new ItemStack(item("hbm:blades_steel")));shredder.setItem(28,new ItemStack(item("hbm:blades_steel")));shredder.setPower(10000);shredder.setChanged();
  p.setGameMode(GameType.CREATIVE);p.teleportTo(level,0,102,-4,Set.of(),0,12);save();
 }catch(Throwable t){fail(t,p.server);}}
 @SubscribeEvent public static void menu(PlayerContainerEvent.Open e){if(e.getEntity() instanceof ServerPlayer p&&p.getGameProfile().getName().equals("NtmProbe")){String n=e.getContainer().getClass().getName();if(n.startsWith("com.hbm.")){menus.add(n);report.addProperty("real_network_menu_types",menus.toString());save();}}}
 @SubscribeEvent public static void commands(RegisterCommandsEvent e){e.getDispatcher().register(Commands.literal("erez_ntm_network").requires(s->s.getEntity() instanceof ServerPlayer p&&p.getGameProfile().getName().equals("NtmProbe")).then(Commands.literal("shredder").executes(c->{var p=c.getSource().getPlayerOrException();p.teleportTo(level,10,102,-4,Set.of(),0,12);return 1;})).then(Commands.literal("done").executes(c->{var server=c.getSource().getServer();try{
  need(menus.size()==2,"Two actual NTM menus opened through dedicated TCP connection");
  need(reactor.getItem(0).is(item("hbm:rod_zirnox_natural_uranium_fuel")),"Network inventory clicks returned original fuel");
  int sugar=0;for(int i=9;i<27;i++)if(shredder.getItem(i).is(Items.SUGAR))sugar+=shredder.getItem(i).getCount();need(sugar>0&&shredder.getPower()<10000,"Dedicated shredder really processed input and energy");
  report.addProperty("sugar",sugar);report.addProperty("passed",true);report.addProperty("synthetic_name","NtmProbe");save();done=true;stopAt=ticks+60;
 }catch(Throwable t){fail(t,server);}return 1;})));}
 static void fail(Throwable t,net.minecraft.server.MinecraftServer server){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;stopAt=ticks+1;}
 @SubscribeEvent public static void tick(ServerTickEvent.Post e){ticks++;if(done&&ticks>=stopAt){e.getServer().saveEverything(false,true,true);e.getServer().halt(false);}else if(ticks>24000&&!done)fail(new IllegalStateException("Dedicated network fixture deadline"),e.getServer());}
}
