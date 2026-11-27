"""Operate only the existing marked, disposable vehicle probe on Minecraft host."""
from pathlib import Path
import argparse,json,subprocess,hashlib
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1'
p=argparse.ArgumentParser();p.add_argument('action',choices=['prepare','status','cold','retry']);a=p.parse_args()
info=json.loads((STAGE/'candidate.json').read_text(encoding='utf-8'))
common='''from pathlib import Path
import json,subprocess,hashlib,shutil
data=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');name='erezcraft-vehicle-motion-check-20261031'
assert (data/'.owned-eitan-r14').is_file()
r=lambda args:subprocess.check_output(args,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''+f'info={info!r}\n'
def remote(code,label):
 result=subprocess.run(['ssh.exe','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,encoding='utf-8',capture_output=True,timeout=50)
 assert result.returncode==0,result.stderr[-2000:]
 value=json.loads(result.stdout);(STAGE/label).write_text(json.dumps(value,indent=2)+'\n',encoding='utf-8');print(json.dumps(value));return value
if a.action=='prepare':
 for source,dest in [(Path(info['jar']),'/tmp/erez-rd01-core.jar'),(STAGE/'erez-rd01-dedicated-check.jar','/tmp/erez-rd01-check.jar')]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(source),'minecraft:'+dest],check=True,timeout=60)
 remote('''assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
assert not (data/'rd01-server-validation.json').exists() and not (data/'.rd01-cold.json').exists()
available=int([x.split()[1] for x in Path('/proc/meminfo').read_text().splitlines() if x.startswith('MemAvailable:')][0]);assert available>10*1024*1024
mods=data/'mods';before={p.name:sha(p) for p in mods.glob('*.jar')};old=[p for p in mods.glob('*.jar') if sha(p)==info['base_sha256']];assert len(old)==1
for p in mods.glob('erez-*-check.jar'):p.rename(p.with_suffix('.jar.disabled'))
source=Path('/tmp/erez-rd01-core.jar');assert sha(source)==info['sha256'];target=mods/('interstice-'+info['version']+'.jar');assert not target.exists();shutil.copyfile(source,target);old[0].rename(old[0].with_suffix('.jar.disabled'))
shutil.copyfile('/tmp/erez-rd01-check.jar',mods/'erez-rd01-dedicated-check.jar')
after={p.name:sha(p) for p in mods.glob('*.jar')};assert all(after.get(n)==h for n,h in before.items() if n!=old[0].name and not (n.startswith('erez-') and n.endswith('-check.jar')))
r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False,other_mods_preserved=True,available_kib=available)))
''','dedicated-start.json')
elif a.action=='retry':
 subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(STAGE/'erez-rd01-dedicated-check.jar'),'minecraft:/tmp/erez-rd01-check.jar'],check=True,timeout=60)
 remote('''assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
file=data/'rd01-server-validation.json';report=json.loads(file.read_text());assert not report['passed'] and not (data/'.rd01-cold.json').exists()
archived=data/'rd01-server-failed-fake-driver-r1.json';assert not archived.exists();file.rename(archived)
shutil.copyfile('/tmp/erez-rd01-check.jar',data/'mods/erez-rd01-dedicated-check.jar');r(['docker','start',name]);print(json.dumps(dict(retry_started=True,failed_evidence_preserved=True,production_changed=False)))
''','dedicated-retry-start.json')
elif a.action=='cold':
 remote('''assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'rd01-server-validation.json').read_text());assert report['passed'] and not report['cold'];assert (data/'.rd01-cold.json').exists()
(data/'rd01-server-warm-validation.json').write_text(json.dumps(report,indent=2)+'\\n');r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
''','dedicated-cold-start.json')
else:
 remote('''state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));file=data/'rd01-server-validation.json';report=json.loads(file.read_text()) if file.exists() else {}
log=(data/'logs/latest.log').read_text(errors='replace');errors=[line[:250] for line in log.splitlines() if any(t in line for t in ['IllegalStateException','Exception in server tick loop','Mixin apply failed','NoSuchMethodError'])]
print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],report=report,errors=errors[-4:],log_tail=[s[:200] for s in log.splitlines()[-3:]])))
''','dedicated-status.json')
