from pathlib import Path
import subprocess,json
ROOT=Path(__file__).resolve().parents[1]
code='''import subprocess,json,re,time
C='erezcraft-minecraft-1';uid='cb6276fb-c398-45b0-b523-3f9b32b54442'
def rcon(s):
 r=subprocess.run(['docker','exec',C,'rcon-cli',s],capture_output=True,text=True,timeout=20);assert r.returncode==0,r.stderr;return re.sub(r'\\x1b\\[[0-9;]*m','',r.stdout).strip()
raw=rcon('erezvehicle admin list');v=next(v for v in json.loads(raw[raw.index('['):raw.rindex(']')+1]) if v['body']==uid)
assert v['type']=='eitan' and v['occupants']==0
forced=[]
try:
 for x in [-513,-507]:
  for z in [1161,1174]:
   if 'not marked' in rcon(f'forceload query {x} {z}').lower():
    rcon(f'forceload add {x} {z}');forced.append((x,z))
 time.sleep(2)
 checks=[]
 for x in [-512,-510,-508]:
  for z in [1164,1168,1172]:
   floor=rcon(f'execute if block {x} 63 {z} minecraft:sand');checks.append(floor)
   assert 'passed' in floor.lower(),(x,z,floor)
   for y in [65,67]:
    air=rcon(f'execute if block {x} {y} {z} minecraft:air');assert 'passed' in air.lower(),(x,y,z,air)
 result=rcon(f'sable teleport {uid} -510 66 1168 0 0')
 time.sleep(5)
 info=rcon('sable info '+uid)
 q=re.search(r'Orientation: ([-\\d.Ee]+) ([-\\d.Ee]+) ([-\\d.Ee]+) ([-\\d.Ee]+)',info);assert q,info
 qx,qy,qz,qw=map(float,q.groups());up=1-2*(qx*qx+qz*qz)
 assert up>.9,info
 rcon('save-all flush')
 print(json.dumps(dict(rescued=True,body=uid,result=result,position=info,up=up,owner_preserved=v['owner'],new_vehicle_created=False)))
finally:
 for x,z in forced:rcon(f'forceload remove {x} {z}')
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=55);assert r.returncode==0,r.stderr[-2000:]
(ROOT/'.verification/vehicle-contacts-release/eitan-rescued.json').write_text(r.stdout,encoding='utf8');print(r.stdout)
