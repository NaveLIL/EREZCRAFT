"""Dedicated avatar probe on the home host; never a second heavy local JVM."""
from pathlib import Path
import subprocess,json,hashlib,argparse
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/avatar-pk03-release';STAGE.mkdir(exist_ok=True)
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','refresh','start','status','stop']);a=p.parse_args()
name='erezcraft-avatar-pk03-check-20261031';remote='/opt/minecraft/erezcraft/staging/avatar-pk03-probe-20261031'
files=[Path('D:/repos/Blender/catalog/custom_player_models/CustomPlayerModels-1.21-0.6.27a.jar'),ROOT/'build/libs/erez-avatars-0.3.0.jar',ROOT/'build/libs/erez-avatar-probe-0.1.0.jar']
rows={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in files}
def run(code):
    common="from pathlib import Path\nimport subprocess,json,hashlib,os,shutil\nroot=Path("+repr(remote)+");data=root/'data';name="+repr(name)+"\nr=lambda args:subprocess.check_output(args,text=True).strip()\nsha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()\nrows="+repr(rows)+'\n'
    q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,text=True,capture_output=True,encoding='utf8',timeout=60)
    assert q.returncode==0,q.stderr[-2000:];d=json.loads(q.stdout);(STAGE/('probe-'+a.phase+'.json')).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
if a.phase=='prepare':
    for f in files:subprocess.run(['scp','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/avatar-pk03-'+f.name],check=True,timeout=60)
    run(r"""assert not data.exists(),'Fresh owned avatar root required'
assert root.parent==Path('/opt/minecraft/erezcraft/staging') and not root.is_symlink()
(data/'mods').mkdir(parents=True);(data/'avatar-owned-profile').write_text('kizya-pk03-disposable\n')
base=Path('/opt/minecraft/erezcraft/data/mods');jars=list(base.glob('*.jar'));assert len(jars)==67
for f in jars:shutil.copyfile(f,data/'mods'/f.name)
for n,h in rows.items():
 src=Path('/tmp/avatar-pk03-'+n);assert sha(src)==h;shutil.copyfile(src,data/'mods'/n)
(data/'eula.txt').write_text('eula=true\n')
(data/'server.properties').write_text('server-port=25565\nonline-mode=false\nlevel-name=avatar-owned\nlevel-seed=20261031\ngamemode=creative\ndifficulty=peaceful\nallow-flight=true\nview-distance=4\nsimulation-distance=3\nspawn-protection=0\nmax-players=2\nenable-rcon=false\n')
image=r(['docker','inspect','--format','{{.Config.Image}}','erezcraft-vehicle-motion-check-20261031'])
cmd=['docker','create','--name',name,'--memory','4g','--cpus','2','-p','127.0.0.1:25577:25565','-v',str(data)+':/data','-e','EULA=TRUE','-e','TYPE=NEOFORGE','-e','VERSION=1.21.1','-e','NEOFORGE_VERSION=21.1.252','-e','MEMORY=3G','-e','ONLINE_MODE=FALSE','-e','ENABLE_RCON=FALSE','-e','JVM_OPTS=-Derez.avatarProbeServer=true',image]
r(cmd);print(json.dumps(dict(prepared=True,production_changed=False,jars=70,container=name,rows=rows)))
""")
elif a.phase=='refresh':
    for f in files:subprocess.run(['scp','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/avatar-pk03-'+f.name],check=True,timeout=60)
    run(r"""assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
assert (data/'avatar-owned-profile').read_text().strip()=='kizya-pk03-disposable'
for n,h in rows.items():
 src=Path('/tmp/avatar-pk03-'+n);assert sha(src)==h;shutil.copyfile(src,data/'mods'/n)
print(json.dumps(dict(refreshed=True,rows=rows,production_changed=False)))
""")
elif a.phase=='start':run(r"""state=r(['docker','inspect','--format','{{.State.Status}}',name]);assert state in ['created','exited']
for n,h in rows.items():assert sha(data/'mods'/n)==h
for f in ['avatar-network-ready.json','avatar-network-server.json','avatar-probe-stop']:
 p=data/f
 if p.exists():p.unlink()
r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
""")
elif a.phase=='status':run(r"""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));d=dict(running=state['Running'],ready=(data/'avatar-network-ready.json').is_file(),production_changed=False)
if (data/'avatar-network-server.json').is_file():d['server']=json.loads((data/'avatar-network-server.json').read_text())
log=data/'logs/latest.log';d['tail']=log.read_bytes()[-500:].decode('utf8',errors='replace') if log.exists() else ''
print(json.dumps(d))
""")
elif a.phase=='stop':run(r"""if r(['docker','inspect','--format','{{.State.Running}}',name])=='true':
 (data/'avatar-probe-stop').write_text('Owned verifier cleanup\n')
print(json.dumps(dict(stop_requested=True,production_changed=False)))
""")
