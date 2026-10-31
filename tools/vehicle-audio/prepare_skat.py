from pathlib import Path
import subprocess,os,zipfile,argparse
p=argparse.ArgumentParser();p.add_argument('--name',default='vehicle-native-skat-r1');p.add_argument('--fleet',action='store_true');p.add_argument('--direct',action='store_true');a=p.parse_args()
root=Path(__file__).resolve().parents[2];python=os.sys.executable;name=a.name;assert name.startswith('vehicle-native-skat-');profile=root/'.verification'/name
import json
owner=json.loads((root/'.verification/settings-audio-r1/owner-path.json').read_text('utf8'))['instance']
if not profile.exists():subprocess.run([python,str(Path(__file__).with_name('prepare.py')),name,'--service','--settings-source',owner]+(['--fleet'] if a.fleet else [])+(['--direct'] if a.direct else []),check=True)
else:assert not (profile/'saves').exists()
base=(profile/'javac.args').read_text('utf8');cp=base.split('-cp "',1)[1].split('"',1)[0];classes=profile/'skat-classes';classes.mkdir(exist_ok=True)
source=Path(__file__).with_name('SkatContinuousCheck.java');settler=Path('D:/repos/erezcraft/tools/ocean-smoke/NativeChunkSettler.java')
if a.direct:source=root/'tools/radio-hub/SkatDirectCheck.java'
args=profile/'skat-javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+source.as_posix()+'"\n"'+settler.as_posix()+'"\n','utf8')
subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(profile/'mods/erez-vehicle-check.jar') as z:metadata=z.read('META-INF/neoforge.mods.toml')
with zipfile.ZipFile(profile/'mods/erez-vehicle-check.jar','w') as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml',metadata)
print('SKAT_CONTINUOUS_PROFILE_READY')
