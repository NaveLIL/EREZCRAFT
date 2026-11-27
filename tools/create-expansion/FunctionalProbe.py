"""Owned dedicated fixture on the real host. No published world is loaded."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-r1';d=json.loads((S/'candidate.json').read_text())
p=argparse.ArgumentParser();p.add_argument('action',choices=['start','status','cold']);p.add_argument('--run',default='smoke1');p.add_argument('--compact',action='store_true');a=p.parse_args();assert a.run.isalnum()
addon=S/'erez-expansion-functional.jar';assert addon.is_file()
if a.action=='start':
 files=[addon,*[S/'downloads'/r['filename'] for r in d['mods']],*([Path(d['compat']['jar'])] if 'compat' in d else [])]
 expected={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in files};assert all('/' not in n and chr(92) not in n for n in expected)
 query='expected='+repr(expected)+'\n'+"from pathlib import Path\nimport hashlib,json\nprint(json.dumps({n:hashlib.sha256(p.read_bytes()).hexdigest() for n in expected if (p:=Path('/tmp')/('erez-expansion-'+n)).is_file()}))\n"
 check=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=query,encoding='utf8',capture_output=True,timeout=55);assert check.returncode==0,check.stderr;cached=json.loads(check.stdout);uploaded=[]
 for f in files:
  if cached.get(f.name)==expected[f.name]:continue
  subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/erez-expansion-'+f.name+'.upload'],check=True,timeout=80);uploaded.append(f.name)
 commit='expected='+repr(expected)+'\nuploaded='+repr(uploaded)+'\n'+"from pathlib import Path\nimport hashlib,os,json\nfor n in uploaded:\n p=Path('/tmp')/('erez-expansion-'+n+'.upload');assert hashlib.sha256(p.read_bytes()).hexdigest()==expected[n];os.replace(p,Path('/tmp')/('erez-expansion-'+n))\nprint(json.dumps(dict(uploaded=uploaded,cached=len(expected)-len(uploaded))))\n"
 check=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=commit,encoding='utf8',capture_output=True,timeout=55);assert check.returncode==0,check.stderr;(S/(a.run+'-uploads.json')).write_text(check.stdout)
header=f"from pathlib import Path\nimport json,subprocess,os,shutil,hashlib\nname='erezcraft-create-expansion-20261102-{a.run}'\ndata=Path('/opt/minecraft/erezcraft/staging/create-expansion-20261102-{a.run}/data')\ninfo={d!r}\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
if a.action=='start':code='''
assert not data.exists()
available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')));assert available>6*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-vehicle-motion-check-20261031']))[0];library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-create-expansion').write_text('Disposable expansion acceptance, no player world.');mods=data/'mods';mods.mkdir()
if name.rsplit('-',1)[-1].startswith('storage'):(data/'.owned-create-expansion-storage-only').write_text('Storage diagnostic only')
for f in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar'):os.link(f,mods/f.name)
core=next(mods.glob('interstice-*.jar'));assert sha(core)==info['core']['sha256'];assert len(list(mods.glob('*.jar')))==69
for row in info['mods']:
 f=Path('/tmp/erez-expansion-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['filename'])
if 'compat' in info:
 row=info['compat'];f=Path('/tmp/erez-expansion-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['filename'])
shutil.copyfile('/tmp/erez-expansion-erez-expansion-functional.jar',mods/'erez-expansion-functional.jar')
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=expansion-owned\\nlevel-seed=20261102\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
r(['docker','run','-d','--name',name,'--network','none','--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps(dict(started=True,game_jars=76+int('compat' in info),production_changed=False)))
'''
elif a.action=='cold':code='''
assert (data/'.owned-create-expansion').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'expansion-functional.json').read_text());assert (report.get('warm_complete') and not report['cold']) or (report.get('cold') and report.get('error') in {'java.lang.IllegalStateException: Barrel accepts drink','java.lang.IllegalStateException: All four barrel parts gathered'} and json.loads((data/'expansion-functional-warm.json').read_text())['passed']);r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
'''
else:code='''
assert (data/'.owned-create-expansion').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));file=data/'expansion-functional.json';report=json.loads(file.read_text()) if file.exists() else {};log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else '';errors=[l[:350] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Parsing error loading recipe','Failed to load datapacks','ModLoadingException'])];print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],report=report,errors=errors[-10:],tail=log.splitlines()[-5:])))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,encoding='utf-8',capture_output=True,timeout=60);assert r.returncode==0,r.stderr[-3000:]
v=json.loads(r.stdout);(S/(a.run+'-'+a.action+'.json')).write_text(json.dumps(v,indent=2)+'\n')
if a.compact:
 report=v.pop('report',{});v.update(passed=report.get('passed'),error=report.get('error'),cold=report.get('cold'),versions=report.get('versions'))
print(json.dumps(v))
