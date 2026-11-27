"""Run the existing native fleet regression against the NTM candidate, not an old pack."""
from pathlib import Path
import argparse,hashlib,json,shutil,subprocess,sys,zipfile
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--cold',action='store_true');p.add_argument('--heap-mib',type=int,default=10240);p.add_argument('--production-paths-only',action='store_true');p.add_argument('--vehicle-core',action='store_true');p.add_argument('--fixture-only',action='store_true');a=p.parse_args()
profile=ROOT/'.verification'/a.name
assert a.name.startswith('ntm-native-') and a.name.replace('-','').isalnum()
if not a.cold and not a.fixture_only:subprocess.run([sys.executable,str(ROOT/'tools/ntm/PrepareNative.py'),a.name,'--heap-mib',str(a.heap_mib)],check=True)
elif a.fixture_only:assert (profile/'.owned-ntm-native').exists() and not (profile/'saves').exists() and not a.cold
else:
    assert (profile/'.owned-ntm-native').exists()
    previous=json.loads((profile/'ntm-native-validation.json').read_text());assert previous['passed']
    (profile/'ntm-fleet-warm.json').write_text(json.dumps(previous,indent=2)+'\n')
classes=OUT/('fleet-cold-classes' if a.cold else 'fleet-native-classes');classes.mkdir(exist_ok=True)
core=json.loads((OUT/'vehicle-core-candidate.json').read_text()) if a.vehicle_core else None
if core and not a.cold and not a.fixture_only:
    old=next((profile/'mods').glob('interstice-*.jar'));assert hashlib.sha256(old.read_bytes()).hexdigest()==core['base_sha256']
    replacement=Path(core['jar']);assert hashlib.sha256(replacement.read_bytes()).hexdigest()==core['sha256'];old.unlink();shutil.copyfile(replacement,profile/'mods'/replacement.name)
sources=OUT/('fleet-cold-src' if a.cold else 'fleet-native-src');sources.mkdir(exist_ok=True)
names=['ColdRenderCheck.java','ColdFleetState.java'] if a.cold else ['RenderFleetCheck.java','ColdFleetState.java','VertexBatchCheck.java']
if core and not a.cold:names.append('CollisionSnapshotCheck.java')
for name in names:
    s=(ROOT/('tools/ntm' if name=='CollisionSnapshotCheck.java' else 'tools/renderbench')/name).read_text(encoding='utf-8').replace('/.verification/renderbench-native-','/.verification/ntm-native-').replace('renderbench-validation.json','ntm-native-validation.json')
    if name=='RenderFleetCheck.java':
        s=s.replace('report.addProperty("dh_loaded",','report.addProperty("heap_max",Runtime.getRuntime().maxMemory());report.addProperty("garbage_collectors",java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().map(b->b.getName()).toList().toString());report.addProperty("dh_loaded",')
    if a.production_paths_only and name=='RenderFleetCheck.java':
        s=s.replace('"hummer3_original",','').replace('"rd013_original",','').replace('case "hummer3_original"','case "hummer3_batch"').replace('case "rd013_original"','case "rd013_batch"')
        s=s.replace('report.add("vertex_parity",VertexBatchCheck.run());','report.addProperty("production_paths_only",true);report.addProperty("core_preserved_from_signed_alpha46",true);')
    if core:
        s=s.replace('report.addProperty("core_preserved_from_signed_alpha46",true);','report.addProperty("vehicle_geometry_preserved_from_signed_alpha46",true);report.add("collision_snapshot_concurrency",CollisionSnapshotCheck.run());')
        if name=='RenderFleetCheck.java':
            # Eitan uses its existing renderer, not VehicleQuadBatch. Its extra
            # mechanism stages must obey the same counters as the eitan3 stage.
            s=s.replace('!name().equals("eitan3")','!name().startsWith("eitan")')
            s=s.replace('"eitan3",','"eitan3","eitan_open","eitan_closed",').replace('static HummerController hummer;','static HummerController hummer;static EitanController eitan;')
            s=s.replace('case "hummer3_batch"->', 'case "eitan_open"->task=s.submit(()->{eitan=controller(bodies.getFirst(),EitanController.class);serviceCamera(eitan.world(4,4,6));});\ncase "eitan_closed"->task=s.submit(()->{for(int i=0;i<eitan.target.length;i++)need(eitan.mechanism(player(),i,false),"Eitan close "+i);});\ncase "hummer3_batch"->')
            s=s.replace('if(name().equals("hummer_open")||name().equals("hummer_closed"))for', 'if(name().equals("eitan_open")||name().equals("eitan_closed"))for(int i=0;i<eitan.progress.length;i++)need(name().equals("eitan_open")&&i!=1?eitan.progress[i]>.999:eitan.progress[i]<.001,"Eitan mechanism incomplete "+i);\nif(name().equals("hummer_open")||name().equals("hummer_closed"))for')
            s=s.replace('(name().equals("hummer_open")||name().equals("rd01_open"))&&!mechanismIssued','(name().equals("eitan_open")||name().equals("hummer_open")||name().equals("rd01_open"))&&!mechanismIssued')
            s=s.replace('if(name().equals("hummer_open")){hummer=controller','if(name().equals("eitan_open")){for(int i=0;i<eitan.target.length;i++)if(i!=1)need(eitan.mechanism(player(),i,true),"Eitan open "+i);}else if(name().equals("hummer_open")){hummer=controller')
        if name in ['RenderFleetCheck.java','ColdRenderCheck.java']:
            s=s.replace('report.addProperty("passed",true);','need(!Files.readString(mc().gameDirectory.toPath().resolve("logs/latest.log")).contains("CCL has caught an exception whilst rendering a block"),"No swallowed block renderer exception");report.addProperty("passed",true);')
    (sources/name).write_text(s,encoding='utf-8')
info=json.loads((OUT/'candidate.json').read_text())
cp=(str(core['jar']).replace('\\','/')+';' if core else '')+(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8').strip()+';'+(OUT/info['name']).as_posix()
args=OUT/'fleet-native.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+''.join('"'+(sources/name).as_posix()+'"\n' for name in names),encoding='utf-8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
fixture=profile/'mods/erez-ntm-native.jar'
with zipfile.ZipFile(fixture,'w',zipfile.ZIP_DEFLATED) as z:
    for f in sorted(classes.rglob('*.class')):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_render_bench"\nversion="1"\ndisplayName="Disposable NTM fleet regression"\n')
r=json.loads((profile/'ntm-fixture.json').read_text());r['fleet_fixture_sha256']=hashlib.sha256(fixture.read_bytes()).hexdigest();r['fleet_cold']=a.cold;r['production_paths_only']=a.production_paths_only
if core:r['vehicle_core']=core
(profile/'ntm-fixture.json').write_text(json.dumps(r,indent=2))
if a.cold:
    # The warm receipt is archived above. A successful process exit must never
    # be mistaken for a new cold result when the cold fixture did not finish.
    (profile/'ntm-native-validation.json').unlink()
print(json.dumps({'fleet_prepared':str(profile),'cold':a.cold,'jars':len(list((profile/'mods').glob('*.jar')))}))
