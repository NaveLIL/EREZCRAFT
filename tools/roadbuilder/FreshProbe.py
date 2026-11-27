"""Fresh isolated world on the real hardware; no account data or user worlds copied."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1'
p=argparse.ArgumentParser();p.add_argument('action',choices=['prepare','status','cold','retry-scout','retry-staged']);p.add_argument('--run',default='r1',choices=[f'r{i}' for i in range(1,25)]);p.add_argument('--chain',action='store_true');p.add_argument('--kind',choices=['standard','fleet'],default='standard');p.add_argument('--heap-gb',type=int,choices=[3,5],default=5);a=p.parse_args()
info=json.loads((STAGE/'candidate.json').read_text(encoding='utf-8'))
header='''from pathlib import Path
import subprocess,json,hashlib,os,shutil
data=Path('/opt/minecraft/erezcraft/staging/rd01-probe-20261101/data');name='erezcraft-rd01-probe-20261101'
r=lambda a:subprocess.check_output(a,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''+f'info={info!r}\nheap_gb={a.heap_gb}\nfleet={a.kind=="fleet"!r}\nchain_run={a.chain!r}\n'
if a.run!='r1':header=header.replace('rd01-probe-20261101','rd01-probe-20261101-'+a.run)
def remote(code,label):
 result=subprocess.run(['ssh.exe','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,encoding='utf-8',capture_output=True,timeout=60)
 assert result.returncode==0,result.stderr[-2500:]
 value=json.loads(result.stdout);(STAGE/(a.run+'-'+label)).write_text(json.dumps(value,indent=2)+'\n',encoding='utf-8');print(json.dumps(value))
if a.action=='prepare':
 for source,dest in [(Path(info['jar']),'/tmp/erez-rd01-fresh-core.jar'),(STAGE/'erez-rd01-dedicated-check.jar','/tmp/erez-rd01-fresh-check.jar')]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(source),'minecraft:'+dest],check=True,timeout=60)
 remote('''assert not data.exists();old=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');assert (old/'.owned-eitan-r14').is_file()
available=int([x.split()[1] for x in Path('/proc/meminfo').read_text().splitlines() if x.startswith('MemAvailable:')][0]);assert available>(heap_gb+4)*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-vehicle-motion-check-20261031']))[0];library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-eitan-r14').write_text('Disposable RD01 acceptance, no owner worlds.');(data/'.owned-rd01-probe').write_text('2026-11-01')
mods=data/'mods';mods.mkdir();count=0
if fleet:(data/'.owned-rd01-fleet').write_text('Owned natural-world three builder check')
if chain_run:(data/'.rd01-chain-mode').write_text('Four consecutive 32 m sections')
source_mods=Path('/opt/minecraft/erezcraft/data/mods') if fleet else old/'mods'
for f in source_mods.glob('*.jar'):
 if f.name.startswith('erez-') and f.name.endswith('-check.jar'):continue
 if sha(f) in [info['sha256'],info['base_sha256']] or f.name.startswith('interstice-'):continue
 os.link(f,mods/f.name);count+=1
source=Path('/tmp/erez-rd01-fresh-core.jar');assert sha(source)==info['sha256'];shutil.copyfile(source,mods/Path(info['jar'].replace('\\\\','/')).name)
shutil.copyfile('/tmp/erez-rd01-fresh-check.jar',mods/'erez-rd01-dedicated-check.jar')
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=rd01-owned-fresh\\nlevel-seed=20261101\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\nmotd=Owned RD01 isolated acceptance\\n')
if fleet:
 properties=data/'server.properties';text=properties.read_text().replace('level-type=minecraft:flat','level-type=minecraft:normal').replace('generate-structures=false','generate-structures=true');properties.write_text(text)
args=['docker','run','-d','--name',name,'--network','none','--cpus','2','--memory',str(heap_gb+1)+'g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Xms1G','-Xmx'+str(heap_gb)+'G','-XX:+UseZGC','-XX:ActiveProcessorCount=2','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui']
r(args);print(json.dumps(dict(started=True,other_jars=count,production_changed=False,cpu_limit=2,heap_gb=heap_gb,worlds_copied=0,account_data_copied=False)))
''','fresh-start.json')
elif a.action=='retry-scout':
 subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(STAGE/'erez-rd01-dedicated-check.jar'),'minecraft:/tmp/erez-rd01-fresh-check.jar'],check=True,timeout=60)
 remote('''assert (data/'.owned-rd01-fleet').is_file();assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
file=data/'rd01-server-validation.json';report=json.loads(file.read_text());assert not report.get('passed') and report.get('max_road_placements_per_tick')==0 and 'No three natural corridors' in report.get('error','')
cores=list((data/'mods').glob('interstice-*.jar'));assert len(cores)==1 and sha(cores[0])==info['sha256']
receipt=data/'rd01-initial-scout-failure.json'
if not receipt.exists():receipt.write_text(json.dumps(report,indent=2)+'\\n')
shutil.copyfile('/tmp/erez-rd01-fresh-check.jar',data/'mods/erez-rd01-dedicated-check.jar');r(['docker','start',name]);print(json.dumps(dict(scout_retry_started=True,production_changed=False)))
''','scout-retry-start.json')
elif a.action=='retry-staged':
 for source,dest in [(Path(info['jar']),'/tmp/erez-rd01-fresh-core.jar'),(STAGE/'erez-rd01-dedicated-check.jar','/tmp/erez-rd01-fresh-check.jar')]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(source),'minecraft:'+dest],check=True,timeout=60)
 remote('''assert (data/'.owned-rd01-fleet').is_file();assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
file=data/'rd01-server-validation.json';report=json.loads(file.read_text());assert not report.get('passed') and report.get('max_road_placements_per_tick')==0 and any(key in report.get('error','') for key in ['Natural survey blocked','Natural profiles all blocked','Automatic selection'])
receipt=data/'rd01-staging-before-retry.json'
if not receipt.exists():receipt.write_text(json.dumps(report,indent=2)+'\\n')
cores=list((data/'mods').glob('interstice-*.jar'));assert len(cores)==1 and cores[0].name.startswith('interstice-0.7.0-preview.148-roadbuilder-r1')
source=Path('/tmp/erez-rd01-fresh-core.jar');assert sha(source)==info['sha256'];cores[0].unlink();shutil.copyfile(source,data/'mods'/Path(info['jar'].replace('\\\\','/')).name)
(data/'.rd01-staged-retry').write_text('Reuse three unworked owned chassis only');shutil.copyfile('/tmp/erez-rd01-fresh-check.jar',data/'mods/erez-rd01-dedicated-check.jar');r(['docker','start',name]);print(json.dumps(dict(staging_retry_started=True,production_changed=False)))
''','staging-retry-start.json')
elif a.action=='cold':
 remote('''assert (data/'.owned-rd01-probe').is_file();assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
file=data/'rd01-server-validation.json';report=json.loads(file.read_text());assert report['passed'] and not report['cold'];(data/'rd01-server-warm-validation.json').write_text(json.dumps(report,indent=2)+'\\n');r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
''','fresh-cold-start.json')
else:
 remote('''assert (data/'.owned-rd01-probe').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));file=data/'rd01-server-validation.json';report=json.loads(file.read_text()) if file.exists() else {};from datetime import datetime;current=file.exists() and file.stat().st_mtime>=datetime.fromisoformat(state['StartedAt'].replace('Z','+00:00')).timestamp();report=report if current else {};log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else r(['docker','logs','--tail','8',name]);print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],report_is_current_run=current,report=report,tail=[s[:200] for s in log.splitlines()[-3:]])))
''','fresh-status.json')
