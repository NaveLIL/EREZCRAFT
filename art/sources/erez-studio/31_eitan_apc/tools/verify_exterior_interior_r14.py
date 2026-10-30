from pathlib import Path
import bpy,json,hashlib
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();v=[];f=[];names=[];groups=[]
for o in bpy.data.objects:
 if o.type!='MESH' or not o.get('component') or o['component'].startswith('WHEEL_') or o.name.startswith('WHEEL_'):continue
 ev=o.evaluated_get(bpy.context.evaluated_depsgraph_get());m=ev.to_mesh();m.calc_loop_triangles();off=len(v);v.extend(ev.matrix_world@p.co for p in m.vertices);f.extend(tuple(off+i for i in t.vertices) for t in m.loop_triangles);names.extend([o.name]*len(m.loop_triangles));groups.extend([o['component']]*len(m.loop_triangles));ev.to_mesh_clear()
t=BVHTree.FromPolygons(v,f,all_triangles=True);count=0;bad=[]
for side in [-1,1]:
 for yi in range(670):
  y=-3.5+yi*.01
  for zi in range(86):
   z=1.0+zi*.01;hit,n,face,dist=t.ray_cast(Vector((side*2.4,y,z)),Vector((-side,0,0)),2.4);count+=1
   if hit is not None and groups[face]=='INTERIOR':bad.append(dict(side=side,y=y,z=z,name=names[face]))
r=dict(revision=d['revision'],passed=not bad,geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),rays=count,exposed_interior_count=len(bad),samples=bad[:40],scope='10 mm transverse side-grid first-hit ownership without tyres/links masking interior equipment, covering Y -3.5..3.19 and Z1.0..1.85; finite sampling, not a continuous all-angle guarantee.')
(ROOT/'reports/EXTERIOR_INTERIOR_R14.json').write_text(json.dumps(r,indent=2)+'\n');print('EXTERIOR_INTERIOR',count,len(bad),bad[:6],flush=True);assert not bad,bad[:8]
