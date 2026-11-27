"""Owned dedicated fixture on the real host. No published world is loaded."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-r1';d=json.loads((S/'candidate.json').read_text())
p=argparse.ArgumentParser();p.add_argument('action',choices=['start','status','cold']);p.add_argument('--run',default='smoke1');p.add_argument('--compact',action='store_true');a=p.parse_args();assert a.run.isalnum()
addon=S/'erez-expansion-smoke.jar';assert addon.is_file()
if a.action=='start':
 for f in [addon,*[S/'downloads'/r['filename'] for r in d['mods']]]:
  subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/erez-expansion-'+f.name],check=True,timeout=80)
header=f"from pathlib import Path\nimport json,subprocess,os,shutil,hashlib\nname='erezcraft-create-expansion-20261102-{a.run}'\ndata=Path('/opt/minecraft/erezcraft/staging/create-expansion-20261102-{a.run}/data')\ninfo={d!r}\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
if a.action=='start':code='''
assert not data.exists()
available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')));assert available>6*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-vehicle-motion-check-20261031']))[0];library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-create-expansion').write_text('Disposable expansion acceptance, no player world.');mods=data/'mods';mods.mkdir()
for f in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar'):os.link(f,mods/f.name)
core=next(mods.glob('interstice-*.jar'));assert sha(core)==info['core']['sha256'];assert len(list(mods.glob('*.jar')))==69
for row in info['mods']:
 f=Path('/tmp/erez-expansion-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['filename'])
shutil.copyfile('/tmp/erez-expansion-erez-expansion-smoke.jar',mods/'erez-expansion-smoke.jar')
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=expansion-owned\\nlevel-seed=20261102\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
r(['docker','run','-d','--name',name,'--network','none','--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps(dict(started=True,game_jars=76,production_changed=False)))
'''
elif a.action=='cold':code='''
assert (data/'.owned-create-expansion').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'expansion-smoke.json').read_text());assert report['passed'] and not report['cold'];r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
'''
else:code='''
assert (data/'.owned-create-expansion').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));file=data/'expansion-smoke.json';report=json.loads(file.read_text()) if file.exists() else {};log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else '';errors=[l[:350] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Parsing error loading recipe','Failed to load datapacks','ModLoadingException'])];print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],report=report,errors=errors[-10:],tail=log.splitlines()[-5:])))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,encoding='utf-8',capture_output=True,timeout=60);assert r.returncode==0,r.stderr[-3000:]
v=json.loads(r.stdout);(S/(a.run+'-'+a.action+'.json')).write_text(json.dumps(v,indent=2)+'\n')
if a.compact:
 report=v.pop('report',{});v.update(passed=report.get('passed'),error=report.get('error'),cold=report.get('cold'),versions=report.get('versions'))
print(json.dumps(v))
