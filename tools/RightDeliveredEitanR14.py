"""Right only the exact empty Eitan just delivered; preserve UUID and ownership."""
from DeployEitanR14 import COMMON,record,ssh
record('owner-righting.json',ssh(COMMON+r'''
import time
d=json.loads((stage/'owner-delivery.json').read_text());uid=d['vehicle']['body'];assert uid=='cb6276fb-c398-45b0-b523-3f9b32b54442'
forced=[]
for cx in [-33,-32]:
 for cz in [71,72]:
  q=rcon(C,f'forceload query {cx*16} {cz*16}')
  if 'not marked' in q.lower():rcon(C,f'forceload add {cx*16} {cz*16}');forced.append((cx,cz))
time.sleep(2)
raw=rcon(C,'erezvehicle admin list');b=json.loads(raw[raw.index('['):raw.rindex(']')+1]);v=next(v for v in b if v['body']==uid);assert v['owner']==d['owner_uuid'] and v['occupants']==0
before=rcon(C,'sable info '+uid)
pos=re.search(r'Position: ([-\d.]+) ([-\d.]+) ([-\d.]+)',before);assert pos
x,y,z=map(float,pos.groups());out=rcon(C,f'execute in minecraft:overworld run sable teleport {uid} {x} {y+.8} {z} 0 0')
samples=[]
for n in range(12):
 time.sleep(1);samples.append(rcon(C,'sable info '+uid))
q=re.search(r'Orientation: ([-\d.Ee]+) ([-\d.Ee]+) ([-\d.Ee]+) ([-\d.Ee]+)',samples[-1]);assert q
qx,qy,qz,qw=map(float,q.groups());up=1-2*(qx*qx+qz*qz)
r=dict(passed=up>.9,body=uid,same_owned_vehicle=True,created_count=0,up_y=up,before=before,command_result=out,samples=samples)
(stage/'owner-righting.json').write_text(json.dumps(r,indent=2))
for cx,cz in forced:rcon(C,f'forceload remove {cx*16} {cz*16}')
print(json.dumps(r))
''',timeout=45))
