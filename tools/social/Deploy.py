"""Exact accepted social artifacts; atomic empty-server stop, no world copies."""
from pathlib import Path
import argparse,base64,hashlib,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','install','status']);a=p.parse_args()
info=json.loads((R/'docs/verification/SOCIAL_ECONOMY_ACCEPTANCE.json').read_text(encoding='utf8'));assert info['passed']
# Use the actual six prepared filenames, not guessed mod conventions.
names=[p.relative_to(R/'integrations/social/config').as_posix() for p in (R/'integrations/social/config').rglob('*') if p.is_file()]
configs={n:base64.b64encode((S/'client/config'/n).read_bytes()).decode() for n in names};assert len(configs)==6
social=json.loads(base64.b64decode(configs['erez-social.json']));social.update(economyBridge=True,chatBridge=True);configs['erez-social.json']=base64.b64encode((json.dumps(social,indent=2)+'\n').encode()).decode()
header='info='+repr(info)+'\nconfigs='+repr(configs)+'\n'+r'''
from pathlib import Path
import json,subprocess,hashlib,os,base64,re,shutil,time,tomllib
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/social-alpha46';mods=root/'data/mods';C='erezcraft-minecraft-1'
r=lambda a:subprocess.check_output(a,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def rcon(s):return re.sub(r'\x1b\[[0-9;]*m','',r(['docker','exec',C,'rcon-cli',s])).strip()
def props():return dict(l.split('=',1) for l in (root/'data/server.properties').read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'))
def fleet():
 raw=rcon('erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
assert not stage.is_symlink() and stage.parent.resolve()==(root/'staging').resolve()
'''
def remote(code,file):
 out=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,text=True,encoding='utf8',capture_output=True,timeout=55)
 assert out.returncode==0,out.stderr[-2400:]
 data=json.loads(out.stdout);(S/file).write_text(json.dumps(data,indent=2)+'\n',encoding='utf8');print(json.dumps(data));return data
