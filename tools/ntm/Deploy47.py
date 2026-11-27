"""Install exact accepted JARs after an atomic empty-server stop. No world copies."""
from pathlib import Path
import argparse,base64,hashlib,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','install','status']);a=p.parse_args()
load=lambda p:json.loads(p.read_text(encoding='utf-8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
accepted=load(R/'docs/verification/NTM_ACCEPTANCE.json');assert accepted['release_ready']
candidate=load(S/'release47-candidate.json');assert candidate['core']['sha256']==accepted['current_core']['sha256'] and candidate['compat']['sha256']==accepted['current_compat']['sha256']
source=Path(candidate['root']);rows={n:sha(source/'mods'/n) for n in ['interstice-'+candidate['core']['version']+'.jar','erez-ntm-compat-0.1.0.jar',candidate['ntm']['name']]}
configs={n:base64.b64encode((source/'config'/n).read_bytes()).decode() for n in ['hbm-content.toml','hbm-runtime.toml']}
header='expected='+repr(rows)+'\nconfigs='+repr(configs)+'\ncore='+repr(candidate['core'])+'\n'+r'''from pathlib import Path
import json,subprocess,hashlib,os,base64,re,time,tomllib
root=Path('/opt/minecraft/erezcraft');data=root/'data';stage=root/'staging/ntm-alpha47';mods=data/'mods';C='erezcraft-minecraft-1'
r=lambda args:subprocess.check_output(args,text=True).strip()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def rcon(s):return re.sub(r'\x1b\[[0-9;]*m','',r(['docker','exec',C,'rcon-cli',s])).strip()
def fleet():
 raw=rcon('erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
def player_count():
 raw=rcon('list');m=re.search(r'There are (\d+) of ',raw);assert m,raw;return int(m[1])
def props():return dict(l.split('=',1) for l in (data/'server.properties').read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'))
def configured_subset(actual,wanted):
 return all(k in actual and (configured_subset(actual[k],v) if isinstance(v,dict) else actual[k]==v) for k,v in wanted.items())
def preserved_file(name,digest):
 p=root/name
 if sha(p)==digest:return True
 if name!='data/server.properties':return False
 proof=json.loads((stage/'properties-header-proof.json').read_text());raw=p.read_bytes()
 assert proof['passed'] and proof['original_sha256']==digest and proof['current_sha256']==sha(p)
 new=proof['current_header'].encode();old=proof['original_header'].encode()
 return raw.count(new)==1 and hashlib.sha256(raw.replace(new,old,1)).hexdigest()==digest
assert not stage.is_symlink() and stage.parent.resolve()==(root/'staging').resolve()
'''
def remote(code,name):
    p=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,text=True,encoding='utf-8',capture_output=True,timeout=120)
    assert p.returncode==0,p.stderr[-3000:]
    d=json.loads(p.stdout);(S/name).write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8');print(json.dumps(d));return d
if a.phase=='stage':
    for name,digest in rows.items():
        f=source/'mods'/name;assert sha(f)==digest
        subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/erez-ntm-release-'+name],check=True,timeout=120)
    remote('''assert r(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
assert not stage.exists();assert __import__('shutil').disk_usage(root).free>2*1024**3;stage.mkdir(mode=0o750)
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==83
oldCore=next(n for n in before if n.startswith('interstice-'));assert before[oldCore]==core['base_sha256']
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',data/'ops.json',data/'whitelist.json',data/'server.properties'] if p.is_file()}
for p in (data/'erezcraft').glob('authlib-injector-*.jar'):
 if p.is_file():preserve[str(p.relative_to(root))]=sha(p)
social=data/'config/erez-social.json';raw=social.read_bytes();settings=json.loads(raw)
assert settings['economyBridge'] and settings['chatBridge'] and settings['packVersion']=='0.1.0-alpha.46'
assert raw.count(b'0.1.0-alpha.46')==1
snapshot=dict(before=before,preserve=preserve,fleet=fleet(),oldCore=oldCore,players=player_count(),social_sha256=sha(social),social_settings=settings)
(stage/'before.json').write_text(json.dumps(snapshot,indent=2));(stage/'.owned-ntm-release').write_text(expected['erez-ntm-compat-0.1.0.jar'])
for name,digest in expected.items():
 src=Path('/tmp/erez-ntm-release-'+name);assert sha(src)==digest;__import__('shutil').copyfile(src,stage/name)
for name,encoded in configs.items():
 assert not (data/'config'/name).exists(),'Reconcile any existing custom NTM configuration explicitly'
 (stage/name).write_bytes(base64.b64decode(encoded))
print(json.dumps(dict(staged=True,production_changed=False,players=snapshot['players'],server_base_jars=83,target_server_jars=85,protected_metadata_files=len(preserve))))
''','server47-staged.json')
elif a.phase=='install':
    for f in ['delivery47.json','https47-staged.json','launcher-release/published.json','launcher-release/auto-update.json']:assert load(S/f).get('passed',load(S/f).get('public_https_verified')),f
    remote('''assert (stage/'.owned-ntm-release').read_text()==expected['erez-ntm-compat-0.1.0.jar'] and not (stage/'installed.json').exists()
before=json.loads((stage/'before.json').read_text());assert before['before']=={p.name:sha(p) for p in mods.glob('*.jar')}
for n,h in expected.items():assert sha(stage/n)==h
for n,b in configs.items():assert (stage/n).read_bytes()==base64.b64decode(b) and not (data/'config'/n).exists()
social=data/'config/erez-social.json';assert sha(social)==before['social_sha256']
players=player_count()
if players:
 print(json.dumps(dict(installed=False,deferred_players_present=True,players=players,production_changed=False)));raise SystemExit(0)
policy=json.loads(r(['docker','inspect',C]))[0]['HostConfig']['RestartPolicy'];restart=policy['Name'] or 'no'
if restart=='on-failure' and policy.get('MaximumRetryCount',0):restart+=':'+str(policy['MaximumRetryCount'])
rcon('save-all flush');subprocess.run(['docker','update','--restart=no',C],check=True,capture_output=True)
try:
 try:rcon('execute unless entity @a run stop')
 except subprocess.CalledProcessError:pass
 for _ in range(35):
  if r(['docker','inspect','--format','{{.State.Status}}',C])=='exited':break
  time.sleep(1)
 if r(['docker','inspect','--format','{{.State.Status}}',C])!='exited':
  subprocess.run(['docker','update','--restart='+restart,C],check=True,capture_output=True);print(json.dumps(dict(installed=False,deferred_players_present=True,players=player_count(),production_changed=False)));raise SystemExit(0)
except BaseException:
 subprocess.run(['docker','update','--restart='+restart,C],check=True,capture_output=True);raise
level=data/props().get('level-name','erezcraft')/'level.dat';assert level.resolve().is_relative_to(data.resolve());world_hash=sha(level)
old=mods/before['oldCore'];added=[];added_configs=[];social_changed=False
try:
 os.replace(old,stage/old.name)
 for n in expected:
  target=mods/n;assert not target.exists();os.replace(stage/n,target);target.chmod(0o644);added.append(target)
 for n in configs:
  target=data/'config'/n;os.replace(stage/n,target);target.chmod(0o644);added_configs.append(target)
 raw=social.read_bytes();assert raw.count(b'0.1.0-alpha.46')==1
 temp=social.with_name('erez-social.ntm47.pending');assert not temp.exists();temp.write_bytes(raw.replace(b'0.1.0-alpha.46',b'0.1.0-alpha.47'));temp.chmod(social.stat().st_mode&0o777);os.replace(temp,social);social_changed=True
 now={p.name:sha(p) for p in mods.glob('*.jar')};assert len(now)==85 and all(now[n]==h for n,h in before['before'].items() if n!=before['oldCore'])
 assert all(now[n]==h for n,h in expected.items()) and sha(level)==world_hash
 for n,h in before['preserve'].items():assert preserved_file(n,h),n
 receipt=dict(installed=True,starting=True,server_jars=85,unchanged_previous_jars=82,empty_server_atomic_stop=True,world_unchanged_during_swap=True,worlds_replaced=False,backups_created=False,jvm_policy_unchanged=True,players_before_stop=players)
 (stage/'installed.json').write_text(json.dumps(receipt,indent=2))
except BaseException:
 for target in added:os.replace(target,stage/target.name)
 for target in added_configs:os.replace(target,stage/target.name)
 if social_changed:
  raw=social.read_bytes();assert raw.count(b'0.1.0-alpha.47')==1;social.write_bytes(raw.replace(b'0.1.0-alpha.47',b'0.1.0-alpha.46'));assert sha(social)==before['social_sha256']
 if not old.exists():os.replace(stage/old.name,old)
 subprocess.run(['docker','update','--restart='+restart,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);raise
subprocess.run(['docker','update','--restart='+restart,C],check=True,capture_output=True);subprocess.run(['docker','start',C],check=True,capture_output=True);print(json.dumps(receipt))
''','server47-installed.json')
else:
    remote('''assert (stage/'.owned-ntm-release').read_text()==expected['erez-ntm-compat-0.1.0.jar']
state=json.loads(r(['docker','inspect','--format','{{json .State}}',C]));log=(data/'logs/latest.log').read_text(errors='replace')
errors=[l[:350] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Error whilst ticking block entity','Failed to load registries','Parsing error loading recipe','ModLoadingException','Adding duplicate key'])]
ready=state['Running'] and state.get('Health',{}).get('Status')=='healthy' and 'Done (' in log and not errors
d=dict(passed=ready,health=state.get('Health',{}).get('Status'),errors=errors[-12:])
if ready:
 before=json.loads((stage/'before.json').read_text());now={p.name:sha(p) for p in mods.glob('*.jar')};assert len(now)==85
 assert all(now[n]==h for n,h in before['before'].items() if n!=before['oldCore']) and all(now[n]==h for n,h in expected.items())
 for n,h in before['preserve'].items():assert preserved_file(n,h),n
 for n,b in configs.items():assert configured_subset(tomllib.loads((data/'config'/n).read_text()),tomllib.loads(base64.b64decode(b).decode())),n
 social=json.loads((data/'config/erez-social.json').read_text());old_social=dict(before['social_settings']);old_social['packVersion']='0.1.0-alpha.47';assert social==old_social
 current=fleet();old_ids={(v['body'],v['type'],v.get('owner')) for v in before['fleet']};assert old_ids<={(v['body'],v['type'],v.get('owner')) for v in current}
 bridge=json.loads(rcon('erezsocial_bridge status'));assert bridge['pack']=='0.1.0-alpha.47' and bridge['core']==core['version']
 d.update(server_jars=85,unchanged_previous_jars=82,settings_auth_ops_preserved=True,jvm_policy_unchanged=True,old_vehicles_preserved=len(old_ids),players=player_count(),tps=rcon('neoforge tps'),worlds_replaced=False,backups_created=False,core_sha256=core['sha256'],compat_sha256=expected['erez-ntm-compat-0.1.0.jar'],bridge=bridge,dh_loaded='Distant Horizons' in log)
 (stage/'deployed.json').write_text(json.dumps(d,indent=2))
print(json.dumps(d))
''','server47-deployed.json')
