"""Give exactly one new owned Eitan near the owner's recorded position."""
import json
from DeployEitanR14 import COMMON,record,ssh
record('owner-delivery.json',ssh(COMMON+r'''
import math,time
assert json.loads((stage/'server-deployed.json').read_text())['passed']
assert run(['docker','inspect','--format','{{.State.Health.Status}}',C])=='healthy'
assert not (stage/'owner-delivery.json').exists(),'Never repeat a successful delivery'
owner=json.loads((stage/'owner-before-restart.json').read_text());dim=owner['dimension'];assert re.fullmatch(r'[a-z0-9_.-]+:[a-z0-9_./-]+',dim)
def bodies():
 raw=rcon(C,'erezvehicle admin list');return json.loads(raw[raw.index('['):raw.rindex(']')+1])
before=bodies();ids={b['body'] for b in before};attempts=[];delivered=None;forced=[]
players=rcon(C,'list')
if owner['name'] in players.split('players online:',1)[-1]:
 raw=rcon(C,'data get entity '+owner['name']+' Pos').split('entity data: ',1)[1];owner['pos']=[float(n) for n in re.findall(r'-?\d+(?:\.\d+)?',raw)]
 current=json.loads(rcon(C,'data get entity '+owner['name']+' Dimension').split('entity data: ',1)[1]);assert current==dim,'Owner changed dimension; do not deliver to an old location'
x,y,z=owner['pos']
try:
 for dx,dz in [(9,0),(-9,0),(0,13),(0,-13),(12,12),(-12,-12),(20,0),(0,24)]:
  xx=math.floor(x)+dx;zz=math.floor(z)+dz
  for cx in range((xx-3)//16,(xx+3)//16+1):
   for cz in range((zz-6)//16,(zz+6)//16+1):
    q=rcon(C,f'execute in {dim} run forceload query {cx*16} {cz*16}')
    if 'not marked' in q.lower():
     rcon(C,f'execute in {dim} run forceload add {cx*16} {cz*16}');forced.append((cx,cz))
  time.sleep(.4)
  cmd=f'execute in {dim} positioned {xx} 0 {zz} positioned over motion_blocking_no_leaves run erezvehicle admin spawn eitan ~ ~ ~ '+owner['uuid']
  out=rcon(C,cmd);attempts.append(dict(x=xx,z=zz,result=out))
  if out.strip():continue
  for _ in range(40):
   time.sleep(.25);after=bodies();fresh=[b for b in after if b['body'] not in ids]
   if fresh:
    assert len(fresh)==1 and fresh[0]['owner']==owner['uuid'] and fresh[0]['type']=='eitan'
    delivered=fresh[0];break
  assert delivered,'Accepted creation is pending or failed; do not create duplicates'
  break
 assert delivered,'No nearby clear loaded site; no terrain changed'
 d=dict(passed=True,owner=owner['name'],owner_uuid=owner['uuid'],vehicle=delivered,attempts=attempts,created_count=1,old_vehicles_removed=0,terrain_replaced=False)
 (stage/'owner-delivery.json').write_text(json.dumps(d,indent=2));print(json.dumps(d))
finally:
 for cx,cz in forced:rcon(C,f'execute in {dim} run forceload remove {cx*16} {cz*16}')
''',timeout=55))
