"""Add original CPM and the personal assignment helper, preserving every live JAR."""
from pathlib import Path
import subprocess,json,hashlib,argparse
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/avatar-pk03-release'
p=argparse.ArgumentParser();p.add_argument('phase',choices=['install','accept']);a=p.parse_args()
files=[Path('D:/repos/Blender/catalog/custom_player_models/CustomPlayerModels-1.21-0.6.27a.jar'),ROOT/'build/libs/erez-avatars-0.3.0.jar']
rows={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in files}
model_sha=hashlib.sha256((ROOT/'src/avatarSupport/resources/avatars/kizya_PK03.cpmdata').read_bytes()).hexdigest()
native=json.loads((STAGE/'native.json').read_text());assert native['passed'] and native['visual_gate_passed'] and native['added_jars']==rows
common=r'''
from pathlib import Path
import subprocess,json,hashlib,shutil,os
root=Path('/opt/minecraft/erezcraft');data=root/'data';mods=data/'mods';stage=root/'staging/avatar-pk03-production-20261031';name='erezcraft-minecraft-1'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
run=lambda args:subprocess.check_output(args,text=True).strip()
'''+ 'rows='+repr(rows)+'\nmodel_sha='+repr(model_sha)+'\n'
if a.phase=='install':
 for f in files:subprocess.run(['scp','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/avatar-prod-'+f.name],check=True,timeout=60)
 code=r'''
assert not stage.exists(),'Already installed; use accept'
assert 'There are 0 ' in run(['docker','exec',name,'rcon-cli','list']),'Players online; do not interrupt'
before={p.name:sha(p) for p in mods.glob('*.jar')};assert len(before)==67 and not any(n in before for n in rows)
assert before['interstice-0.7.0-preview.137-skat-usability.jar']=='a9bd3f6b11eb0fbed7803d963d1754551775e24a9d543b5e258d438e4dba7771'
preserve={str(p.relative_to(root)):sha(p) for p in [root/'compose.json',data/'ops.json',data/'whitelist.json'] if p.exists()}
props=lambda:dict(l.split('=',1) for l in (data/'server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
for n,h in rows.items():assert sha(Path('/tmp/avatar-prod-'+n))==h
stage.mkdir();(stage/'before.json').write_text(json.dumps(dict(mods=before,preserve=preserve,properties=props())))
run(['docker','exec',name,'rcon-cli','save-all flush']);run(['docker','stop','-t','40',name])
assert run(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
for n,h in rows.items():
 target=mods/(n+'.pending');shutil.copyfile('/tmp/avatar-prod-'+n,target);assert sha(target)==h;os.replace(target,mods/n)
assert len(list(mods.glob('*.jar')))==69
run(['docker','start',name]);print(json.dumps(dict(installed=True,server_jars=69,added_jars=rows,backups_created=False,worlds_replaced=False)))
'''
else:code=r'''
state=json.loads(run(['docker','inspect','--format','{{json .State}}',name]));assert state['Running'] and state['Health']['Status']=='healthy'
log=(data/'logs/latest.log').read_text(errors='replace');assert 'Done (' in log and 'Distant Horizons' in log and 'erez_cpm_guard' in log and 'cpm' in log
assert not any(t in log for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
before=json.loads((stage/'before.json').read_text());after={p.name:sha(p) for p in mods.glob('*.jar')}
assert len(after)==69 and all(after[n]==h for n,h in before['mods'].items()) and all(after[n]==h for n,h in rows.items())
assert all(sha(root/n)==h for n,h in before['preserve'].items())
props=dict(l.split('=',1) for l in (data/'server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'));assert props==before['properties']
import base64
entry=json.loads((data/'erezcraft/data/cpm.json').read_text())['skins']['f644c73e-3c3f-4bbd-83e5-074e8c552b31']
assert entry['forced'] and hashlib.sha256(base64.b64decode(entry['model'])).hexdigest()==model_sha
print(json.dumps(dict(passed=True,healthy=True,dh_loaded=True,server_jars=69,added_jars=rows,existing_jars_unchanged=67,settings_preserved=True,personal_assignment_persisted=True,model_sha256=model_sha,worlds_replaced=False,backups_created=False,players=run(['docker','exec',name,'rcon-cli','list']),tps=run(['docker','exec',name,'rcon-cli','neoforge tps']))))
'''
r=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+code,capture_output=True,text=True,encoding='utf8',timeout=60)
assert r.returncode==0,r.stderr[-1800:]
d=json.loads(r.stdout);(STAGE/('installed.json' if a.phase=='install' else 'server-deployed.json')).write_text(json.dumps(d,indent=2)+'\n',encoding='utf8');print(json.dumps(d))
