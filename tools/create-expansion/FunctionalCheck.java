package pro.erez.launcher.ocean;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import com.drmangotea.tfmg.content.machinery.metallurgy.casting_basin.CastingBasinBlockEntity;
import create_winery.block.entity.WineCellarBlockEntity;
import net.satisfy.brewery.core.block.entity.BrewstationBlockEntity;
import net.satisfy.brewery.core.item.DrinkBlockItem;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

/** Disposable world integration fixture. Uses normal tickers and production durations. */
@Mod("erez_expansion_functional")
@EventBusSubscriber(modid="erez_expansion_functional")
public final class FunctionalCheck {
 static final Path FILE=Path.of("expansion-functional.json");
 static final BlockPos CAST=new BlockPos(2,110,2),BLOCKED=CAST.offset(3,0,0),WINE=new BlockPos(2,110,8),WINE_FULL=WINE.offset(3,0,0),BEER=new BlockPos(10,110,4),WHISKY=new BlockPos(10,110,10),MOUNT=new BlockPos(38,110,2);
 static int ticks;static boolean done,cold,resumeCold;static final JsonObject report=new JsonObject();static final JsonArray cases=new JsonArray();
 public static final JsonArray impacts=new JsonArray();static final JsonArray trajectory=new JsonArray();
 static boolean storageMoved,storageOnly;static ServerSubLevel storageBody;static final BlockPos STORE=new BlockPos(-20,110,8);static java.util.concurrent.CompletableFuture<?> storagePending;
 static ServerLevel level;static PitchOrientedContraptionEntity cannon;static ServerSubLevel target;public static final List<ServerSubLevel> targets=new ArrayList<>();static java.util.concurrent.CompletableFuture<?> pending;static int targetBlocksBefore;static boolean fired;
 static ResourceLocation id(String s){return ResourceLocation.parse(s);}
 static BlockState state(String s){var b=BuiltInRegistries.BLOCK.get(id(s));need(b!=Blocks.AIR,"Registered block "+s);return b.defaultBlockState();}
 static ItemStack item(String s,int n){var i=BuiltInRegistries.ITEM.get(id(s));need(i!=Items.AIR,"Registered item "+s);return new ItemStack(i,n);}
 static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static void check(boolean b,String why){var c=new JsonObject();c.addProperty("case",why);c.addProperty("passed",b);cases.add(c);System.out.println("EXPANSION_CASE "+c);}
 static void save(){try{report.add("cases",cases);report.addProperty("ticks",ticks);Files.writeString(FILE,new GsonBuilder().setPrettyPrinting().create().toJson(report));}catch(Exception e){throw new RuntimeException(e);}}
 static CastingBasinBlockEntity cast(BlockPos p){return (CastingBasinBlockEntity)level.getBlockEntity(p);}
 static WineCellarBlockEntity wine(BlockPos p){return (WineCellarBlockEntity)level.getBlockEntity(p);}
 static BrewstationBlockEntity brew(BlockPos p){return (BrewstationBlockEntity)level.getBlockEntity(p);}
 static void put(BlockPos p,String block){level.setBlockAndUpdate(p,state(block));}
 static void interact(BlockPos p,ItemStack stack)throws Exception{
  var player=FakePlayerFactory.getMinecraft(level);player.setItemInHand(InteractionHand.MAIN_HAND,stack);
  var st=level.getBlockState(p);var m=st.getBlock().getClass().getDeclaredMethod("useItemOn",ItemStack.class,BlockState.class,Level.class,BlockPos.class,net.minecraft.world.entity.player.Player.class,InteractionHand.class,BlockHitResult.class);m.setAccessible(true);
  m.invoke(st.getBlock(),stack,st,level,p,player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),Direction.UP,p,false));
 }
 static void station(BlockPos p)throws Exception{
  var player=FakePlayerFactory.getMinecraft(level);player.setYRot(0);
  var stack=item("brewery:netherite_brewingstation",1);player.setItemInHand(InteractionHand.MAIN_HAND,stack);level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
  var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p.below()),Direction.UP,p.below(),false)));
  // ItemStack.useOn reads its own stack, but placement context also reads the player's hand.
  if(!(level.getBlockEntity(p) instanceof BrewstationBlockEntity)){
   player.setItemInHand(InteractionHand.MAIN_HAND,stack);stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p.below()),Direction.UP,p.below(),false)));
  }
  need(brew(p)!=null,"Actual brewing station item placed "+p+" "+result);check(brew(p).getComponents().size()==5,"Five station components "+p);
 }
 static void charge(BlockPos p,String a,String b)throws Exception{
  var be=brew(p);be.addIngredient(item(a,1));be.addIngredient(item(b,1));be.addIngredient(item("farm_and_charm:yeast",1));
  check(!be.tryStart(),"No brewing without water and heat "+p);
  interact(p,item("minecraft:water_bucket",1));
  BlockPos oven=be.getComponents().stream().filter(q->BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).toString().equals("brewery:brew_oven")).findFirst().orElseThrow();
  interact(oven,item("minecraft:coal",1));check(be.tryStart(),"Water, coal and ingredients start production "+p);
 }
 static void cannonSetup(){
  level.setBlockAndUpdate(MOUNT,state("createbigcannons:cannon_mount").setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST));
  for(int x=0;x<5;x++){
   BlockPos p=MOUNT.offset(x-2,2,0);String name=x==4?"cast_iron_cannon_end":x>=2?"cast_iron_cannon_chamber":"cast_iron_cannon_barrel";
   level.setBlockAndUpdate(p,state("createbigcannons:"+name).setValue(BlockStateProperties.FACING,Direction.EAST));
   var be=level.getBlockEntity(p);var n=be.saveWithoutMetadata(level.registryAccess());var links=new ListTag();if(x>0)links.add(StringTag.valueOf("west"));if(x<4)links.add(StringTag.valueOf("east"));n.put("Connections",links);n.putString("Facing","east");be.loadWithComponents(n,level.registryAccess());
   if(x==3||x==2){String ammo=x==3?"powder_charge":"solid_shot";var st=state("createbigcannons:"+ammo);if(st.hasProperty(BlockStateProperties.FACING))st=st.setValue(BlockStateProperties.FACING,Direction.EAST);check(((BigCannonBlockEntity)be).cannonBehavior().tryLoadingBlock(new StructureBlockInfo(BlockPos.ZERO,st,null)),"Load cannon "+ammo);}
  }
 }
 static void inspectProducts(){
  check(cast(CAST).inventory.getStackInSlot(0).is(item("tfmg:steel_ingot",1).getItem())&&cast(CAST).inventory.getStackInSlot(0).getCount()==1&&cast(CAST).tank.isEmpty(),"144 mB molten steel -> one steel ingot, no extra output");
  check(cast(BLOCKED).inventory.getStackInSlot(0).is(Items.DIAMOND)&&cast(BLOCKED).inventory.getStackInSlot(0).getCount()==64,"Occupied casting output is preserved");
  check(wine(WINE).getItem(2).getCount()>=1&&!wine(WINE).getItem(2).isEmpty(),"Wine cellar produces wine with normal 600 tick duration");
  report.addProperty("full_cellar_inventory",wine(WINE_FULL).saveWithoutMetadata(level.registryAccess()).toString());
  check(wine(WINE_FULL).getItem(2).is(item("create_winery:merlot",1).getItem())&&wine(WINE_FULL).getItem(2).getCount()==wine(WINE_FULL).getItem(2).getMaxStackSize()&&wine(WINE_FULL).getItem(0).getCount()==1,"Full wine output retains input and output");
  for(var p:List.of(BEER,WHISKY)){var be=brew(p);var out=ItemStack.parseOptional(level.registryAccess(),be.saveWithoutMetadata(level.registryAccess()).getCompound("beer"));check(out.getCount()==3&&DrinkBlockItem.getQuality(out)==3,"Normal brewing duration produces three quality-3 drinks "+p);report.addProperty(p.equals(BEER)?"beer":"whisky",out.toString());check(be.getItem(0).isEmpty()&&be.getItem(1).isEmpty()&&be.getItem(2).isEmpty(),"Exactly three recipe ingredients consumed "+p);}
  report.add("impacts",impacts);report.add("trajectory",trajectory);report.addProperty("target_blocks_lost",targetBlocksBefore-targetBlockCount());check(impacts.asList().stream().anyMatch(v->v.getAsJsonObject().get("sable_target").getAsBoolean()),"Real projectile collision dispatch reaches the Sable target");
 }
 static int targetBlockCount(){int n=0;for(var body:targets){var b=body.getPlot().getBoundingBox();for(int x=b.minX();x<=b.maxX();x++)for(int y=b.minY();y<=b.maxY();y++)for(int z=b.minZ();z<=b.maxZ();z++)if(!level.getBlockState(new BlockPos(x,y,z)).isAir())n++;}return n;}
 static void targetSetup(){
  var groups=new ArrayList<List<BlockPos>>();var boxes=new ArrayList<BoundingBox3i>();var chunks=new HashSet<net.minecraft.world.level.ChunkPos>();
  for(var dir:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){
   var centre=MOUNT.relative(dir,20);int x0=centre.getX()-(dir.getAxis()==Direction.Axis.X?1:6),x1=centre.getX()+(dir.getAxis()==Direction.Axis.X?1:6),z0=centre.getZ()-(dir.getAxis()==Direction.Axis.Z?1:6),z1=centre.getZ()+(dir.getAxis()==Direction.Axis.Z?1:6);var list=new ArrayList<BlockPos>();
   for(int x=x0;x<=x1;x++)for(int y=108;y<=121;y++)for(int z=z0;z<=z1;z++){var pos=new BlockPos(x,y,z);level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());list.add(pos);chunks.add(new net.minecraft.world.level.ChunkPos(pos));}
   for(int x=x0-2;x<=x1+2;x++)for(int z=z0-2;z<=z1+2;z++)level.setBlockAndUpdate(new BlockPos(x,107,z),Blocks.BEDROCK.defaultBlockState());groups.add(list);boxes.add(new BoundingBox3i(x0,108,z0,x1,121,z1));
  }
  var tasks=chunks.stream().map(p->level.getChunkSource().getLightEngine().waitForPendingTasks(p.x,p.z)).toArray(java.util.concurrent.CompletableFuture[]::new);
  pending=java.util.concurrent.CompletableFuture.allOf(tasks).thenRunAsync(()->{for(int i=0;i<groups.size();i++){target=SubLevelAssemblyHelper.assembleBlocks(level,groups.get(i).getFirst(),groups.get(i),boxes.get(i));need(target!=null,"Sable target assembly");targets.add(target);}targetBlocksBefore=targetBlockCount();},level.getServer());
 }

 static int looseBeer(){int n=0;for(var e:level.getAllEntities())if(e instanceof net.minecraft.world.entity.item.ItemEntity v&&v.getItem().is(item("brewery:beer_barley",1).getItem()))n+=v.getItem().getCount();return n;}
 static int storedBeer(net.satisfy.brewery.core.block.entity.BigBarrelBlockEntity b){int n=0;for(int i=0;i<9;i++)n+=b.getDrink(i).getCount();return n;}
 static void storageSetup(){
  check(looseBeer()==0,"No preexisting loose beer in disposable fixture");
  if(!resumeCold){level.setBlockAndUpdate(STORE.below(),Blocks.STONE.defaultBlockState());var player=FakePlayerFactory.getMinecraft(level);player.setYRot(0);var barrel=item("brewery:barrel_main",1);player.setItemInHand(InteractionHand.MAIN_HAND,barrel);barrel.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(STORE.below()),Direction.UP,STORE.below(),false)));}
  var b=(net.satisfy.brewery.core.block.entity.BigBarrelBlockEntity)level.getBlockEntity(STORE);need(b!=null,"Actual barrel item placement");
  if(!resumeCold){var stack=item("brewery:beer_barley",7);need(b.insert(stack),"Barrel accepts drink stack");check(stack.isEmpty()&&storedBeer(b)==7,"Barrel accepts exactly seven drinks");}
  else check(storedBeer(b)==7,"Previously inserted seven drinks persist across another cold start");
  var cells=new ArrayList<BlockPos>();cells.add(STORE.below());for(int x=-23;x<=-17;x++)for(int y=110;y<=112;y++)for(int z=5;z<=11;z++){var p=new BlockPos(x,y,z);if(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getNamespace().equals("brewery"))cells.add(p);}report.addProperty("barrel_component_blocks",cells.size()-1);need(cells.size()==9,"Eight barrel blocks and support gathered");
  storagePending=level.getChunkSource().getLightEngine().waitForPendingTasks(-2,0).thenRunAsync(()->{int x0=cells.stream().mapToInt(BlockPos::getX).min().orElseThrow(),x1=cells.stream().mapToInt(BlockPos::getX).max().orElseThrow(),z0=cells.stream().mapToInt(BlockPos::getZ).min().orElseThrow(),z1=cells.stream().mapToInt(BlockPos::getZ).max().orElseThrow();storageBody=SubLevelAssemblyHelper.assembleBlocks(level,STORE,cells,new BoundingBox3i(x0,109,z0,x1,112,z1));need(storageBody!=null,"Barrel Sable assembly");},level.getServer());
 }
 static void unrelatedBarrelCheck()throws Exception{
  var p=STORE.offset(10,0,0);level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());var player=FakePlayerFactory.getMinecraft(level);player.setYRot(0);var stack=item("brewery:barrel_main",1);player.setItemInHand(InteractionHand.MAIN_HAND,stack);stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p.below()),Direction.UP,p.below(),false)));need(level.getBlockEntity(p)!=null,"Unrelated barrel placed");
  var scope=Class.forName("pro.erez.createcompat.TransferScope");scope.getMethod("enter",ServerLevel.class,Iterable.class).invoke(null,level,List.of(STORE));
  try{level.destroyBlock(p,true);}finally{scope.getMethod("leave").invoke(null);}
  int remaining=0;for(int x=p.getX()-2;x<=p.getX()+2;x++)for(int y=p.getY();y<=p.getY()+1;y++)for(int z=p.getZ()-2;z<=p.getZ()+2;z++)if(BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x,y,z)).getBlock()).getNamespace().equals("brewery"))remaining++;
  check(remaining==0,"Unrelated barrel dismantles normally inside another source transfer scope");
 }
 static void storageProgress(net.minecraft.server.MinecraftServer server)throws Exception{
  if(ticks>=70&&!storageMoved&&storagePending!=null&&storagePending.isDone()){
   storagePending.join();storageMoved=true;var bounds=storageBody.getPlot().getBoundingBox();BlockPos barrelPos=null;net.satisfy.brewery.core.block.entity.BigBarrelBlockEntity barrel=null;
   for(int x=bounds.minX();x<=bounds.maxX();x++)for(int y=bounds.minY();y<=bounds.maxY();y++)for(int z=bounds.minZ();z<=bounds.maxZ();z++){var p=new BlockPos(x,y,z);if(level.getBlockEntity(p) instanceof net.satisfy.brewery.core.block.entity.BigBarrelBlockEntity b){barrel=b;barrelPos=p;}}
   need(barrel!=null,"Relocated brewery barrel exists");report.addProperty("after_move_stored",storedBeer(barrel));report.addProperty("after_move_loose",looseBeer());report.addProperty("source_be_remains",level.getBlockEntity(STORE)!=null);check(level.getBlockEntity(STORE)==null&&storedBeer(barrel)+looseBeer()==7,"Sable relocation conserves barrel drinks without duplicate drops");level.destroyBlock(barrelPos,true);save();
  }
  if(storageMoved&&ticks>=120){report.addProperty("after_break_loose",looseBeer());check(looseBeer()==7,"Breaking relocated barrel drops seven drinks exactly once");finish(server);return;}
 }
 static void begin(net.minecraft.server.MinecraftServer server)throws Exception{
  need(Files.isRegularFile(Path.of(".owned-create-expansion")),"Disposable fixture marker");level=server.overworld();storageOnly=Files.isRegularFile(Path.of(".owned-create-expansion-storage-only"));report.addProperty("storage_only",storageOnly);cold=Files.exists(FILE);report.addProperty("cold",cold);
  if(cold){
   byte[] bytes=Files.readAllBytes(FILE);var previous=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
   resumeCold=previous.get("cold").getAsBoolean()&&previous.has("error")&&Set.of("java.lang.IllegalStateException: Barrel accepts drink","java.lang.IllegalStateException: All four barrel parts gathered").contains(previous.get("error").getAsString());
   if(resumeCold){
    need(!previous.get("passed").getAsBoolean(),"Expected fixture-only failure");String digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));Path archive=Path.of("expansion-functional-before-fixture-resume-"+digest.substring(0,12)+".json");need(!Files.exists(archive),"Fresh fixture resume receipt");Files.copy(FILE,archive);
    for(var c:previous.getAsJsonArray("cases")){need(c.getAsJsonObject().get("passed").getAsBoolean(),"Only completed positive stages may resume");cases.add(c);}
    report.addProperty("resumed_fixture_bulk_insert_contract",true);report.addProperty("prior_report_sha256",digest);
   }
  }
  for(int x=-3;x<=4;x++)for(int z=-3;z<=3;z++)level.setChunkForced(x,z,true);
 }
 static void finish(net.minecraft.server.MinecraftServer server)throws Exception{report.addProperty("passed",cases.asList().stream().allMatch(c->c.getAsJsonObject().get("passed").getAsBoolean()));save();done=true;server.saveEverything(false,true,true);server.halt(false);}
 @SubscribeEvent public static void tick(ServerTickEvent.Post event){if(done)return;var server=event.getServer();try{
  if(ticks++==0)begin(server);
  if(storageOnly){if(ticks==40)storageSetup();storageProgress(server);return;}
  if(ticks==40){
   if(cold){var old=JsonParser.parseString(Files.readString(resumeCold?Path.of("expansion-functional-warm.json"):FILE)).getAsJsonObject();need(old.get("warm_complete").getAsBoolean(),"Accepted warm production before cold");if(!resumeCold)check(brew(BEER).peekBeer()!=null&&brew(WHISKY).peekBeer()!=null,"Cold brewing products persist");check(wine(WINE).getItem(2).getCount()==old.get("wine_count").getAsInt(),"Cold wine inventory persists");
    for(var p:List.of(BEER,WHISKY)){if(!resumeCold){int n=0;while(brew(p).getBeer()!=null)n++;check(n==3&&brew(p).getBeer()==null,"Extraction conserves three drinks after cold "+p);}else check(brew(p).getBeer()==null,"Already extracted batches stay empty after another cold start "+p);}
    var biomes=server.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);int realm=0;for(var holder:biomes.holders().toList())if(holder.key().location().getNamespace().equals("interstice")){realm++;check(holder.tags().noneMatch(t->Set.of("minecraft:is_overworld","minecraft:is_forest","minecraft:is_taiga","minecraft:is_savanna","minecraft:is_nether").contains(t.location().toString())),"New biome modifiers exclude "+holder.key().location());}need(realm>=4,"Interstice biome registry");if(!resumeCold)unrelatedBarrelCheck();storageSetup();save();return;}
   put(CAST,"tfmg:casting_basin");put(BLOCKED,"tfmg:casting_basin");cast(BLOCKED).inventory.setStackInSlot(0,new ItemStack(Items.DIAMOND,64));
   for(var p:List.of(CAST,BLOCKED))check(cast(p).fluidCapability.fill(new FluidStack(BuiltInRegistries.FLUID.get(id("tfmg:molten_steel")),144),FluidAction.EXECUTE)==144,"Basin receives 144 mB "+p);
   put(WINE,"create_winery:wine_cellar");put(WINE_FULL,"create_winery:wine_cellar");wine(WINE).setItem(0,item("create_winery:red_grape_pomace",1));wine(WINE_FULL).setItem(0,item("create_winery:red_grape_pomace",1));wine(WINE_FULL).setItem(2,item("create_winery:merlot",64));
   station(BEER);station(WHISKY);charge(BEER,"brewery:hops","brewery:dried_barley");charge(WHISKY,"brewery:dried_barley","brewery:dried_oat");cannonSetup();targetSetup();save();
  }
  if(cold)storageProgress(server);
  if(!cold&&!fired&&ticks>=80&&pending.isDone()){pending.join();fired=true;var mount=(CannonMountBlockEntity)level.getBlockEntity(MOUNT);mount.onRedstoneUpdate(true,false,false,false,0);check(mount.isRunning(),"Cannon mount assembles connected cannon");var list=level.getEntitiesOfClass(PitchOrientedContraptionEntity.class,new AABB(MOUNT).inflate(12));need(!list.isEmpty(),"Cannon contraption entity exists");cannon=list.getFirst();var failures=rbasamoyai.createbigcannons.config.CBCConfigs.server().failure.disableAllFailure;boolean previous=failures.get();failures.set(true);report.addProperty("collision_fixture_random_failures_temporarily_disabled",true);try{cannon.tryFiringShot();}finally{failures.set(previous);}check(((MountedBigCannonContraption)cannon.getContraption()).hasFired,"Real cannon fires loaded shot with Sable installed");check(!level.getEntitiesOfClass(rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile.class,new AABB(MOUNT).inflate(30)).isEmpty(),"Solid shot entity launched (not a blank charge)");save();}
  if(!cold&&fired&&Set.of(81,85,90,100,120).contains(ticks)){for(var e:level.getAllEntities())if(e instanceof rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile shot){var row=new JsonObject();row.addProperty("tick",ticks);row.addProperty("position",shot.position().toString());row.addProperty("velocity",shot.getDeltaMovement().toString());trajectory.add(row);}}
  if(ticks==1400){inspectProducts();report.addProperty("wine_count",wine(WINE).getItem(2).getCount());report.addProperty("warm_complete",true);report.addProperty("passed",cases.asList().stream().allMatch(c->c.getAsJsonObject().get("passed").getAsBoolean()));save();Files.copy(FILE,Path.of("expansion-functional-warm.json"),StandardCopyOption.REPLACE_EXISTING);done=true;server.saveEverything(false,true,true);server.halt(false);}
 }catch(Throwable t){t.printStackTrace();report.addProperty("passed",false);report.addProperty("error",t.toString());save();done=true;server.halt(false);}}
}