if a.phase=='stage':
 for row,name in [(info['core'],'core'),(info['social'],'mod')]:
  file=Path(row['jar']);assert hashlib.sha256(file.read_bytes()).hexdigest()==row['sha256']
  subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(file),'minecraft:/tmp/erez-social-release-'+name+'.jar'],check=True,timeout=45)
 remote('''assert r(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
assert not stage.exists();assert shutil.disk_usage(root).free>2*1024**3;stage.mkdir(mode=0o750)
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==77
oldCore=next(n for n in before if n.startswith('interstice-'));assert before[oldCore]==info['core']['base_sha256']
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json'] if p.is_file()}
snapshot=dict(before=before,preserve=preserve,properties=props(),fleet=fleet(),oldCore=oldCore,players=rcon('list'))
(stage/'before.json').write_text(json.dumps(snapshot,indent=2));(stage/'.owned-social-release').write_text(info['core']['sha256'])
new=[]
for row in info['addons']:
 src=Path('/tmp/erez-social-'+row['filename']);assert sha(src)==row['sha256'];shutil.copyfile(src,stage/row['installed_filename']);new.append(row['installed_filename'])
for row,src,target in [(info['core'],'core','interstice-'+info['core']['version']+'.jar'),(info['social'],'mod','erez-social-0.1.0.jar')]:
 file=Path('/tmp/erez-social-release-'+src+'.jar');assert sha(file)==row['sha256'];shutil.copyfile(file,stage/target);new.append(target)
for rel,encoded in configs.items():
 assert not (root/'data/config'/rel).exists(),'Existing custom config must be reconciled explicitly'
 target=stage/'config'/rel;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(base64.b64decode(encoded))
print(json.dumps(dict(staged=True,server_jars=77,new_jars=len(new),managed_configs=len(configs),players=snapshot['players'],production_changed=False)))
''','server-staged.json')
elif a.phase=='install':
 assert json.loads((S/'delivery.json').read_text())['passed'] and json.loads((S/'https-staged.json').read_text())['public_https_verified']
 remote('''assert (stage/'.owned-social-release').read_text()==info['core']['sha256'] and not (stage/'installed.json').exists()
before=json.loads((stage/'before.json').read_text());assert before['before']=={p.name:sha(p) for p in mods.glob('*.jar')}
new={p.name:sha(p) for p in stage.glob('*.jar')};assert len(new)==7
assert new['erez-social-0.1.0.jar']==info['social']['sha256'] and new['interstice-'+info['core']['version']+'.jar']==info['core']['sha256']
for row in info['addons']:assert new[row['installed_filename']]==row['sha256']
for rel,encoded in configs.items():assert (stage/'config'/rel).read_bytes()==base64.b64decode(encoded) and not (root/'data/config'/rel).exists()
players=rcon('list');rcon('save-all flush');policy=json.loads(r(['docker','inspect',C]))[0]['HostConfig']['RestartPolicy'];original=policy['Name'] or 'no'
if original=='on-failure' and policy.get('MaximumRetryCount',0):original+=':'+str(policy['MaximumRetryCount'])
subprocess.run(['docker','update','--restart=no',C],check=True,capture_output=True)
try:
 try:rcon('execute unless entity @a run stop')
 except subprocess.CalledProcessError:pass
 for _ in range(35):
  if r(['docker','inspect','--format','{{.State.Status}}',C])=='exited':break
  time.sleep(1)
 if r(['docker','inspect','--format','{{.State.Status}}',C])!='exited':
  subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);print(json.dumps(dict(installed=False,deferred_players_present=True,players=rcon('list'),production_changed=False)));raise SystemExit(0)
except BaseException:
 subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);raise
level=root/'data'/props().get('level-name','erezcraft')/'level.dat';assert level.resolve().is_relative_to((root/'data').resolve());worldHash=sha(level);added=[];addedConfigs=[];old=mods/before['oldCore']
try:
 os.replace(old,stage/old.name)
 for name,digest in new.items():
  target=mods/name;assert not target.exists();os.replace(stage/name,target);target.chmod(0o644);added.append(target)
 for rel in configs:
  target=root/'data/config'/rel;assert target.resolve().is_relative_to((root/'data/config').resolve()) and not target.exists();target.parent.mkdir(parents=True,exist_ok=True);os.replace(stage/'config'/rel,target);target.chmod(0o644);addedConfigs.append(target)
 after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==83
 assert all(after[n]==h for n,h in before['before'].items() if n!=before['oldCore']) and sha(level)==worldHash
 for rel,h in before['preserve'].items():assert sha(root/rel)==h
 receipt=dict(installed=True,starting=True,server_jars=83,unchanged_previous_jars=76,world_unchanged_during_swap=True,backups_created=False,empty_server_atomic_stop=True,players_before_restart=players)
 (stage/'installed.json').write_text(json.dumps(receipt,indent=2));subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);print(json.dumps(receipt))
except BaseException:
 for target in added:os.replace(target,stage/target.name)
 for target in addedConfigs:dest=stage/'config'/target.relative_to(root/'data/config');dest.parent.mkdir(parents=True,exist_ok=True);os.replace(target,dest)
 if not old.exists():os.replace(stage/old.name,old)
 subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);raise
''','server-installed.json')
else:
 remote('''assert (stage/'.owned-social-release').read_text()==info['core']['sha256']
state=json.loads(r(['docker','inspect','--format','{{json .State}}',C]));log=(root/'data/logs/latest.log').read_text(errors='replace')
errors=[l[:260] for l in log.splitlines() if any(k in l for k in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Error whilst ticking block entity','Parsing error loading recipe','Failed to load registries'])]
ready=state['Running'] and state.get('Health',{}).get('Status')=='healthy' and 'Done (' in log and not errors
d=dict(passed=ready,health=state.get('Health',{}).get('Status'),errors=errors[-8:])
if ready:
 before=json.loads((stage/'before.json').read_text());after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==83
 assert all(after[n]==h for n,h in before['before'].items() if n!=before['oldCore'])
 assert after['erez-social-0.1.0.jar']==info['social']['sha256'] and after['interstice-'+info['core']['version']+'.jar']==info['core']['sha256']
 for row in info['addons']:assert after[row['installed_filename']]==row['sha256']
 for rel,h in before['preserve'].items():assert sha(root/rel)==h,rel
 normalized=[]
 for rel,encoded in configs.items():
  actual=(root/'data/config'/rel).read_bytes();expected=base64.b64decode(encoded);parse=json.loads if rel.endswith('.json') else tomllib.loads
  assert parse(actual.decode())==parse(expected.decode()),rel
  if actual!=expected:normalized.append(rel)
 assert props()==before['properties'],'properties';now=fleet();oldIds={(v['body'],v['type'],v.get('owner')) for v in before['fleet']};assert oldIds<={(v['body'],v['type'],v.get('owner')) for v in now},'fleet'
 protocol=rcon('erezsocial_bridge status');protocol=json.loads(protocol);assert protocol['pack']=='0.1.0-alpha.46' and protocol['core']==info['core']['version']
 assert json.loads(rcon('erezsocial_bridge transfers poll'))['transfers']==[]
 d.update(server_jars=83,unchanged_previous_jars=76,core_sha256=info['core']['sha256'],social_sha256=info['social']['sha256'],settings_auth_ops_preserved=True,old_vehicles_preserved=len(oldIds),players=rcon('list'),tps=rcon('neoforge tps'),worlds_replaced=False,backups_created=False,protocol=protocol,dh_loaded='Distant Horizons' in log,managed_config_values_verified=True,normalized_config_files=normalized)
 (stage/'server-deployed.json').write_text(json.dumps(d,indent=2))
print(json.dumps(d))
''','server-deployed.json')
