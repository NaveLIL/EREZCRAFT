"""Install only seven pinned addons, after acceptance and delivery, on an empty server."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-release';candidate=json.loads((ROOT/'.verification/create-expansion-r1/candidate.json').read_text())
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','install','status']);a=p.parse_args()
header='info='+repr(candidate)+'\n'+r'''
from pathlib import Path
import subprocess,json,hashlib,os,re,shutil,time
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/create-expansion-alpha45';mods=root/'data/mods';C='erezcraft-minecraft-1'
assert stage.parent.resolve()==(root/'staging').resolve() and not stage.is_symlink()
run=lambda a:subprocess.check_output(a,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def rcon(s):return re.sub(r'\x1b\[[0-9;]*m','',run(['docker','exec',C,'rcon-cli',s])).strip()
def props():return dict(l.split('=',1) for l in (root/'data/server.properties').read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'))
def fleet():
 raw=rcon('erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
'''
def ssh(code,file):
 r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=header+code,encoding='utf8',capture_output=True,timeout=55);assert r.returncode==0,r.stderr[-2500:]
 d=json.loads(r.stdout);(S/file).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d));return d
if a.phase=='stage':
 assert json.loads((ROOT/'docs/verification/CREATE_EXPANSION_ACCEPTANCE.json').read_text())['passed']
 ssh('''assert run(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
assert not stage.exists();assert shutil.disk_usage(root).free>2*1024**3;stage.mkdir(mode=0o750)
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==69;assert before[info['core']['jar'].replace(chr(92),'/').rsplit('/',1)[-1]]==info['core']['sha256']
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json'] if p.is_file()}
snapshot=dict(before=before,preserve=preserve,properties=props(),fleet=fleet(),players=rcon('list'))
(stage/'before.json').write_text(json.dumps(snapshot,indent=2));(stage/'.owned-create-expansion').write_text(info['core']['sha256'])
print(json.dumps(dict(prepared=True,server_jars=69,players=snapshot['players'],old_vehicle_count=len(snapshot['fleet']),production_changed=False)))
''','server-stage.json')
 # Reuse the verified cache populated by the exact-artifact dedicated probe.
 ssh("""for row in [*info['mods'],info['compat']]:
 source=Path('/tmp')/('erez-expansion-'+row['filename']);assert sha(source)==row['sha256'];shutil.copyfile(source,stage/row['filename'])
print(json.dumps(dict(candidates_copied_from_verified_cache=True,addons=8,production_changed=False)))
""",'server-cached.json')
 ssh('''assert (stage/'.owned-create-expansion').read_text()==info['core']['sha256']
for row in [*info['mods'],info['compat']]:assert sha(stage/row['filename'])==row['sha256']
assert json.loads((stage/'before.json').read_text())['before']=={p.name:sha(p) for p in mods.glob('*.jar')}
print(json.dumps(dict(staged=True,addons=8,production_changed=False)))
''','server-staged.json')
elif a.phase=='install':
 for file,key in [('delivery.json','passed'),('https-staged.json','public_https_verified')]:assert json.loads((S/file).read_text())[key]
 ssh('''assert (stage/'.owned-create-expansion').read_text()==info['core']['sha256'];assert not (stage/'installed.json').exists()
before=json.loads((stage/'before.json').read_text());assert before['before']=={p.name:sha(p) for p in mods.glob('*.jar')}
for row in [*info['mods'],info['compat']]:assert sha(stage/row['filename'])==row['sha256'] and not (mods/row['filename']).exists()
players=rcon('list');rcon('save-all flush');policy=json.loads(run(['docker','inspect',C]))[0]['HostConfig']['RestartPolicy'];original=policy['Name'] or 'no'
if original=='on-failure' and policy.get('MaximumRetryCount',0):original+=':'+str(policy['MaximumRetryCount'])
subprocess.run(['docker','update','--restart=no',C],check=True,capture_output=True)
try:
 try:rcon('execute unless entity @a run stop')
 except subprocess.CalledProcessError:pass
 for _ in range(35):
  if run(['docker','inspect','--format','{{.State.Status}}',C])=='exited':break
  time.sleep(1)
 if run(['docker','inspect','--format','{{.State.Status}}',C])!='exited':
  subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);print(json.dumps(dict(installed=False,deferred_players_present=True,players=rcon('list'),production_changed=False)));raise SystemExit(0)
except BaseException:
 subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);raise
level=root/'data'/props().get('level-name','erezcraft')/'level.dat';assert level.resolve().is_relative_to((root/'data').resolve());world_hash=sha(level);added=[]
try:
 for row in [*info['mods'],info['compat']]:
  target=mods/row['filename'];assert target.resolve().is_relative_to(mods.resolve());os.replace(stage/row['filename'],target);target.chmod(0o644);added.append(target)
 after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==77 and all(after[n]==h for n,h in before['before'].items());assert sha(level)==world_hash
 for rel,h in before['preserve'].items():assert sha(root/rel)==h
 receipt=dict(installed=True,starting=True,addons=8,server_jars=77,all_previous_jars_unchanged=69,world_unchanged_during_swap=True,worlds_copied=False,backups_created=False,empty_server_atomic_stop=True,players_before_restart=players)
 (stage/'installed.json').write_text(json.dumps(receipt,indent=2));subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);print(json.dumps(receipt))
except BaseException:
 for target in added:target.rename(stage/('failed-'+target.name))
 subprocess.run(['docker','update','--restart='+original,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);raise
''','server-installed.json')
else:
 ssh('''assert (stage/'.owned-create-expansion').read_text()==info['core']['sha256'];state=json.loads(run(['docker','inspect','--format','{{json .State}}',C]));log=(root/'data/logs/latest.log').read_text(errors='replace')
errors=[l[:250] for l in log.splitlines() if any(k in l for k in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Error whilst ticking block entity','Parsing error loading recipe','Failed to load registries'])]
ready=state['Running'] and state.get('Health',{}).get('Status')=='healthy' and 'Done (' in log and not errors
d=dict(passed=ready,health=state.get('Health',{}).get('Status'),errors=errors[-8:],started_at=state['StartedAt'])
if ready:
 before=json.loads((stage/'before.json').read_text());after={p.name:sha(p) for p in mods.glob('*.jar')};assert len(after)==77 and all(after[n]==h for n,h in before['before'].items())
 for row in [*info['mods'],info['compat']]:assert after[row['filename']]==row['sha256']
 for rel,h in before['preserve'].items():assert sha(root/rel)==h
 assert props()==before['properties'];now=fleet();old_ids={(v['body'],v['type'],v.get('owner')) for v in before['fleet']};new_ids={(v['body'],v['type'],v.get('owner')) for v in now};assert old_ids<=new_ids
 d.update(server_jars=77,all_previous_jars_unchanged=69,added_mods=[r['project'] for r in info['mods']]+[info['compat']['mod_id']],compat_sha256=info['compat']['sha256'],core_sha256=info['core']['sha256'],dh_loaded='Distant Horizons' in log,settings_auth_ops_preserved=True,old_vehicles_preserved=len(old_ids),players=rcon('list'),tps=rcon('neoforge tps'),worlds_replaced=False,backups_created=False)
 assert d['dh_loaded'];(stage/'server-deployed.json').write_text(json.dumps(d,indent=2))
print(json.dumps(d))
''','server-deployed.json')
