"""Owner-authorised Eitan R14 release. Fresh loopback probe, then exact JAR swap."""
from pathlib import Path
import argparse,hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/vehicle-motion-release';REMOTE='/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031';NAME='erezcraft-vehicle-motion-check-20261031';OLD='interstice-0.7.0-preview.130-eitan-stability.jar';NEW='interstice-0.7.0-preview.131-vehicle-motion.jar'
def ssh(code,timeout=55):
 p=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,capture_output=True,text=True,encoding='utf8',timeout=timeout)
 if p.returncode:raise RuntimeError(p.stderr[-3000:])
 return p.stdout.strip()
def record(n,value):
 d=json.loads(value);(STAGE/n).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(d,ensure_ascii=True),flush=True);return d
COMMON=r"""from pathlib import Path
import subprocess,json,hashlib,os,re,shutil,secrets
root=Path('/opt/minecraft/erezcraft');stage=Path(REMOTE);mods=root/'data/mods';C='erezcraft-minecraft-1';NAME=PROBE;OLD=OLDJAR;NEW=NEWJAR
run=lambda a:subprocess.check_output(a,text=True).strip()
sha=lambda p:hashlib.file_digest(Path(p).open('rb'),'sha256').hexdigest()
assert stage.parent==root/'staging' and not stage.is_symlink()
def rcon(c,s):return re.sub(r'\x1b\[[0-9;]*m','',run(['docker','exec',c,'rcon-cli',s]))
""".replace('REMOTE',repr(REMOTE)).replace('PROBE',repr(NAME)).replace('OLDJAR',repr(OLD)).replace('NEWJAR',repr(NEW))
def prepare():
 info=json.loads((STAGE/'input.json').read_text(encoding='utf-8-sig'));assert info['passed'] and info['mod_version']=='0.7.0-preview.131-vehicle-motion';assert hashlib.sha256(Path(info['jar']).read_bytes()).hexdigest()==info['jar_sha256']
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/tmp/erez-vehicle-motion-131.jar'],check=True,timeout=90)
 code=COMMON+'info='+repr(info)+'\n'+r"""
assert not stage.exists(),'Fresh release stage required'
assert run(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==67 and before[OLD]==info['base_jar_sha256']
assert shutil.disk_usage(root).free>2*1024**3
stage.mkdir(mode=0o750);incoming=Path('/tmp/erez-vehicle-motion-131.jar');assert sha(incoming)==info['jar_sha256'];shutil.copy2(incoming,stage/NEW)
(stage/'before.json').write_text(json.dumps(before,indent=2));(stage/'candidate.json').write_text(json.dumps(info,indent=2));preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json'] if p.is_file()};(stage/'preserve.json').write_text(json.dumps(preserve))
props=dict(l.split('=',1) for l in (root/'data/server.properties').read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'));(stage/'properties.json').write_text(json.dumps(props,sort_keys=True))
data=stage/'probe/data';(data/'mods').mkdir(parents=True);(data/'.owned-eitan-r14').write_text('Fresh disposable world; no owner worlds or accounts copied.\n')
for p in mods.glob('*.jar'):
 if p.name!=OLD:os.link(p,data/'mods'/p.name)
shutil.copy2(stage/NEW,data/'mods'/NEW)
for n in ['.run-neoforge.env','.neoforge-manifest.json','user_jvm_args.txt','run.sh','run.bat']:
 if (root/'data'/n).is_file():shutil.copy2(root/'data'/n,data/n)
(data/'server.properties').write_text('online-mode=false\nenable-rcon=true\nwhite-list=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nlevel-name=owned-eitan-r14\nlevel-type=minecraft:flat\ngenerate-structures=false\nmax-players=1\ndifficulty=peaceful\nallow-flight=true\n')
env=stage/'probe/probe.env';env.write_text('EULA=TRUE\nTYPE=NEOFORGE\nVERSION=1.21.1\nNEOFORGE_VERSION=21.1.252\nMEMORY=3G\nONLINE_MODE=FALSE\nENABLE_WHITELIST=FALSE\nENABLE_RCON=TRUE\nRCON_PASSWORD='+secrets.token_urlsafe(32)+'\nLEVEL=owned-eitan-r14\nLEVEL_TYPE=minecraft:flat\nGENERATE_STRUCTURES=FALSE\nDIFFICULTY=peaceful\nMAX_PLAYERS=1\nSPAWN_PROTECTION=0\nVIEW_DISTANCE=2\nSIMULATION_DISTANCE=2\nALLOW_FLIGHT=TRUE\n');env.chmod(0o600)
image=json.loads((root/'compose.json').read_text(encoding='utf-8-sig'))['services']['minecraft']['image'];assert '@sha256:' in image
subprocess.run(['docker','run','-d','--pull','never','--name',NAME,'--memory','4g','--cpus','1.5','-p','127.0.0.1:25578:25565','--env-file',str(env),'--mount','type=bind,src='+str(data)+',dst=/data','--mount','type=bind,src='+str(root/'data/libraries')+',dst=/data/libraries,readonly',image],check=True,capture_output=True,text=True)
assert before=={p.name:sha(p) for p in mods.glob('*.jar')}
print(json.dumps(dict(prepared=True,started=True,container=NAME,production_unchanged=True,server_jars=67,owner_worlds_copied=False,backups_created=False)))
"""
 record('prepared.json',ssh(code))
