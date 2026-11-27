"""Exercise a real rotating Create contraption alongside NTM, with shader instancing."""
from pathlib import Path
import argparse,hashlib,json,subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--fixture-only',action='store_true');a=p.parse_args()
if not a.fixture_only:subprocess.run([sys.executable,str(R/'tools/ntm/PrepareNative.py'),a.name,'--heap-mib','7168','--vehicle-core'],check=True)
profile=R/'.verification'/a.name
assert (profile/'.owned-ntm-native').exists() and not (profile/'saves').exists() and not (profile/'logs').exists()
s=(R/'tools/ntm/NativeCheck.java').read_text()
s=s.replace('static int stage;', '''static int stage;static boolean bearingStarted;static float rotationStart;
    static final BlockPos BEARING=new BlockPos(10,102,7);
    static com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity bearing(){return (com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity)level().getBlockEntity(BEARING);}
    static com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity clientBearing(){return (com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity)mc().level.getBlockEntity(BEARING);}
    static void rotation(String name){
        var b=clientBearing();need(b!=null&&b.isRunning(),"Client bearing running "+name);
        float delta=Math.abs(net.minecraft.util.Mth.wrapDegrees(b.getInterpolatedAngle(1)-rotationStart));
        report.addProperty("rotation_degrees_"+name,delta);need(delta>1,"Actual client contraption rotates "+name);
        var backend=dev.engine_room.flywheel.api.backend.BackendManager.currentBackend();
        report.addProperty("flywheel_backend_"+name,String.valueOf(dev.engine_room.flywheel.api.backend.Backend.REGISTRY.getId(backend)));
        need(dev.engine_room.flywheel.api.backend.BackendManager.isBackendOn(),"Flywheel remains enabled "+name);
    }
''')
s=s.replace('l.setDayTime(6000);', '''
                    if(!cold){
                        var motor=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor")).defaultBlockState();
                        var bearing=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:mechanical_bearing")).defaultBlockState();
                        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
                        need(motor.hasProperty(facing)&&bearing.hasProperty(facing),"Vertical kinetic drive states");
                        l.setBlockAndUpdate(BEARING.below(),motor.setValue(facing,Direction.UP));l.setBlockAndUpdate(BEARING,bearing.setValue(facing,Direction.UP));
                        var top=BEARING.above();l.setBlockAndUpdate(top,Blocks.SLIME_BLOCK.defaultBlockState());
                        l.setBlockAndUpdate(top.east(),Blocks.RED_WOOL.defaultBlockState());l.setBlockAndUpdate(top.west(),Blocks.BLUE_WOOL.defaultBlockState());
                        l.setBlockAndUpdate(top.north(),Blocks.YELLOW_WOOL.defaultBlockState());l.setBlockAndUpdate(top.south(),Blocks.WHITE_WOOL.defaultBlockState());
                    }
                    need(com.hbm.entity.effect.EntityFalloutRain.statFac(l,8,64.5,101,.5).getScale()==8,"Fallout compatibility mixins linked in actual integrated server");
                    report.addProperty("flywheel_version",net.neoforged.fml.ModList.get().getModContainerById("flywheel").orElseThrow().getModInfo().getVersion().toString());
                    l.setDayTime(6000);''')
s=s.replace('18,108,21,Set.of(),165,12','12,106,17,Set.of(),180,12')
s=s.replace('case 1->{if(after(12000)){', '''case 1->{
                if(!bearingStarted&&after(1500)){bearingStarted=true;task=mc.getSingleplayerServer().submit(()->{
                    ((com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity)level().getBlockEntity(BEARING.below())).generatedSpeed.setValue(24);
                    need(bearing().getSpeed()!=0,"Actual Create kinetic network powers bearing");if(!cold)bearing().assemble();
                    need(bearing().isRunning()&&bearing().getMovedContraption()!=null,"Real controlled contraption assembled");
                    need(bearing().getMovedContraption().getContraption().getBlocks().size()>=5,"Five-block rotor actually moved into contraption");
                });return;}
                if(after(12000)){rotationStart=clientBearing().getInterpolatedAngle(1);''')
s=s.replace('endFrames("machines_sodium");','endFrames("machines_sodium");rotation("sodium");')
s=s.replace('capture("machines-complementary");beginFrames();','capture("machines-complementary");rotationStart=clientBearing().getInterpolatedAngle(1);beginFrames();')
s=s.replace('endFrames("machines_complementary");','endFrames("machines_complementary");rotation("complementary");')
s=s.replace('capture("machines-reload");report.addProperty','need(clientBearing().isRunning(),"Contraption retained after full resource reload");capture("machines-reload");report.addProperty')
src=S/'interop-src';src.mkdir(exist_ok=True);(src/'NativeCheck.java').write_text(s,encoding='utf-8')
ntm=next((profile/'mods').glob('ntm-decentralized-*.jar'))
with zipfile.ZipFile(ntm) as z:
    name=next(n for n in z.namelist() if n.startswith('META-INF/jarjar/flywheel-') and n.endswith('.jar'))
    dep=S/'interop-flywheel.jar';dep.write_bytes(z.read(name))
cp=str(dep.resolve()).replace('\\','/')+';'+(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()+';'+str(ntm.resolve()).replace('\\','/')
classes=S/'interop-classes';classes.mkdir(exist_ok=True)
args=S/'interop.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(src/'NativeCheck.java').as_posix()+'"\n',encoding='utf-8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=profile/'mods/erez-ntm-native.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_native"\nversion="1"\ndisplayName="Disposable NTM Create interop check"\n')
f=profile/'ntm-fixture.json';d=json.loads(f.read_text());d['interop_fixture_sha256']=hashlib.sha256(jar.read_bytes()).hexdigest();d['actual_flywheel_compile_sha256']=hashlib.sha256(dep.read_bytes()).hexdigest();f.write_text(json.dumps(d,indent=2)+'\n')
print(json.dumps({'interop_prepared':str(profile),'worlds_copied':False,'graphics_changed':False}))
