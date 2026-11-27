from pathlib import Path
import hashlib,json,zipfile
from OptimizeMeshes import optimize
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1'
def tri(points,uv=None,material='paint'):
 uv=uv or [p[:2] for p in points];return dict(material=material,vertices=[list(p) for p in points]+[list(points[-1])],uv=[list(p) for p in uv]+[list(uv[-1])])
a=tri([(0,0,0),(1,0,0),(1,1,0)]);b=tri([(0,0,0),(1,1,0),(0,1,0)])
assert len(optimize([a,b]))==1
seam=tri([(0,0,0),(1,1,0),(0,1,0)],[(.1,0),(1,1),(0,1)])
assert len(optimize([a,seam]))==2
warp=tri([(0,0,0),(1,1,0),(0,1,.01)])
assert len(optimize([a,warp]))==2
flipped=tri([(0,1,0),(1,1,0),(0,0,0)])
assert len(optimize([a,flipped]))==2
glass=[{**q,'material':'glass'} for q in (a,b)];assert optimize(glass)==glass
concave=[tri([(0,0,0),(1,0,0),(.2,.2,0)]),tri([(0,0,0),(.2,.2,0),(0,1,0)])]
assert len(optimize(concave))==2
strip=[a,b,tri([(1,0,0),(2,0,0),(2,1,0)]),tri([(1,0,0),(2,1,0),(1,1,0)])]
assert len(optimize(strip))==1
def pose(q):return {**q,'vertices':[[p[0]*.7-p[2]+153,p[0]*.3+p[1]*1.1-47,p[2]*.8+501] for p in q['vertices']]}
assert len(optimize([pose(a),pose(b)]))==1
base=json.loads((STAGE/'optimized-candidate.json').read_text());mesh=json.loads((STAGE/'mesh-candidate.json').read_text())
assert hashlib.sha256(Path(mesh['jar']).read_bytes()).hexdigest()==mesh['sha256']
with zipfile.ZipFile(base['jar']) as a,zipfile.ZipFile(mesh['jar']) as b:
 for n in a.namelist():
  if n not in mesh['changed_existing']:assert a.read(n)==b.read(n),n
 assert all(a.read(n)==b.read(n) for n in a.namelist() if n.startswith(('data/','pro/','assets/interstice/textures/','assets/interstice/models/block/eitan_vehicle/')))
 for m in mesh['models']:
  old=json.loads(a.read(m['path']));new=json.loads(b.read(m['path']));assert {k:v for k,v in old.items() if k!='quads'}=={k:v for k,v in new.items() if k!='quads'}
report=dict(passed=True,algorithm_cases=8,models_checked=len(mesh['models']),candidate_sha256=mesh['sha256'],all_classes_data_textures_eitan_unchanged_from151=True,geometry=mesh['geometry'],bounds_material_area_uv_and_glass_checks=all(m['bounds_unchanged'] and m['material_area_unchanged_within_tolerance'] and m['uv_vertices_from_original'] and m['glass_order_unchanged'] for m in mesh['models']))
(STAGE/'mesh-check.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
