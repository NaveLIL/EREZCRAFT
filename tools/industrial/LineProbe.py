"""Fresh dedicated/DH fixture on the real host, with no published changes."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-line-r1'
p=argparse.ArgumentParser();p.add_argument('action',choices=['start','status','cold']);p.add_argument('--run',default='r1');p.add_argument('--compact',action='store_true');a=p.parse_args();assert a.run.startswith('r') and a.run[1:].isdigit()
info=json.loads((STAGE/'candidate.json').read_text('utf-8'))
if a.action=='start':
 for source,dest in [(Path(info['jar']),'/tmp/erez-industrial-line-core.jar'),(STAGE/'erez-industrial-line-check.jar','/tmp/erez-industrial-line-check.jar')]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(source),'minecraft:'+dest],check=True,timeout=60)
header=f"from pathlib import Path\nimport json,subprocess,os,shutil,hashlib\nname='erezcraft-industrial-line-20261102-{a.run}'\ndata=Path('/opt/minecraft/erezcraft/staging/industrial-line-20261102-{a.run}/data')\ninfo={info!r}\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
if a.action=='start':code='''
assert not data.exists()
available=int([s.split()[1] for s in Path('/proc/meminfo').read_text().splitlines() if s.startswith('MemAvailable:')][0]);assert available>5*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-vehicle-motion-check-20261031']))[0];library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-industrial-line').write_text('Disposable connected industrial fixture, no owner worlds.');mods=data/'mods';mods.mkdir()
for f in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar'):
 if f.name.startswith('interstice-') or f.name.startswith('erez-') and f.name.endswith('-check.jar'):continue
 os.link(f,mods/f.name)
source=Path('/tmp/erez-industrial-line-core.jar');assert sha(source)==info['sha256'];shutil.copyfile(source,mods/'interstice-industrial-line-candidate.jar');shutil.copyfile('/tmp/erez-industrial-line-check.jar',mods/'erez-industrial-line-check.jar')
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=industrial-line-owned\\nlevel-seed=20261101\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
r(['docker','run','-d','--name',name,'--network','none','--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps(dict(started=True,game_jars=len(list(mods.glob('*.jar')))-1,production_changed=False)))
'''
elif a.action=='cold':code='''
assert (data/'.owned-industrial-line').is_file();assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited';report=json.loads((data/'industrial-line.json').read_text());assert report['passed'];r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
'''
else:code='''
assert (data/'.owned-industrial-line').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));file=data/'industrial-line.json';report=json.loads(file.read_text()) if file.exists() else {};log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else '';print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],core_sha256=sha(data/'mods/interstice-industrial-line-candidate.jar'),report=report,tail=log.splitlines()[-5:])))
'''
r=subprocess.run(['ssh.exe','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,encoding='utf-8',capture_output=True,timeout=60);assert r.returncode==0,r.stderr[-3000:]
value=json.loads(r.stdout);(STAGE/(a.run+'-'+a.action+'.json')).write_text(json.dumps(value,indent=2)+'\n','utf-8')
if a.compact:
 report=value.get('report',{});value={k:v for k,v in value.items() if k!='report'};value.update(passed=report.get('passed'),error=report.get('error'),cases=len(report.get('cases',[])),last_case=report.get('cases',[])[-1:])
print(json.dumps(value))
