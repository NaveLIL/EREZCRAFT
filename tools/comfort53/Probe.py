"""Remote, disposable full dedicated server. Production worlds and credentials are never copied."""
from pathlib import Path
import argparse,hashlib,json,subprocess
R=Path(__file__).resolve().parents[2];W=R/'.verification/comfort53'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['start','status','cold']);p.add_argument('--run',default='r1');a=p.parse_args();assert a.run.isalnum()
def remote(code):
 r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,capture_output=True,encoding='utf8',timeout=60);assert r.returncode==0,r.stderr[-3000:];return json.loads(r.stdout)
if a.phase=='start':
 rows=[r for r in json.loads((W/'downloads.json').read_text()) if r['project'] in ['polymorph','odyssey-quests']];files={r['name']:W/r['name'] for r in rows};files['comfort-check.jar']=W/'comfort-check.jar'
 for src in (W/'client/config/heracles').rglob('*'):
  if src.is_file():files['config/heracles/'+src.relative_to(W/'client/config/heracles').as_posix()]=src
 files['config/hbm-runtime.toml']=W/'client/config/hbm-runtime.toml';files['config/hbm-content.toml']=W/'client/config/hbm-content.toml'
 hashes={name:hashlib.sha256(f.read_bytes()).hexdigest() for name,f in files.items()}
 cached=remote('hashes='+repr(list(hashes.values()))+'\nfrom pathlib import Path\nimport json,hashlib\nprint(json.dumps([i for i,h in enumerate(hashes) if (p:=Path(f"/tmp/erez-comfort53-{i}.upload")).is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==h]))')
 for i,(name,src) in enumerate(files.items()):
  if i not in cached:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(src),f'minecraft:/tmp/erez-comfort53-{i}.upload'],check=True,timeout=80)
 code='expected='+repr(hashes)+'\n'+r'''from pathlib import Path
import json,subprocess,os,shutil,hashlib
root=Path('/opt/minecraft/erezcraft/staging/comfort53-r1/data');assert not root.exists()
available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')));assert available>8*1024*1024
r=lambda a:subprocess.check_output(a,text=True).strip()
config=json.loads(r(['docker','inspect','erezcraft-vehicle-motion-check-20261031']))[0]
library=next(m['Source'] for m in config['Mounts'] if m['Destination']=='/data/libraries')
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
root.mkdir(parents=True);(root/'.owned-comfort53').write_text('Disposable full-pack TCP test; no player world.');mods=root/'mods';mods.mkdir()
production=Path('/opt/minecraft/erezcraft/data/mods');before={p.name:sha(p) for p in production.glob('*.jar')};assert len(before)==90
for p in production.glob('*.jar'):os.link(p,mods/p.name)
for i,(name,digest) in enumerate(expected.items()):
 p=Path('/tmp')/f'erez-comfort53-{i}.upload';assert sha(p)==digest
 target=root/name if name.startswith('config/') else mods/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(p,target)
(root/'baseline-mods.json').write_text(json.dumps(before,indent=2))
(root/'eula.txt').write_text('eula=true\n')
(root/'server.properties').write_text('level-name=comfort-owned\nlevel-seed=20261118\nlevel-type=minecraft:flat\ngenerate-structures=false\nonline-mode=false\nenforce-secure-profile=false\nwhite-list=false\nspawn-protection=0\nview-distance=3\nsimulation-distance=3\nmax-tick-time=60000\nenable-rcon=false\nserver-ip=0.0.0.0\n')
name='erezcraft-comfort53-r1'
r(['docker','run','-d','--name',name,'--network','none','--cpus','2','--memory','7g','--entrypoint','java','-w','/data','-v',str(root)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Djava.net.preferIPv4Stack=true','-Xms1G','-Xmx5G','-XX:+UseZGC','-XX:+ZGenerational','-XX:ActiveProcessorCount=2','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps({'started':True,'production_changed':False,'base_jars':90,'test_jars':len(list(mods.glob('*.jar'))),'public_ports':False}))
'''
elif a.phase=='cold':code='''from pathlib import Path
import json,subprocess
root=Path('/opt/minecraft/erezcraft/staging/comfort53-r1/data');assert (root/'.owned-comfort53').is_file();assert json.loads((root/'comfort-server.json').read_text())['passed']
state=json.loads(subprocess.check_output(['docker','inspect','-f','{{json .State}}','erezcraft-comfort53-r1'],text=True));assert state['Status']=='exited' and state['ExitCode']==0
(root/'comfort-server-warm.json').write_bytes((root/'comfort-server.json').read_bytes());subprocess.run(['docker','start','erezcraft-comfort53-r1'],check=True,stdout=subprocess.DEVNULL);print(json.dumps({'cold_started':True}))
'''
else:code='''from pathlib import Path
import json,subprocess
root=Path('/opt/minecraft/erezcraft/staging/comfort53-r1/data');assert (root/'.owned-comfort53').is_file()
state=json.loads(subprocess.check_output(['docker','inspect','-f','{{json .State}}','erezcraft-comfort53-r1'],text=True));log=(root/'logs/latest.log').read_text(errors='replace') if (root/'logs/latest.log').exists() else ''
proof=json.loads((root/'comfort-server.json').read_text()) if (root/'comfort-server.json').exists() else {}
errors=[l for l in log.splitlines() if any(s in l for s in ['Failed to load quest','Mixin apply failed','ModLoadingException','Exception in server tick loop','InjectionError','Failed to load registries'])]
print(json.dumps({'state':state['Status'],'exit':state['ExitCode'],'report':proof,'errors':errors[-8:],'tail':log.splitlines()[-4:],'ready':'Done (' in log}))
'''
code=code.replace("comfort53-r1","comfort53-"+a.run)
result=remote(code);(W/('server-'+a.phase+'.json')).write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result))
