"""Owner-requested removal: inspect the live fleet before selecting an exact body."""
from pathlib import Path
import json,subprocess,argparse
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('--remove',action='store_true');args=p.parse_args()
code='''import subprocess,json,re
C='erezcraft-minecraft-1'
def rcon(s):
 r=subprocess.run(['docker','exec',C,'rcon-cli',s],text=True,capture_output=True,timeout=20)
 assert r.returncode==0,r.stderr
 return re.sub(r'\\x1b\\[[0-9;]*m','',r.stdout).strip()
raw=rcon('erezvehicle admin list');fleet=json.loads(raw[raw.index('['):raw.rindex(']')+1])
print(json.dumps(dict(players=rcon('list'),fleet=fleet,player_pos=rcon('data get entity _NaveL_IL Pos'),player_dimension=rcon('data get entity _NaveL_IL Dimension'),bodies=rcon('execute as _NaveL_IL at @s run sable info @e'))))
'''
if args.remove:
 code=code[:code.index('print(json.dumps(dict(players=')]+'''
uid='9e4583e7-9806-4cc8-ab50-a75f053fc31b'
targets=[v for v in fleet if v['body']==uid]
assert len(targets)==1 and targets[0]['type']=='hummer'
target=targets[0];assert target['owner']=='836c22ec-6f31-4dad-abaf-37fd0795f518'
assert target['dimension']=='minecraft:overworld' and target['occupants']==0
other={v['body'] for v in fleet if v['body']!=uid}
result=rcon('execute in minecraft:overworld run sable remove '+uid)
raw=rcon('erezvehicle admin list');after=json.loads(raw[raw.index('['):raw.rindex(']')+1])
assert uid not in {v['body'] for v in after},result
assert other<={v['body'] for v in after},'Other vehicle no longer loaded; inspect before concluding'
check=rcon('execute in minecraft:overworld run sable info '+uid)
rcon('save-all flush')
health=subprocess.check_output(['docker','inspect','--format','{{.State.Health.Status}}',C],text=True).strip()
assert health=='healthy'
print(json.dumps(dict(removed=True,target=target,result=result,absence=check,other_vehicle_ids_preserved=sorted(other),remaining=after,health=health,restarted=False,backups_created=False)))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=50)
assert r.returncode==0,r.stderr[-2000:]
receipt=json.loads(r.stdout)
stage=ROOT/'.verification/vehicle-contacts-release';(stage/('hummer-removed.json' if args.remove else 'hummer-removal-inspect.json')).write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
print(json.dumps(receipt))
