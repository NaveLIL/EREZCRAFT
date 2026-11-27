package pro.erez.launcher.ocean;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Real kinetic graph and hopper chain. Manual crank operation is simulated, no setSpeed. */
@Mod("erez_industrial_line_check")
@EventBusSubscriber(modid="erez_industrial_line_check")
public final class IndustrialLineCheck {
    static final Path REPORT=Path.of("industrial-line.json");
    static final BlockPos MILL=new BlockPos(8,112,8),BASIN=new BlockPos(14,109,8),RAW=MILL.above(2),PYRO=new BlockPos(13,110,8),OUT=BASIN.east().below(3);
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static ServerLevel level;static boolean done,passed,cold;static int phase,ticks,total;static int initialHeat;static double millSpeed,mixerSpeed;
    static void need(boolean ok,String why){if(!ok)throw new IllegalStateException(why);}
    static ItemStack stack(String name,int count){var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(name.contains(":")?name:"interstice:"+name));need(item!=Items.AIR,"Item missing "+name);return new ItemStack(item,count);}
    static ChestBlockEntity chest(BlockPos at){return (ChestBlockEntity)level.getBlockEntity(at);}
    static int count(BlockPos at,String name){int n=0;var c=chest(at);if(c==null)return -1;for(int i=0;i<c.getContainerSize();i++)if(c.getItem(i).is(stack(name,1).getItem()))n+=c.getItem(i).getCount();return n;}
    static void record(String name){var row=new JsonObject();row.addProperty("name",name);row.addProperty("passed",true);cases.add(row);}
    static void save(){try{report.addProperty("phase",phase);report.addProperty("ticks",total);report.addProperty("cold",cold);report.add("cases",cases);Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static void next(){phase++;ticks=0;save();}
    static void chestBlock(BlockPos at){level.setBlockAndUpdate(at,Blocks.CHEST.defaultBlockState());}
    static void hopper(BlockPos at,Direction facing){level.setBlockAndUpdate(at,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,facing));}
    static void drive(BlockPos machine){var cog=machine.east();level.setBlockAndUpdate(cog,AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS,Direction.Axis.Y));level.setBlockAndUpdate(cog.above(),AllBlocks.HAND_CRANK.getDefaultState().setValue(BlockStateProperties.FACING,Direction.UP));}
    static void crank(){for(var at:List.of(MILL.east().above(),BASIN.above(2).east().above())){var c=(HandCrankBlockEntity)level.getBlockEntity(at);need(c!=null,"Crank exists");c.turn(false);}}
    static MillstoneBlockEntity mill(){return (MillstoneBlockEntity)level.getBlockEntity(MILL);}
    static MechanicalMixerBlockEntity mixer(){return (MechanicalMixerBlockEntity)level.getBlockEntity(BASIN.above(2));}
    static BlazeBurnerBlockEntity burner(){return (BlazeBurnerBlockEntity)level.getBlockEntity(BASIN.below());}
    static int totalProduct(){int n=count(OUT,"pure_vitriolite_lining");var b=(BasinBlockEntity)level.getBlockEntity(BASIN);if(b!=null)for(int i=0;i<b.getOutputInventory().getSlots();i++)if(b.getOutputInventory().getStackInSlot(i).is(stack("pure_vitriolite_lining",1).getItem()))n+=b.getOutputInventory().getStackInSlot(i).getCount();return n;}
    static void setup(){
        for(int x=5;x<=18;x++)for(int y=106;y<=115;y++)for(int z=6;z<=10;z++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);
        level.setBlockAndUpdate(MILL,AllBlocks.MILLSTONE.getDefaultState());drive(MILL);hopper(MILL.above(),Direction.DOWN);chestBlock(RAW);hopper(MILL.below(),Direction.DOWN);chestBlock(MILL.below(2));
        for(int x=8;x<=13;x++)hopper(new BlockPos(x,109,8),Direction.EAST);
        level.setBlockAndUpdate(BASIN.below(),AllBlocks.BLAZE_BURNER.getDefaultState().setValue(BlazeBurnerBlock.HEAT_LEVEL,BlazeBurnerBlock.HeatLevel.SMOULDERING));
        level.setBlockAndUpdate(BASIN,AllBlocks.BASIN.getDefaultState());level.setBlockAndUpdate(BASIN.above(2),AllBlocks.MECHANICAL_MIXER.getDefaultState());drive(BASIN.above(2));chestBlock(PYRO);level.setBlockAndUpdate(BASIN.east().below(),AllBlocks.DEPOT.getDefaultState());hopper(BASIN.east().below(2),Direction.DOWN);chestBlock(OUT);
        chest(RAW).setItem(0,stack("vitriolite",1));chest(PYRO).setItem(0,stack("pyrolith",2));
    }
    static void fuel(){var actor=FakePlayerFactory.get(level,new GameProfile(UUID.fromString("2f077e40-ea88-4e51-a6ea-58bef0890a41"),"LineOperator"));actor.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);actor.setPos(BASIN.getX()+.5,BASIN.getY(),BASIN.getZ()+2);var coal=new ItemStack(Items.COAL,2);actor.setItemInHand(InteractionHand.MAIN_HAND,coal);
        for(int i=0;i<2;i++)level.getBlockState(BASIN.below()).useItemOn(coal,level,actor,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(BASIN.below()),Direction.SOUTH,BASIN.below(),false));
        report.addProperty("coal_remaining",coal.getCount());need(coal.getCount()==1,"One coal accepted; hot burner refuses overflow");need(!burner().isCreative()&&burner().getRemainingBurnTime()>0,"Finite ordinary heat");initialHeat=burner().getRemainingBurnTime();report.addProperty("initial_heat_ticks",initialHeat);record("finite_coal_fuel_and_overflow_refusal");
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(level==null){need(Path.of("").toAbsolutePath().toString().contains("industrial-line-")||Files.exists(Path.of(".owned-industrial-line")),"Owned line fixture only");level=server.overworld();for(int x=0;x<=1;x++)for(int z=0;z<=1;z++)level.setChunkForced(x,z,true);level.getChunkAt(BASIN);
            cold=Files.exists(REPORT);if(cold){var old=JsonParser.parseString(Files.readString(REPORT)).getAsJsonObject();need(old.get("passed").getAsBoolean()&&!old.has("cold_passed"),"Exactly one accepted warm state");need(count(OUT,"pure_vitriolite_lining")==2,"Cold output kept two lining");phase=5;record("cold_output_and_graph_loaded");}
            else {report.addProperty("scope","Prepared real Create graph; ordinary crank input, hoppers and coal; not natural Survival/capacity10");report.addProperty("dh_loaded",net.neoforged.fml.ModList.get().isLoaded("distanthorizons"));setup();phase=1;}save();return;
        }
        ticks++;total++;need(total<6000,"Line deadline "+phase);if(ticks%40==0){report.addProperty("output_chest",count(OUT,"pure_vitriolite_lining"));report.addProperty("product_including_basin",totalProduct());report.addProperty("mill_rpm",mill().getSpeed());report.addProperty("mixer_rpm",mixer().getSpeed());report.addProperty("heat_ticks",burner().getRemainingBurnTime());save();}
        if(phase==1){if(ticks<40)return;need(totalProduct()==0&&mill().getSpeed()==0&&mixer().getSpeed()==0,"Unpowered graph cannot work");record("physical_graph_unpowered");fuel();next();}
        if(phase==2||phase==6){if(ticks%5==0)crank();millSpeed=Math.max(millSpeed,Math.abs(mill().getSpeed()));mixerSpeed=Math.max(mixerSpeed,Math.abs(mixer().getSpeed()));int goal=phase==2?2:4;
            if(count(OUT,"pure_vitriolite_lining")<goal)return;need(count(OUT,"pure_vitriolite_lining")==goal,"Exact automated product");need(millSpeed>0&&mixerSpeed>=32,"Actual connected kinetic power");need(burner().getRemainingBurnTime()>0,"Ordinary heat persists");report.addProperty("max_mill_rpm",millSpeed);report.addProperty("max_mixer_rpm",mixerSpeed);record(phase==2?"ore_to_lining_automatic_hoppers":"cold_resume_exact_output");
            if(phase==6){report.addProperty("cold_passed",true);report.addProperty("passed",true);save();done=passed=true;server.saveEverything(false,true,true);if(server.isDedicatedServer())server.halt(false);return;}
            need(chest(RAW).isEmpty()&&chest(PYRO).isEmpty(),"Feed chests emptied by hoppers");need(burner().getRemainingBurnTime()<initialHeat,"Fuel actually burns");chest(RAW).setItem(0,stack("vitriolite",1));chest(PYRO).setItem(0,stack("pyrolith",2));next();
        }
        if(phase==3){if(ticks<15){if(ticks%5==0)crank();return;}next();}
        if(phase==4){if(ticks<240)return;need(mill().getSpeed()==0&&mixer().getSpeed()==0,"Cranks stop the physical graph");need(totalProduct()==2,"No second batch without power");record("power_loss_preserves_pending_inputs");report.addProperty("passed",true);save();done=passed=true;server.saveEverything(false,true,true);if(server.isDedicatedServer())server.halt(false);}
        if(phase==5){if(ticks<80)return;need(totalProduct()==2&&mill().getSpeed()==0&&mixer().getSpeed()==0,"Cold no-power no duplicate");record("cold_no_power_no_duplication");if(burner().getRemainingBurnTime()<500)fuel();next();}
    }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;if(server.isDedicatedServer())server.halt(false);}}
}
