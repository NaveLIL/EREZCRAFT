"""Promote only the accepted narrow core, with no players and no world replacement."""
from pathlib import Path
import argparse,subprocess,json
root=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('phase',choices=['install','accept']);p.add_argument('--owner-immediate-deploy',action='store_true',help='Owner explicitly requested immediate deployment.');p.add_argument('--continuity',action='store_true');a=p.parse_args()
stage=root/('.verification/radio-continuity-release' if a.continuity else '.verification/fleet-radio-release');info=json.loads((stage/'core.json').read_text('utf8'))
common=r"""from pathlib import Path
import subprocess,json,hashlib,os,shutil,re
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/fleet-radio-20261031';mods=root/'data/mods';name='erezcraft-minecraft-1'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
r=lambda a:re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(a,text=True)).strip()
"""
if a.continuity:common=common.replace('staging/fleet-radio-20261031','staging/radio-continuity-20261031')
def run(code,label):
 q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+'info='+repr(info)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=60)
 assert q.returncode==0,q.stderr
 d=json.loads(q.stdout);(stage/label).write_text(json.dumps(d,indent=2)+'\n','utf8');print(json.dumps(d))
def install():
 cold=json.loads((stage/'dedicated-cold.json').read_text('utf8'))
 if a.continuity:
  acceptance=json.loads((stage/'acceptance.json').read_text('utf8'));assert acceptance['passed'] and acceptance['core']['sha256']==info['sha256'] and acceptance['ui_and_svc_channels_encoder_and_packets_byte_identical']
  publication=json.loads((stage/'published.json').read_text('utf8'));assert publication['public_https_verified'] and publication['sequence']==40
 else:
  native=json.loads((stage/'native.json').read_text('utf8'));assert native['passed'] and native['shared_static_cabin_audio'] and native['resource_reload_recovers_engine_and_keeps_radio']
 assert cold['passed'] and cold['sha256']==info['sha256']
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/tmp/erez-fleet-radio-promote-143.jar'],check=True,timeout=60)
 run("""players=r(['docker','exec',name,'rcon-cli','list'])
assert 'There are 0 ' in players or OWNER_IMMEDIATE_DEPLOY,'Players still online'
old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0])==info['base_sha256']
source=Path('/tmp/erez-fleet-radio-promote-143.jar');assert sha(source)==info['sha256']
before={f.name:sha(f) for f in mods.glob('*.jar')};assert len(before)==69
props=lambda p:hashlib.sha256(json.dumps(sorted(l.split('=',1) for l in p.read_text().splitlines() if '=' in l and not l.startswith('#'))).encode()).hexdigest()
preserve={str(f.relative_to(root)):sha(f) for f in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json',root/'data/server.properties'] if f.is_file()}
stage.mkdir(exist_ok=True);assert not (stage/'installed.json').exists();(stage/'before.json').write_text(json.dumps(dict(mods=before,preserve=preserve,old=old[0].name,properties_semantic=props(root/'data/server.properties'))))
r(['docker','exec',name,'rcon-cli','save-all flush']);r(['docker','stop','-t','40',name]);assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
new=mods/('interstice-'+info['version']+'.jar');pending=mods/(new.name+'.pending');shutil.copyfile(source,pending);assert sha(pending)==info['sha256'];os.replace(pending,new);old[0].unlink()
assert len(list(mods.glob('*.jar')))==69;r(['docker','start',name]);(stage/'installed.json').write_text(json.dumps(info))
print(json.dumps(dict(installed=True,version=info['version'],sha256=info['sha256'],players_before_restart=players,owner_requested_immediate_deployment=OWNER_IMMEDIATE_DEPLOY,worlds_replaced=False,backups_created=False)))
""".replace('OWNER_IMMEDIATE_DEPLOY',repr(a.owner_immediate_deploy)),'installed.json')
def accept():
 run(r"""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));assert state['Running'] and state['Health']['Status']=='healthy'
text=(root/'data/logs/latest.log').read_text(errors='replace');assert 'Distant Horizons' in text and info['version'] in text and 'Done (' in text
assert not any(s in text for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
before=json.loads((stage/'before.json').read_text());after={f.name:sha(f) for f in mods.glob('*.jar')};assert len(after)==69 and all(after.get(n)==h for n,h in before['mods'].items() if n!=before['old'])
assert after['interstice-'+info['version']+'.jar']==info['sha256']
for n,h in before['preserve'].items():
 if sha(root/n)==h:continue
 assert n=='data/server.properties'
 props=lambda p:hashlib.sha256(json.dumps(sorted(l.split('=',1) for l in p.read_text().splitlines() if '=' in l and not l.startswith('#'))).encode()).hexdigest()
 assert props(root/n)==before['properties_semantic'],'Server properties values changed'
assert (root/'data/erezcraft/level.dat').is_file()
print(json.dumps(dict(passed=True,healthy=True,version=info['version'],sha256=info['sha256'],server_jars=69,other_jars_unchanged=68,settings_and_security_preserved=True,dh_loaded=True,players=r(['docker','exec',name,'rcon-cli','list']),tps=r(['docker','exec',name,'rcon-cli','neoforge tps']),worlds_replaced=False)))
""",'server-deployed.json')
globals()[a.phase]()
