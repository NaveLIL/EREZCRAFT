"""Asset-level import checks, separate from native rendering acceptance."""
from pathlib import Path
import hashlib,json,struct,sys,math
ROOT=Path(__file__).resolve().parents[1];MODEL=Path('D:/repos/Blender/creations/31_eitan_apc')
sys.path.insert(0,str(MODEL/'tools'));from paint_uv import camo_uv
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
d=load(MODEL/'exports/minecraft/eitan_vehicle.json');design=load(MODEL/'source/eitan_E01.json');paint=load(MODEL/'materials/paint_r9.json')
assert d['geometry_sha256']==sha(MODEL/'source/eitan_E01.json')
textures=ROOT/'src/main/resources/assets/interstice/textures/block/eitan'
for row in paint['outputs']:
 p=textures/(row['material']+'.png');raw=p.read_bytes();assert sha(p)==row['output_sha256']
 assert raw[:8]==b'\x89PNG\r\n\x1a\n'
 w,h=struct.unpack('>II',raw[16:24]);assert (w,h)==((512,512) if row['material']=='exterior_camo' else (16,16))
 # The generator verifies opacity, uniform solid colors and PNG roundtrip.
uv_vertices=0;camo_faces=0;bevel_ties=0
for cell in d['cells']:
 for q in cell['base']:
  assert q['material'] in design['palette']
  if q['material']!='exterior_camo':continue
  camo_faces+=1;p=[[v[i]+cell['pos'][i] for i in range(3)] for v in q['vertices'][:3]]
  a=[p[1][i]-p[0][i] for i in range(3)];b=[p[2][i]-p[0][i] for i in range(3)];n=[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
  if max(map(abs,n))<1e-10:continue
  # Vertex decimal quantization can reverse the dominant axis of an exact 45deg bevel.
  maximum=max(map(abs,n));normal_error=4e-7*sum(map(abs,a+b))+1e-12
  axes=[i for i in range(3) if abs(n[i])>=maximum-normal_error]
  bevel_ties+=len(axes)>1
  valid=False
  for axis in axes:
   chosen=[0.,0.,0.];chosen[axis]=1
   if all(max(abs(uv[i]-camo_uv(point,chosen)[i]) for i in range(2))<2e-6 for point,uv in zip(p,q['uv'])):valid=True;break
  assert valid,(p,n,q['uv'])
  uv_vertices+=3
assert camo_faces>500 and uv_vertices>1500
interior=[p for p in design['parts'] if p['name'].startswith(('interior liner','driver footwell','wheel arch inner wall','driver display','troop seat'))]
assert interior and all(p['material']!='exterior_camo' and not any(r['material']=='exterior_camo' for r in p.get('material_rules',[])) for p in interior)
report=dict(passed=True,revision=d['revision'],geometry_sha256=d['geometry_sha256'],runtime_sha256=sha(MODEL/'exports/minecraft/eitan_vehicle.json'),static_camo_faces=camo_faces,world_uv_vertex_checks=uv_vertices,quantized_45deg_bevel_faces=bevel_ties,plain_interior_parts=len(interior),textures=paint['outputs'],scope='Asset hashes, dimensions, global UV continuity and separate cabin materials; native screenshots recorded separately.')
out=ROOT/'docs/verification/EITAN_R9_PAINT.json';out.write_text(json.dumps(report,indent=2)+'\n');print('EITAN_R9_PAINT_ASSET_PASS',camo_faces,uv_vertices)
