from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/hummer-command-fix';info=json.loads((STAGE/'core.json').read_text(encoding='utf8'))
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','status']);a=p.parse_args()
common=r'''from pathlib import Path
import subprocess,json,hashlib,shutil
data=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');name='erezcraft-vehicle-motion-check-20261031'
assert (data/'.owned-eitan-r14').is_file();r=lambda args:subprocess.check_output(args,text=True).strip();sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''+f'info={info!r}\n'
def remote(code,label):
 q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,text=True,capture_output=True,encoding='utf8',timeout=50);assert q.returncode==0,q.stderr[-2000:]
 d=json.loads(q.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
if a.phase=='prepare':
 for f,dest in [(Path(info['jar']),'/tmp/erez-hummer147-core.jar'),(STAGE/'erez-hummer-command-check.jar','/tmp/erez-hummer147-check.jar')]:subprocess.run(['scp','-q','-o','BatchMode=yes',str(f),'minecraft:'+dest],check=True,timeout=50)
 remote('''assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited';assert not (data/'hummer-command-check.json').exists()
mods=data/'mods';accepted={'3f54cb8a2e9a505dc56c1cbc1a3471e4433f75bda0e3c1c2225dac8f309dce8a',info['base_sha256']};old=[p for p in mods.glob('*.jar') if sha(p) in accepted];assert len(old)==1
oldcheck=mods/'erez-hummer-dedicated-check.jar'
if oldcheck.exists():oldcheck.rename(oldcheck.with_suffix('.jar.disabled'))
source=Path('/tmp/erez-hummer147-core.jar');assert sha(source)==info['sha256'];target=mods/('interstice-'+info['version']+'.jar');assert not target.exists();shutil.copyfile(source,target);old[0].unlink()
shutil.copyfile('/tmp/erez-hummer147-check.jar',mods/'erez-hummer-command-check.jar');r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
''','probe-start.json')
else:
 remote('''state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));path=data/'hummer-command-check.json';report=json.loads(path.read_text()) if path.exists() else {}
log=(data/'logs/latest.log').read_text(errors='replace');errors=[l[:220] for l in log.splitlines() if any(s in l for s in ['IllegalStateException','Exception in server tick loop','Mixin apply failed','NoSuchMethodError'])]
print(json.dumps(dict(passed=report.get('passed',False) and state['Status']=='exited' and state['ExitCode']==0,state=state['Status'],report=report,dh_loaded='Distant Horizons' in log,errors=errors[-4:])))
''','probe-status.json')
