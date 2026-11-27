"""Use only the stopped, explicitly marked disposable full-modpack server."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/hummer-r1'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','status','cold']);a=p.parse_args()
common='''from pathlib import Path
import subprocess,json,hashlib,shutil
data=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');name='erezcraft-vehicle-motion-check-20261031'
assert (data/'.owned-eitan-r14').is_file()
run=lambda args:subprocess.check_output(args,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''
def run(code,label):
 r=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,text=True,capture_output=True,encoding='utf8',timeout=55)
 assert r.returncode==0,r.stderr[-2000:]
 d=json.loads(r.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
if a.phase=='prepare':
 candidate=json.loads((STAGE/'candidate.json').read_text(encoding='utf8'));check=STAGE/'erez-hummer-dedicated-check.jar'
 for f,target in [(Path(candidate['jar']),'/tmp/erez-hummer-candidate.jar'),(check,'/tmp/erez-hummer-dedicated-check.jar')]:subprocess.run(['scp','-q','-o','BatchMode=yes',str(f),'minecraft:'+target],check=True,timeout=45)
 run('info='+repr(candidate)+'\n'+'''assert run(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
assert not (data/'.hummer-cold.json').exists()
assert shutil.disk_usage(data).free>2*1024**3
mem=dict((line.split(':')[0],int(line.split()[1])) for line in Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemAvailable:'));assert mem['MemAvailable']>5*1024**2
mods=data/'mods';old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0]) in {'021b494829adf04e7c2e287b34108d048973e945ac87e068b1efc12b05d11b01',info['sha256']}
source=Path('/tmp/erez-hummer-candidate.jar');assert sha(source)==info['sha256'];target=mods/Path(info['jar']).name
shutil.copyfile(source,target)
if old[0]!=target:old[0].unlink()
shutil.copyfile('/tmp/erez-hummer-dedicated-check.jar',mods/'erez-hummer-dedicated-check.jar')
run(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False,sha256=info['sha256'])))
''','dedicated-start.json')
elif a.phase=='cold':
 run('''assert run(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'hummer-server-validation.json').read_text());assert report['passed'] and not report['cold'];assert (data/'.hummer-cold.json').is_file()
run(['docker','start',name]);print(json.dumps(dict(cold_starting=True,production_changed=False)))
''','dedicated-cold-start.json')
else:
 run('''state=json.loads(run(['docker','inspect','--format','{{json .State}}',name]));p=data/'hummer-server-validation.json';report=json.loads(p.read_text()) if p.exists() else {}
log=(data/'logs/latest.log').read_text(errors='replace');errors=[line[:300] for line in log.splitlines() if any(x in line for x in ['Exception in server tick loop','Error whilst ticking','IllegalStateException','NoSuchMethodError','Mixin apply failed'])]
print(json.dumps(dict(state=state['Status'],report=report,dh_loaded='Distant Horizons' in log,errors=errors[-8:],production_changed=False)))
''','dedicated-status.json')
