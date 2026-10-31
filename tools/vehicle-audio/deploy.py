"""Promote only the accepted narrow core, with no players and no world replacement."""
from pathlib import Path
import argparse,subprocess,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release';info=json.loads((stage/'core.json').read_text('utf8'))
common=r"""from pathlib import Path
import subprocess,json,hashlib,os,shutil,re
root=Path('/opt/minecraft/erezcraft');stage=root/'staging/vehicle-audio-20261031';mods=root/'data/mods';name='erezcraft-minecraft-1'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
r=lambda a:re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(a,text=True)).strip()
"""
def run(code,label):
 q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+'info='+repr(info)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=60)
 assert q.returncode==0,q.stderr
 d=json.loads(q.stdout);(stage/label).write_text(json.dumps(d,indent=2)+'\n','utf8');print(json.dumps(d))
def install():
 native=json.loads((stage/'native.json').read_text('utf8'));cold=json.loads((stage/'dedicated-cold.json').read_text('utf8'))
 assert native['passed'] and native['shared_static_cabin_audio'] and native['resource_reload_recovers_engine_and_keeps_radio'] and cold['passed'] and cold['sha256']==info['sha256']
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/tmp/erez-vehicle-audio-promote.jar'],check=True,timeout=60)
 run("""players=r(['docker','exec',name,'rcon-cli','list'])
assert 'There are 0 ' in players or OWNER_IMMEDIATE_DEPLOY,'Players still online'
old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0])==info['base_sha256']
source=Path('/tmp/erez-vehicle-audio-promote.jar');assert sha(source)==info['sha256']
before={f.name:sha(f) for f in mods.glob('*.jar')};assert len(before)==69
preserve={str(f.relative_to(root)):sha(f) for f in [root/'compose.json',root/'data/ops.json',root/'data/whitelist.json',root/'data/server.properties'] if f.is_file()}
stage.mkdir(exist_ok=True);assert not (stage/'installed.json').exists();(stage/'before.json').write_text(json.dumps(dict(mods=before,preserve=preserve,old=old[0].name)))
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
 proof=json.loads((stage/'properties-comment-proof.json').read_text());data=(root/n).read_bytes();lines=data.splitlines(keepends=True)
 assert proof['passed'] and sha(root/n)==proof['after_raw_sha256'] and h==proof['before_raw_sha256']
 lines[1]=re.sub(rb'\d{2}:\d{2}:\d{2}',proof['previous_clock'].encode(),lines[1]);assert hashlib.sha256(b''.join(lines)).hexdigest()==h,'Only generated time comment may differ'
assert (root/'data/erezcraft/level.dat').is_file()
print(json.dumps(dict(passed=True,healthy=True,version=info['version'],sha256=info['sha256'],server_jars=69,other_jars_unchanged=68,settings_and_security_preserved=True,dh_loaded=True,players=r(['docker','exec',name,'rcon-cli','list']),tps=r(['docker','exec',name,'rcon-cli','neoforge tps']),worlds_replaced=False)))
""",'server-deployed.json')
p=argparse.ArgumentParser();p.add_argument('phase',choices=['install','accept']);p.add_argument('--owner-immediate-deploy',action='store_true',help='Use only with a current explicit request to update the main server immediately; saves and restarts normally.');a=p.parse_args();globals()[a.phase]()
