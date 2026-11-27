"""Reopen the same owned saved world in a new JVM, never copy a world."""
from pathlib import Path
import argparse,hashlib,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];HERE=Path(__file__).parent;STAGE=ROOT/'.verification/renderbench-r1'
p=argparse.ArgumentParser();p.add_argument('name');a=p.parse_args();assert a.name.startswith('renderbench-native-')
profile=ROOT/'.verification'/a.name
assert (profile/'cold-fleet.json').is_file() and (profile/'saves/fleet-owned/level.dat').is_file()
report=profile/'renderbench-validation.json';assert json.loads(report.read_text())['passed']
warm=profile/'warm-renderbench-validation.json';assert not warm.exists();report.rename(warm)
candidate=json.loads((profile/'industrial-fixture.json').read_text())['core'];jar=profile/'mods'/Path(candidate['jar']).name
assert hashlib.sha256(jar.read_bytes()).hexdigest()==candidate['sha256']
cp=jar.as_posix()+';'+re.search(r'-cp "([^"]+)"',(ROOT/'.verification/rd01-native-r2/javac.args').read_text()).group(1)
classes=STAGE/'cold-test-classes'/a.name;classes.mkdir(parents=True,exist_ok=True)
args=STAGE/'cold-test.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+(HERE/n).as_posix()+'"' for n in ['ColdFleetState.java','ColdRenderCheck.java'])+'\n')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-renderbench-check.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_render_bench"\nversion="2"\ndisplayName="Owned cold fleet acceptance"\n')
(profile/'cold-preparation.json').write_text(json.dumps(dict(same_world=True,world_copied=False,core_sha256=candidate['sha256'],warm_report_sha256=hashlib.sha256(warm.read_bytes()).hexdigest(),test_addon_sha256=hashlib.sha256((profile/'mods/erez-renderbench-check.jar').read_bytes()).hexdigest()),indent=2)+'\n')
print('COLD_READY',profile)