def status():
 record('probe-status.json',ssh(COMMON+r"""
s=json.loads(run(['docker','inspect','--format','{{json .State}}',NAME]));p=stage/'probe/data/logs/latest.log';text=p.read_text(errors='replace') if p.exists() else '';d=dict(running=s['Running'],exit=s['ExitCode'],health=s.get('Health',{}).get('Status'),done='Done (' in text,dh='Distant Horizons' in text,candidate='0.7.0-preview.131-vehicle-motion' in text,tail=text.splitlines()[-6:])
d['passed']=d['running'] and d['health']=='healthy' and d['done'] and d['dh'] and d['candidate'] and not any(x in text for x in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
if d['passed']:(stage/'probe-verified.json').write_text(json.dumps(d,indent=2))
print(json.dumps(d))
"""))
def spawn():
 record('probe-spawn.json',ssh(COMMON+r"""
assert json.loads((stage/'probe-verified.json').read_text(encoding='utf-8-sig'))['passed']
outputs=[rcon(NAME,c) for c in ['forceload add -16 -16 16 16','fill -12 69 -12 12 69 12 minecraft:stone','summon minecraft:armor_stand 0 72 0 {Tags:["erez_r14_spawn_probe"],NoGravity:1b}','erezvehicle admin spawn eitan 0 72 0','erezvehicle admin list']]
assert '[]' in outputs[-1],'Entity obstruction must reject creation'
outputs.extend(rcon(NAME,c) for c in ['kill @e[type=minecraft:armor_stand,tag=erez_r14_spawn_probe]','erezvehicle admin spawn eitan 0 72 0 11111111-1111-1111-1111-111111111111','erezvehicle admin list'])
(stage/'spawn-output.json').write_text(json.dumps(outputs));print(json.dumps(dict(started=True,commands=outputs)))
"""))
def voyage():
 record('dedicated-vehicle.json',ssh(COMMON+r"""
text=(stage/'probe/data/logs/latest.log').read_text(errors='replace');raw=rcon(NAME,'erezvehicle admin list');b=json.loads(raw[raw.index('['):raw.rindex(']')+1]);assert len(b)==1 and b[0]['type']=='eitan' and b[0]['owner']=='11111111-1111-1111-1111-111111111111';assert not any(t in text for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Error whilst ticking entity','Error whilst ticking block entity']);assert run(['docker','inspect','--format','{{.State.Health.Status}}',NAME])=='healthy'
d=dict(passed=True,mod_version='0.7.0-preview.131-vehicle-motion',dh_loaded='Distant Horizons' in text,vehicle=b[0],tps=rcon(NAME,'neoforge tps'),scope='Fresh full dedicated server loaded, spawned and ticked an unoccupied Eitan; no player driving, client visual acceptance or capacity claim.',owner_worlds_used=False);(stage/'dedicated-vehicle.json').write_text(json.dumps(d,indent=2));rcon(NAME,'save-all flush');print(json.dumps(d))
"""))
def cold():
 record('probe-cold-start.json',ssh(COMMON+r"""
assert json.loads((stage/'dedicated-vehicle.json').read_text(encoding='utf-8-sig'))['passed'];subprocess.run(['docker','stop','-t','40',NAME],check=True,capture_output=True,text=True);assert run(['docker','inspect','--format','{{.State.Status}}',NAME])=='exited';subprocess.run(['docker','start',NAME],check=True,capture_output=True,text=True);print(json.dumps(dict(cold_starting=True,container=NAME)))
""",timeout=55))
def cold_accept():
 record('dedicated-cold.json',ssh(COMMON+r"""
assert run(['docker','inspect','--format','{{.State.Health.Status}}',NAME])=='healthy';old=json.loads((stage/'dedicated-vehicle.json').read_text(encoding='utf-8-sig'));raw=rcon(NAME,'erezvehicle admin list');b=json.loads(raw[raw.index('['):raw.rindex(']')+1]);assert len(b)==1 and b[0]['body']==old['vehicle']['body'];text=(stage/'probe/data/logs/latest.log').read_text(errors='replace');assert 'Done (' in text and 'Distant Horizons' in text and not any(t in text for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop']);d=dict(passed=True,jar_sha256=sha(stage/NEW),body_uuid_preserved=True,vehicle=b[0],dh_loaded=True,mod_version='0.7.0-preview.131-vehicle-motion',scope='Cold reload of fresh probe Eitan; not an owner world or native client test.');(stage/'dedicated-cold.json').write_text(json.dumps(d,indent=2));subprocess.run(['docker','stop','-t','40',NAME],check=True,capture_output=True,text=True);print(json.dumps(d))
""",timeout=55))
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','status','spawn','voyage','cold','cold_accept']);a=p.parse_args();globals()[a.phase]()
