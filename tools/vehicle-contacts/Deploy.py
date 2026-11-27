"""Owner-authorized core149 deployment. Existing worlds are saved, never copied."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-release'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','install','status']);a=p.parse_args()
info=json.loads((STAGE/'publication.json').read_text(encoding='utf8'))['core'];OLD='interstice-0.7.0-preview.147-hummer-commands.jar';NEW='interstice-'+info['version']+'.jar'
common=r'''from pathlib import Path
import subprocess,json,hashlib,os,re,shutil
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/roads-contacts-alpha43';mods=root/'data/mods';C='erezcraft-minecraft-1'
assert stage.parent.resolve()==(root/'staging').resolve() and not stage.is_symlink()
run=lambda args:subprocess.check_output(args,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def rcon(s):return re.sub(r'\x1b\[[0-9;]*m','',run(['docker','exec',C,'rcon-cli',s])).strip()
def fleet():
 raw=rcon('erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
def props():return dict(l.split('=',1) for l in (root/'data/server.properties').read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'))
'''+f'info={info!r}\nOLD={OLD!r}\nNEW={NEW!r}\n'
def ssh(code,label):
 r=subprocess.run(['ssh','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,text=True,capture_output=True,encoding='utf8',timeout=55)
 assert r.returncode==0,r.stderr[-2500:]
 d=json.loads(r.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
if a.phase=='stage':
 assert json.loads((ROOT/'docs/verification/VEHICLE_CONTACTS.json').read_text(encoding='utf8'))['passed']
 ssh('''assert run(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
assert shutil.disk_usage(root).free>2*1024**3
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==69 and before[OLD]=='1e2d540f2e5a57f8b282f3b824837f5c46de20079a109939a84fe9370275a6cf'
assert not stage.exists(),'Fresh deployment stage required';stage.mkdir(mode=0o750)
(stage/'.owned-roads-contacts-alpha43').write_text(info['sha256'])
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json'] if p.is_file()}
snapshot=dict(before=before,preserve=preserve,properties=props(),fleet=fleet(),players=rcon('list'))
(stage/'before.json').write_text(json.dumps(snapshot,indent=2));print(json.dumps(dict(prepared=True,server_jars=69,players=snapshot['players'],old_vehicle_count=len(snapshot['fleet']),production_changed=False)))
''','server-stage.json')
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/opt/minecraft/erezcraft/staging/roads-contacts-alpha43/candidate.jar'],check=True,timeout=50)
 ssh('''assert (stage/'.owned-roads-contacts-alpha43').read_text()==info['sha256'];assert sha(stage/'candidate.jar')==info['sha256']
assert json.loads((stage/'before.json').read_text())['before']=={p.name:sha(p) for p in mods.glob('*.jar')}
print(json.dumps(dict(staged=True,sha256=info['sha256'],production_changed=False)))
''','server-staged.json')
elif a.phase=='install':
 assert json.loads((STAGE/'delivery.json').read_text(encoding='utf8'))['passed']
 assert json.loads((STAGE/'https-staged.json').read_text(encoding='utf8'))['public_https_verified']
 ssh('''assert (stage/'.owned-roads-contacts-alpha43').read_text()==info['sha256'];assert not (stage/'installed.json').exists()
before=json.loads((stage/'before.json').read_text());assert before['before']=={p.name:sha(p) for p in mods.glob('*.jar')};assert sha(stage/'candidate.jar')==info['sha256']
players=rcon('list');rcon('save-all flush');subprocess.run(['docker','stop','-t','40',C],check=True,capture_output=True,text=True,timeout=45)
assert run(['docker','inspect','--format','{{.State.Status}}',C])=='exited'
level=root/'data'/props().get('level-name','erezcraft')/'level.dat';assert level.resolve().is_relative_to((root/'data').resolve());world_hash=sha(level)
old=mods/OLD;saved=stage/OLD;target=mods/NEW;assert old.resolve().is_relative_to(mods.resolve()) and saved.resolve().is_relative_to(stage.resolve()) and target.resolve().is_relative_to(mods.resolve());assert not saved.exists() and not target.exists()
try:
 old.rename(saved);os.replace(stage/'candidate.jar',target);target.chmod(0o644)
 after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==69 and after[NEW]==info['sha256'] and all(after[n]==h for n,h in before['before'].items() if n!=OLD);assert sha(level)==world_hash
 for rel,h in before['preserve'].items():assert sha(root/rel)==h
 receipt=dict(installed=True,starting=True,sha256=info['sha256'],other_server_jars_unchanged=68,server_jars=69,world_unchanged_during_swap=True,worlds_copied=False,backups_created=False,players_before_restart=players)
 (stage/'installed.json').write_text(json.dumps(receipt,indent=2));subprocess.run(['docker','start',C],check=True,capture_output=True,text=True);print(json.dumps(receipt))
except BaseException:
 if target.exists():target.rename(stage/('failed-'+NEW))
 if saved.exists():saved.rename(old)
 subprocess.run(['docker','start',C],check=True,capture_output=True,text=True);raise
''','server-installed.json')
else:
 ssh('''assert (stage/'.owned-roads-contacts-alpha43').read_text()==info['sha256'];state=json.loads(run(['docker','inspect','--format','{{json .State}}',C]));log=(root/'data/logs/latest.log').read_text(errors='replace')
errors=[l[:240] for l in log.splitlines() if any(s in l for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Error whilst ticking block entity'])]
ready=state['Running'] and state.get('Health',{}).get('Status')=='healthy' and 'Done (' in log and info['version'] in log and not errors
d=dict(passed=ready,health=state.get('Health',{}).get('Status'),running=state['Running'],errors=errors[-6:],started_at=state['StartedAt'])
if ready:
 before=json.loads((stage/'before.json').read_text());after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==69 and after[NEW]==info['sha256'] and all(after[n]==h for n,h in before['before'].items() if n!=OLD)
 for rel,h in before['preserve'].items():assert sha(root/rel)==h
 assert props()==before['properties'];now=fleet();old_ids={(v['body'],v['type'],v.get('owner')) for v in before['fleet']};new_ids={(v['body'],v['type'],v.get('owner')) for v in now};assert old_ids<=new_ids,'Existing fleet identity changed'
 d.update(mod_version=info['version'],jar_sha256=info['sha256'],server_jars=69,other_server_jars_unchanged=68,dh_loaded='Distant Horizons' in log,old_vehicles_preserved=len(old_ids),settings_auth_ops_preserved=True,players=rcon('list'),tps=rcon('neoforge tps'),worlds_replaced=False,backups_created=False)
 assert d['dh_loaded'];(stage/'server-deployed.json').write_text(json.dumps(d,indent=2))
print(json.dumps(d))
''','server-deployed.json')
