"""Source/render contracts before the native and dedicated tests."""
from pathlib import Path
import json,hashlib,math
ROOT=Path(__file__).resolve().parents[2];RES=ROOT/'src/main/resources';AS=RES/'assets/interstice';report={}
d=json.loads((RES/'data/interstice/rd01/vehicle.json').read_text(encoding='utf-8'))
assert len(d['mounts'])==6 and len(d['seats'])==2 and len(d['monitors'])==2
assert d['seats'][0]['position_m']==[-.46,-1.92,2.385]
assert all(len(g['matrices'])==17 for g in d['kinematics'])
blade=next(g for g in d['collision_groups'] if g['name']=='BLADE')['index']
tool=next(g for g in d['collision_groups'] if g['name']=='TOOLS')['index'];assert blade!=tool
def blade_floor(pose):return min(c['pos'][1]+b[1] for c in d['cells'] for g in c['groups'] if g['index']==blade for b in g['states'][pose])
assert blade_floor(16)-blade_floor(0)>.55
assert hashlib.sha256(Path('D:/repos/Blender/creations/33_road_builder/assembly/EREZ_RD01.blend').read_bytes()).hexdigest()==d['assembly_sha256']
checks=0
for c in d['cells']:
 for g in c['groups']:
  assert len(g['states'])==33
  for pose in g['states']:
   for b in pose:assert all(math.isfinite(v) and 0<=v<=1 for v in b) and all(b[i]<=b[i+3] for i in range(3))
report.update(cells=len(d['cells']),bones=len(d['bones']),mechanisms=len(d['collision_groups']),source_unchanged=True)
for name in ['asphalt_road','road_foundation','bridge_road_deck']:
 variants=json.loads((AS/'blockstates'/f'{name}.json').read_text(encoding='utf-8'))['variants'];assert len(variants)==840
 for key in variants:
  properties=dict(field.split('=') for field in key.split(','))
  assert 0<=int(properties['base'])<=20 and 0<=int(properties['rise'])<=4
 for location in {v['model'] for v in variants.values()}:
  p=AS/'models'/Path(location.split(':')[1]+'.json');assert p.is_file(),str(p)
  model=json.loads(p.read_text(encoding='utf-8'))
  for q in model.get('quads',[]):
   v=q['vertices'];assert all(len(p)==3 and all(math.isfinite(x) and -.001<=x<=1.002 for x in p) for p in v)
   a=[v[1][i]-v[0][i] for i in range(3)];b=[v[2][i]-v[0][i] for i in range(3)]
   n=[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
   if all(p[1]>.001 for p in v) and all(abs(n[i])<1e-7 for i in [0,2]) and abs(n[1])>1e-7:assert n[1]>0,(location,v)
   checks+=1
report.update(road_states=2520,road_faces_checked=checks,passed=True,scope='Static asset checks only; native and dedicated results are separate receipts')
p=ROOT/'.verification/rd01-r1';p.mkdir(exist_ok=True);(p/'asset-check.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
print(json.dumps(report))
