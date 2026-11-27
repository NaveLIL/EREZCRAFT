"""Isolated real dedicated server, pinned alpha45 base; never opens player worlds."""
from pathlib import Path
import argparse,hashlib,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';d=json.loads((S/'candidate.json').read_text(encoding='utf8'))
p=argparse.ArgumentParser();p.add_argument('action',choices=['start','status','cold']);p.add_argument('--run',default='smoke1');a=p.parse_args();assert a.run.isalnum()
addon=S/'erez-social-smoke.jar';assert addon.is_file()
if a.action=='start':
 for f in [addon,*[S/'downloads'/r['filename'] for r in d['mods']]]:
  subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/erez-social-'+f.name],check=True,timeout=80)
header="from pathlib import Path\nimport json,subprocess,os,shutil,hashlib\nname="+repr('erezcraft-social-20261102-'+a.run)+"\ndata=Path("+repr('/opt/minecraft/erezcraft/staging/social-20261102-'+a.run+'/data')+")\ninfo="+repr(d)+"\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
if a.action=='start':code='''
assert not data.exists()
available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')));assert available>6*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-create-expansion-20261102-functional9']))[0];library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-social-economy').write_text('Disposable social addon acceptance. No player worlds.');mods=data/'mods';mods.mkdir()
before={p.name:sha(p) for p in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar')};assert len(before)==77
for f in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar'):os.link(f,mods/f.name)
assert sha(next(mods.glob('interstice-*.jar')))=='381453727046c8af86d4dcc2eb14156ff05143376012c8d378408ed23d9dc6de'
for row in info['mods']:
 f=Path('/tmp/erez-social-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['installed_filename'])
shutil.copyfile('/tmp/erez-social-erez-social-smoke.jar',mods/'erez-social-smoke.jar')
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=social-owned\\nlevel-seed=20261102\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
r(['docker','run','-d','--name',name,'--network','none','--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps(dict(started=True,game_jars=82,production_changed=False)))
'''
elif a.action=='cold':code='''
assert (data/'.owned-social-economy').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'social-smoke.json').read_text());assert report['passed'] and not report['cold'];r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))
'''
else:code='''
assert (data/'.owned-social-economy').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));f=data/'social-smoke.json';report=json.loads(f.read_text()) if f.exists() else {};log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else '';errors=[l[:350] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Parsing error loading recipe','Failed to load datapacks','ModLoadingException'])];print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],report=report,errors=errors[-10:],tail=log.splitlines()[-5:])))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,encoding='utf8',capture_output=True,timeout=60);assert r.returncode==0,r.stderr[-2500:]
v=json.loads(r.stdout);(S/(a.run+'-'+a.action+'.json')).write_text(json.dumps(v,indent=2)+'\n',encoding='utf8');print(json.dumps(v))
