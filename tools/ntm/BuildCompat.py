"""Build a separate compatibility addon; the downloaded NTM JAR stays unmodified."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
source=ROOT/'integrations/ntm-compat/src';classes=OUT/'compat-classes';classes.mkdir(exist_ok=True)
old=classes/'pro/erez/ntmcompat/RadiationFmaMixin.class'
if old.exists():old.unlink()
cp=(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf-8').strip()
info=json.loads((OUT/'candidate.json').read_text())
cp+=';'+(OUT/info['name']).as_posix()+';'+next((ROOT/'.verification/social-economy-r1/client/mods').glob('*parties*jar')).as_posix()
cp+=';'+next(Path('C:/Users/Dimon/.gradle/caches/modules-2/files-2.1/io.github.llamalad7/mixinextras-neoforge/0.5.3').rglob('*.jar')).as_posix()
args=OUT/'compat.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+''.join('"'+p.as_posix()+'"\n' for p in sorted(source.rglob('*.java'))),encoding='utf-8')
bin=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin'
subprocess.run([str(bin/'javac.exe'),'@'+str(args)],check=True)
subprocess.run([str(bin/'javac.exe'),'-cp',str(classes),'-d',str(classes),str(ROOT/'tools/ntm/ExactFmaCheck.java')],check=True)
check=subprocess.check_output([str(bin/'java.exe'),'-Xmx256m','-cp',str(classes),'ExactFmaCheck'],text=True)
proof=json.loads(check);assert proof['passed'];(OUT/'fma-exact-check.json').write_text(json.dumps(proof,indent=2))
with zipfile.ZipFile(OUT/'erez-ntm-math-check.jar','w',zipfile.ZIP_DEFLATED) as z:
    for rel in ['ExactFmaCheck.class','pro/erez/ntmcompat/ExactFma.class']:z.write(classes/rel,rel)
bench=subprocess.check_output([str(bin/'java.exe'),'-Xmx256m','-XX:-UseFMA','-cp',str(classes),'ExactFmaCheck','bench'],text=True)
(OUT/'fma-software-bench.json').write_text(bench)
jar=OUT/'erez-ntm-compat-0.1.0-candidate.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
    for f in (classes/'pro').rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
    z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_ntm_compat"\nversion="0.1.0"\ndisplayName="EREZ NTM Compatibility"\n[[mixins]]\nconfig="erez-ntm-compat.mixins.json"\n[[dependencies.erez_ntm_compat]]\nmodId="hbm"\ntype="required"\nversionRange="[1.0.0-beta.14]"\nordering="AFTER"\nside="BOTH"\n[[dependencies.erez_ntm_compat]]\nmodId="openpartiesandclaims"\ntype="required"\nversionRange="[0.33.0]"\nordering="AFTER"\nside="BOTH"\n')
    z.writestr('erez-ntm-compat.mixins.json',json.dumps({'required':True,'minVersion':'0.8','package':'pro.erez.ntmcompat.mixin','compatibilityLevel':'JAVA_21','mixins':['RadiationFmaMixin','NoiseFmaMixin','NoiseAccumulatorFmaMixin','UniformDecayMixin','SnapshotAccess','WorkAccess','BulkClaimMixin','NukeEntityClaimMixin','SubLevelNukeClaimMixin','SubLevelPushClaimMixin','NukeDamageScopeMixin','NukeVisibilityScopeMixin','NukeRayLevelMixin','LoadedRadiationRayMixin','FalloutPriorityChunksMixin'],'client':['NtmBakeCacheMixin'],'injectors':{'defaultRequire':1}}))
with zipfile.ZipFile(jar) as z:entries={n:z.read(n) for n in z.namelist()}
with zipfile.ZipFile(jar,'w') as z:
    for name,data in sorted(entries.items()):
        entry=zipfile.ZipInfo(name,(2026,11,5,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED;entry.create_system=3;entry.external_attr=0o644<<16
        z.writestr(entry,data)
receipt={'jar':str(jar),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest(),'fma_check':proof,'software_bench':json.loads(bench),'status':'candidate-not-production'}
(OUT/'compat-candidate.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt))
