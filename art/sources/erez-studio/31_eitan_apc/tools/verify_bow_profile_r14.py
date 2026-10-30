from pathlib import Path
import bpy,json,hashlib
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();v=[];f=[]
for o in bpy.data.objects:
 if o.type!='MESH' or o.get('component') not in ['HULL','ROOF']:continue
 if o.name.startswith(('WHEEL_','headlight','roof rack','marker light')):continue
 ev=o.evaluated_get(bpy.context.evaluated_depsgraph_get());me=ev.to_mesh();me.calc_loop_triangles();off=len(v);v.extend(ev.matrix_world@p.co for p in me.vertices);f.extend(tuple(off+i for i in q.vertices) for q in me.loop_triangles);ev.to_mesh_clear()
t=BVHTree.FromPolygons(v,f,all_triangles=True);miss=[];rays=0
# Profile window ahead of the first tyre: lower nose and cheek must meet here.
for side in [-1,1]:
 for yi in range(67):
  y=-4.175+yi*.005
  lower=1.04+(-y-3.95)*(.61/.25) if y<-3.95 else 1.04+(y+3.95)*(.4/-1.15)
  # Exclude the deliberate lower cut below the inclined belly and exterior above cheek.
  upper=1.61+(y+4.2)*(-.18/.58)
  for zi in range(1,int((upper-lower)/.005)):
   z=lower+zi*.005;origin=Vector((side*2.4,y,z));dr=Vector((-side,0,0));hit,_,_,_=t.ray_cast(origin,dr,4.8);rays+=1
   if hit is None:miss.append(dict(y=y,z=z,side=side))
r=dict(revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),passed=not miss,profile_rays=rays,miss_count=len(miss),miss_samples=miss[:30],scope='Two-sided transverse sightlines in the nose profile window ahead of the wheel; tyres, lamps, suspension and equipment excluded. Does not certify every possible view.')
name='BOW_PROFILE_BEFORE_R14.json' if '--before' in __import__('sys').argv else 'BOW_PROFILE_R14.json';(ROOT/'reports'/name).write_text(json.dumps(r,indent=2)+'\n');print('BOW_PROFILE',rays,len(miss),flush=True)
