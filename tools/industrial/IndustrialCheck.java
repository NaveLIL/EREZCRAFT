package pro.erez.launcher.ocean;

import com.google.gson.*;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.processing.basin.*;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import pro.erez.interstice.agriculture.*;

/** Actual Create recipe kernel plus ticked operators; test drive supplies shaft speed. */
@Mod("erez_industrial_check")
@EventBusSubscriber(modid="erez_industrial_check")
public final class IndustrialCheck {
    static final Path REPORT=Path.of("industrial-check.json");
    static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
    static final String[] NAMES={"phosphorite_paste","pure_vitriolite_lining","chemotrophic_fabric","umbral_sorbent","protective_coating","ceramic_substrate","road_mix","bridge_modules"};
    static final BlockPos BASIN=new BlockPos(8,100,8),MILL=new BlockPos(14,100,8),RETORT=new BlockPos(18,100,8);
    static ServerLevel level;static int phase,ticks;static boolean done,passed;static BasinBlockEntity basin;static MillstoneBlockEntity mill;static RetortBlockEntity retort;static MechanicalMixerBlockEntity mixer;static MechanicalPressBlockEntity press;
    static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    static ResourceLocation id(String n){return ResourceLocation.parse(n.contains(":")?n:"interstice:"+n);}
    static ItemStack stack(String n,int c){var i=BuiltInRegistries.ITEM.get(id(n));need(i!=Items.AIR,"Item missing: "+n);return new ItemStack(i,c);}
    static Recipe<?> recipe(String name){return level.getRecipeManager().byKey(id("industrial/"+name)).orElseThrow().value();}
    static int count(net.neoforged.neoforge.items.IItemHandler inv,String name){int n=0;for(int i=0;i<inv.getSlots();i++)if(inv.getStackInSlot(i).is(stack(name,1).getItem()))n+=inv.getStackInSlot(i).getCount();return n;}
    static List<String> contents(BasinBlockEntity b){var out=new ArrayList<String>();for(var inv:List.of(b.getInputInventory(),b.getOutputInventory()))for(int i=0;i<inv.getSlots();i++){var s=inv.getStackInSlot(i);out.add(s.isEmpty()?"empty":s.save(level.registryAccess()).toString());}return out;}
    static void record(String name){var j=new JsonObject();j.addProperty("name",name);j.addProperty("passed",true);cases.add(j);}
    static void save(){try{report.add("cases",cases);Files.writeString(REPORT,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
    static BasinBlockEntity make(boolean heat){
        level.setBlockAndUpdate(BASIN,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(BASIN.below(),heat?AllBlocks.BLAZE_BURNER.getDefaultState().setValue(BlazeBurnerBlock.HEAT_LEVEL,BlazeBurnerBlock.HeatLevel.KINDLED):Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(BASIN,AllBlocks.BASIN.getDefaultState());
        var b=(BasinBlockEntity)level.getBlockEntity(BASIN);need(b!=null,"Actual Create basin");b.initialize();return b;
    }
    static void fill(BasinBlockEntity b,Recipe<?> r){int i=0;for(var ingredient:r.getIngredients()){need(ingredient.getItems().length>0,"Resolved ingredient tag");b.getInputInventory().setStackInSlot(i++,ingredient.getItems()[0].copyWithCount(1));}}
    static void kernel(){
        need(net.neoforged.fml.ModList.get().isLoaded("distanthorizons"),"Mandatory DH");
        for(String name:NAMES){
            var r=recipe(name);boolean heat=Set.of("pure_vitriolite_lining","chemotrophic_fabric","umbral_sorbent","protective_coating").contains(name);
            var b=make(false);need(!BasinRecipe.match(b,r),"Empty basin refuses "+name);fill(b,r);
            if(heat){need(!BasinRecipe.match(b,r),"Heat required "+name);need(!BasinRecipe.apply(b,r),"No heat cannot consume "+name);b=make(true);fill(b,r);}
            need(BasinRecipe.match(b,r),"Recipe matches "+name);
            var before=contents(b);need(BasinRecipe.match(b,r),"Repeated simulation "+name);need(before.equals(contents(b)),"Simulation never spends "+name);
            int expected=r.getResultItem(level.registryAccess()).getCount();var out=r.getResultItem(level.registryAccess()).getItem();
            need(BasinRecipe.apply(b,r),"Actual Create transaction "+name);
            int got=0;for(int i=0;i<b.getOutputInventory().getSlots();i++)if(b.getOutputInventory().getStackInSlot(i).is(out))got+=b.getOutputInventory().getStackInSlot(i).getCount();
            need(got==expected,"Exact result "+name+": "+got+"/"+expected);need(b.getInputInventory().isEmpty(),"Exact input consumption "+name);need(!BasinRecipe.apply(b,r),"No empty repeat "+name);record("kernel_"+name);
        }
        // Overlapping repeated ingredients: one missing brick must not satisfy all four.
        var r=recipe("ceramic_substrate");var b=make(false);fill(b,r);b.getInputInventory().setStackInSlot(0,ItemStack.EMPTY);need(!BasinRecipe.apply(b,r),"Missing repeated input cannot manufacture");record("missing_duplicate_ingredient");
        b=make(false);fill(b,r);for(int i=0;i<b.getOutputInventory().getSlots();i++)b.getOutputInventory().setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));
        var before=contents(b);need(!BasinRecipe.apply(b,r),"Full output blocks work");need(before.equals(contents(b)),"Full output never spends inputs");record("full_output_no_spend");
        // Use ordinary hopper capability, not a custom parallel inventory.
        var cap=level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,BASIN,Direction.UP);need(cap!=null,"Create basin automation capability");record("basin_automation_capability");
        var backpack=(CraftingRecipe)level.getRecipeManager().byKey(id("field_backpack")).orElseThrow().value();
        var f=stack("chemotrophic_fabric",1);var materials=new ArrayList<>(List.of(f.copy(),f.copy(),f.copy(),f.copy(),new ItemStack(Items.CHEST),f.copy(),stack("riftsilver_mesh",1),stack("pure_vitriolite_lining",1),f.copy()));
        var input=CraftingInput.of(3,3,materials);need(backpack.matches(input,level),"Useful field backpack from workshop products");need(backpack.assemble(input,level.registryAccess()).is(stack("field_backpack",1).getItem()),"Functional existing backpack output");materials.set(0,ItemStack.EMPTY);need(!backpack.matches(CraftingInput.of(3,3,materials),level),"Backpack still requires full input");record("backpack_from_workshop_materials");
    }
    static void setupMachines(){
        basin=make(false);fill(basin,recipe("phosphorite_paste"));
        level.setBlockAndUpdate(BASIN.above(2),AllBlocks.MECHANICAL_MIXER.getDefaultState());mixer=(MechanicalMixerBlockEntity)level.getBlockEntity(BASIN.above(2));need(mixer!=null,"Ticked mixer");mixer.initialize();
        level.setBlockAndUpdate(MILL,AllBlocks.MILLSTONE.getDefaultState());mill=(MillstoneBlockEntity)level.getBlockEntity(MILL);mill.initialize();mill.inputInv.setStackInSlot(0,stack("vitriolite",1));
        level.setBlockAndUpdate(RETORT,RealmAgriculture.RETORT.get().defaultBlockState());retort=(RetortBlockEntity)level.getBlockEntity(RETORT);need(retort.selectRecipe(id("retort_pure_vitriolite_lining")),"Manual bootstrap recipe");retort.setItem(0,stack("vitriolite_shard",2));retort.setItem(1,stack("pyrolith",1));retort.setItem(6,ItemStack.EMPTY);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
        if(level==null){need(Path.of("").toAbsolutePath().toString().contains("industrial-")||Files.isRegularFile(Path.of(".owned-industrial-bootstrap")),"Owned industrial fixture only");level=server.overworld();level.setChunkForced(0,0,true);level.setChunkForced(1,0,true);level.getChunkAt(BASIN);level.getChunkAt(RETORT);
            if(server.isDedicatedServer()&&Files.exists(REPORT)){
                var old=JsonParser.parseString(Files.readString(REPORT)).getAsJsonObject();need(old.get("passed").getAsBoolean(),"Accepted warm state required");
                var cold=(BasinBlockEntity)level.getBlockEntity(BASIN);need(cold!=null&&count(cold.getOutputInventory(),"ceramic_substrate")==2,"Actual Create output cold persistence");
                var saved=(RetortBlockEntity)level.getBlockEntity(RETORT);need(saved!=null&&saved.getItem(7).is(stack("pure_vitriolite_lining",1).getItem()),"Retort cold product");
                report.addProperty("cold_passed",true);report.addProperty("passed",true);record("cold_machine_outputs");save();done=passed=true;server.halt(false);return;
            }
            report.addProperty("dh_loaded",true);kernel();setupMachines();phase=1;ticks=0;save();return;
        }
        ticks++;
        if(phase==1){need(mill.outputInv.getStackInSlot(0).isEmpty()&&basin.getOutputInventory().isEmpty()&&!retort.hasBatch(),"No power/fuel means no output");
            if(ticks<20)return;record("unpowered_no_work");retort.setItem(6,stack("umbral_coal",1));phase=2;ticks=0;
        }
        if(phase==2){mixer.setSpeed(128);mill.setSpeed(128);
            if(ticks<650)return;
            need(count(mill.outputInv,"vitriolite_shard")==4&&mill.inputInv.getStackInSlot(0).isEmpty(),"Millstone real ticking 1 to 4");record("ticked_millstone");
            need(count(basin.getOutputInventory(),"phosphorite_paste")==2,"Mixer real ticking output");record("ticked_mixer");
            report.addProperty("retort_state",retort.saveWithFullMetadata(level.registryAccess()).toString());need(retort.getItem(7).is(stack("pure_vitriolite_lining",1).getItem())&&retort.getItem(7).getCount()==1&&!retort.hasBatch(),"Manual retort bootstrap remains usable");record("ticked_retort");
            mixer.setSpeed(0);level.setBlockAndUpdate(BASIN.above(2),Blocks.AIR.defaultBlockState());basin=make(false);fill(basin,recipe("ceramic_substrate"));
            level.setBlockAndUpdate(BASIN.above(2),AllBlocks.MECHANICAL_PRESS.getDefaultState());press=(MechanicalPressBlockEntity)level.getBlockEntity(BASIN.above(2));press.initialize();phase=3;ticks=0;
        }
        if(phase==3){press.setSpeed(128);if(ticks<160)return;need(count(basin.getOutputInventory(),"ceramic_substrate")==2,"Press real ticking output");record("ticked_press");press.setSpeed(0);
            report.addProperty("passed",true);report.addProperty("world_ticks",ticks+650+20);report.addProperty("scope","Prepared machine fixtures with external test shaft speed; not Survival or ten-player capacity");save();server.saveEverything(true,true,true);done=passed=true;if(server.isDedicatedServer())server.halt(false);
        }
    }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;if(server.isDedicatedServer())server.halt(false);}}
}
