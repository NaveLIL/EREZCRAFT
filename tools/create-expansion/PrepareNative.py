"""Compile an isolated full-client regression from the accepted fleet fixture."""
from pathlib import Path
import argparse,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];HERE=Path(__file__).parent;S=ROOT/'.verification/create-expansion-r1'
p=argparse.ArgumentParser();p.add_argument('name');a=p.parse_args();assert a.name.startswith('expansion-native-')
d=json.loads((S/'candidate.json').read_text());candidate={**d['core']}
sources=S/'native-source';sources.mkdir(exist_ok=True)
t=(ROOT/'tools/renderbench/RenderFleetCheck.java').read_text(encoding='utf8')
t=t.replace('renderbench-native-','expansion-native-')
t=t.replace('"rd013_reload"};','"rd013_reload","expansion_showcase","expansion_shaders","expansion_reload"};')
t=t.replace('return name().startsWith("hummer")?', 'return name().startsWith("expansion")?-270:name().startsWith("hummer")?')
t=t.replace('case "empty"->task=', '''case "expansion_showcase"->task=s.submit(()->{camera();
 var l=level();int i=0;for(String id:List.of("tfmg:casting_basin","tfmg:steel_casing","tfmg:fluid_tank","create_winery:wine_cellar","create_winery:red_grape_bush","brewery:big_barrel","brewery:beer_mug","farm_and_charm:stove","createbigcannons:cannon_mount","createbigcannons:cast_iron_cannon_barrel")){
 var key=net.minecraft.resources.ResourceLocation.parse(id);var b=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(key);
 if(b==Blocks.AIR)continue;var at=new BlockPos(-8+(i%5)*3,101,-270+(i/5)*4);l.setBlockAndUpdate(at,b.defaultBlockState());i++;
 }
 var p=player();p.setYRot(0);var at=new BlockPos(7,101,-270);var stack=new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("brewery:netherite_brewingstation")));p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);stack.useOn(new net.minecraft.world.item.context.UseOnContext(p,net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at.below()),net.minecraft.core.Direction.UP,at.below(),false)));
 need(l.getBlockEntity(at) instanceof net.satisfy.brewery.core.block.entity.BrewstationBlockEntity,"Native brewery multiblock");
 var basin=(com.drmangotea.tfmg.content.machinery.metallurgy.casting_basin.CastingBasinBlockEntity)l.getBlockEntity(new BlockPos(-8,101,-270));basin.tank.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.core.registries.BuiltInRegistries.FLUID.get(net.minecraft.resources.ResourceLocation.parse("tfmg:molten_steel")),144),net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
 var barrelAt=new BlockPos(4,101,-263);var barrelStack=new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("brewery:barrel_main")));p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,barrelStack);barrelStack.useOn(new net.minecraft.world.item.context.UseOnContext(p,net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(barrelAt.below()),net.minecraft.core.Direction.UP,barrelAt.below(),false)));need(l.getBlockEntity(barrelAt) instanceof net.satisfy.brewery.core.block.entity.BigBarrelBlockEntity,"Native full barrel");p.teleportTo(l,8,104,-255,Set.of(),140,15);
 report.addProperty("new_content_blocks",i);report.addProperty("jei_loaded",net.neoforged.fml.ModList.get().isLoaded("jei"));
 for(String id:List.of("tfmg","createbigcannons","create_winery","brewery","farm_and_charm","foundation","architectury","ritchiesprojectilelib","erez_create_compat"))need(net.neoforged.fml.ModList.get().isLoaded(id),"Native loaded "+id);
});
            case "expansion_shaders"->{shaders(true);need(shadersInUse(),"New content with Complementary");}
            case "expansion_reload"->{shaders(false);task=mc().reloadResourcePacks();}
            case "empty"->task=''')
t=t.replace('else if(!name().equals("empty")&&!name().equals("eitan3"))','else if(!name().startsWith("expansion")&&!name().equals("empty")&&!name().equals("eitan3"))')
(sources/'RenderFleetCheck.java').write_text(t,encoding='utf8')
files=[sources/'RenderFleetCheck.java',*[ROOT/'tools/renderbench'/n for n in ['VertexBatchCheck.java','ColdFleetState.java']]]
classes=S/'native-classes';classes.mkdir(exist_ok=True);args=S/'native.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+(S/'compile-classpath.txt').read_text()+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+f.as_posix()+'"' for f in files),encoding='utf8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(S/'erez-renderbench-check.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_render_bench"\nversion="3"\ndisplayName="Owned expansion native acceptance"\n')
t=(ROOT/'tools/renderbench/PrepareNative.py').read_text(encoding='utf8').replace('renderbench-r1','create-expansion-r1').replace('renderbench-native-','expansion-native-').replace('vehicle-contacts-release/client','industrial-performance-release/client').replace('techmagic-0-1-0-alpha-43-roads-contacts','techmagic-0-1-0-alpha-44-industrial-performance').replace("data['sequence']==43","data['sequence']==44").replace('manifest.sequence,43','manifest.sequence,44').replace("candidate=json.loads((STAGE/'candidate.json').read_text())","expansion=json.loads((STAGE/'candidate.json').read_text());candidate=expansion['core']")
t=t.replace("shutil.copyfile(candidate['jar'],profile", "for row in expansion['mods']:\n shutil.copyfile(STAGE/'downloads'/row['filename'],profile/'mods'/row['filename'])\nshutil.copyfile(candidate['jar'],profile")
(S/'prepare-native-generated.py').write_text(t,encoding='utf8')
# The generated file uses its location to resolve ROOT; make that explicit.
t=t.replace('ROOT=Path(__file__).resolve().parents[2]', 'ROOT=Path('+repr(str(ROOT))+')')
t=t.replace("shutil.copyfile(candidate['jar'],profile","if expansion.get('compat'):shutil.copyfile(expansion['compat']['jar'],profile/'mods'/expansion['compat']['filename'])\nshutil.copyfile(candidate['jar'],profile")
(S/'prepare-native-generated.py').write_text(t,encoding='utf8')
subprocess.run(['C:/Users/Dimon/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe',str(S/'prepare-native-generated.py'),a.name],check=True)
profile=ROOT/'.verification'/a.name
shaderpacks=list((profile/'shaderpacks').glob('Complementary*.zip'));assert len(shaderpacks)==1
(profile/'config/iris.properties').write_text('shaderPack='+shaderpacks[0].name+'\nenableShaders=false\n')
print('FULL_NATIVE_89_PREPARED',profile)
