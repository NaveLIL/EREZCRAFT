"""Exact movement patch; never copies worlds or touches other mods."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/vehicle-motion-release'
INFO=json.loads((STAGE/'input.json').read_text(encoding='utf8'))
COMMON=r'''
from pathlib import Path
import subprocess,json,hashlib,os,shutil
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/vehicle-motion-20261031';stage.mkdir(exist_ok=True)
mods=root/'data/mods';name='erezcraft-minecraft-1'
old='interstice-0.7.0-preview.130-eitan-stability.jar';new='interstice-0.7.0-preview.131-vehicle-motion.jar'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
run=lambda a:subprocess.check_output(a,text=True).strip()
'''
def execute(code,label):
 p=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=COMMON+'info='+repr(INFO)+'\n'+code,capture_output=True,text=True,encoding='utf8',timeout=60)
 if p.returncode:raise RuntimeError(p.stderr)
 d=json.loads(p.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
def install():
 proof=json.loads((STAGE/'dedicated-cold.json').read_text());assert proof['passed'] and proof['jar_sha256']==INFO['jar_sha256']
 native=json.loads((STAGE/'native.json').read_text());assert native['passed'] and native['jar_sha256']==INFO['jar_sha256']
 subprocess.run(['scp','-q','-o','BatchMode=yes',str(STAGE/'native.json'),'minecraft:/tmp/erez-vehicle-motion-native.json'],check=True,timeout=60)
 subprocess.run(['scp','-q','-o','BatchMode=yes',INFO['jar'],'minecraft:/tmp/erez-vehicle-motion-131.jar'],check=True,timeout=60)
 execute(r'''
assert not (stage/'installed.json').exists(),'Already installed'
assert 'There are 0 ' in run(['docker','exec',name,'rcon-cli','list']),'Players still online'
native=Path('/tmp/erez-vehicle-motion-native.json').read_bytes();(stage/'native.json').write_bytes(native);native=json.loads(native);assert native['passed'] and native['jar_sha256']==info['jar_sha256']
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==67 and before[old]==info['base_jar_sha256']
source=Path('/tmp/erez-vehicle-motion-131.jar');assert sha(source)==info['jar_sha256']
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json'] if p.exists()}
props=dict(l.split('=',1) for l in (root/'data/server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
(stage/'before.json').write_text(json.dumps(dict(mods=before,preserve=preserve,properties=props)))
shutil.copyfile(source,stage/new)
run(['docker','exec',name,'rcon-cli','save-all flush'])
run(['docker','stop','-t','40',name])
assert run(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
pending=mods/(new+'.pending');shutil.copyfile(source,pending);assert sha(pending)==info['jar_sha256']
os.replace(pending,mods/new);(mods/old).unlink()
assert len(list(mods.glob('*.jar')))==67
run(['docker','start',name])
(stage/'installed.json').write_text(json.dumps(info))
print(json.dumps(dict(installed=True,mod_version=info['mod_version'],jar_sha256=info['jar_sha256'],backups_created=False,worlds_replaced=False)))
''','installed.json')
def accept():
 execute(r'''
state=json.loads(run(['docker','inspect','--format','{{json .State}}',name]));assert state['Running'] and state['Health']['Status']=='healthy'
log=(root/'data/logs/latest.log').read_text(errors='replace');assert 'Done (' in log and info['mod_version'] in log and 'Distant Horizons' in log
assert not any(s in log for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
before=json.loads((stage/'before.json').read_text());after={p.name:sha(p) for p in mods.glob('*.jar')}
assert len(after)==67 and after[new]==info['jar_sha256'] and all(after[n]==h for n,h in before['mods'].items() if n!=old)
assert all(sha(root/n)==h for n,h in before['preserve'].items())
props=dict(l.split('=',1) for l in (root/'data/server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'));assert props==before['properties']
assert (root/'data/erezcraft/level.dat').is_file()
print(json.dumps(dict(passed=True,mod_version=info['mod_version'],jar_sha256=info['jar_sha256'],dh_loaded=True,healthy=True,other_jars_unchanged=66,settings_preserved=True,worlds_replaced=False,players=run(['docker','exec',name,'rcon-cli','list']),tps=run(['docker','exec',name,'rcon-cli','neoforge tps']))))
''','server-deployed.json')
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('phase',choices=['install','accept']);a=p.parse_args();globals()[a.phase]()
