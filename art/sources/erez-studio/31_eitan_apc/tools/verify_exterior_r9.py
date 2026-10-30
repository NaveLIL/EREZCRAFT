"""Finite closed-shell sightline checks and source-driven R9 proportions."""
from pathlib import Path
import bpy,json,hashlib,math
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());P=d['parameters']
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update()
v=[];f=[];dg=bpy.context.evaluated_depsgraph_get()
for ob in bpy.data.objects:
 if ob.type!='MESH' or not ob.get('component'):continue
 ev=ob.evaluated_get(dg);me=ev.to_mesh();me.calc_loop_triangles();off=len(v);v.extend(ev.matrix_world@p.co for p in me.vertices);f.extend(tuple(off+i for i in t.vertices) for t in me.loop_triangles);ev.to_mesh_clear()
b=BVHTree.FromPolygons(v,f,all_triangles=True);miss=[];count=0
for name,origin,end_y in [('rear',(0,2.80,1.70),5.6),('bow',(-.6,-2.2,1.65),-5.3)]:
 for ix in range(-12,13):
  for iz in range(5,33):
   start=Vector(origin);end=Vector((ix*.13,end_y,iz*.1));ray=end-start;hit,_,_,_=b.ray_cast(start,ray.normalized(),ray.length);count+=1
   if hit is None:miss.append([name,list(end)])
assert not miss,miss[:20]
roof_top=next(p for p in d['parts'] if p['name']=='troop roof')['center'][2]+.05
assert abs(P['rear_shoulder_top_z_m']-roof_top)>=.015,'Coplanar roof/shoulder top causes flicker'
ax=P['axles_y_m'];gaps=[ax[i+1]-ax[i] for i in range(3)]
assert abs(gaps[0]-gaps[2])<1e-10 and gaps[1]>gaps[0]+.5,gaps
shield=next(p for p in d['parts'] if p['name']=='bow underside shield');assert abs(max(v[1] for v in shield['vertices'])-ax[0])<.001,'Approach cut must end at front axle'
assert abs(P['ramp_hinge_m'][1]-ax[-1])<.001,'Ramp hinge must align with the rear axle'
for side in [-1,1]:
 part=next(p for p in d['parts'] if p['name']==f'projecting aft hull shoulder {side}');aft=part['vertices'][-6:];low=min(aft,key=lambda p:p[2]);high=max(aft,key=lambda p:p[2]);assert abs((high[1]-low[1])/(high[2]-low[2])-.38/1.17)<.002,'Inclined stern cut required'
report=dict(passed=True,revision=d['revision'],closed_shell_visibility_rays=count,misses=miss,axle_centres_m=ax,axle_gaps_m=gaps,reference_sha256='0e4d2a04bc857e1f147c4b44a158ef09bb8f4d3ee1077c9fb3b5d804b254ae46',geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),scope='Finite bow/rear line-of-sight fan in closed pose; not continuous watertight or dynamics certification.')
(ROOT/'reports/EXTERIOR_R9.json').write_text(json.dumps(report,indent=2)+'\n');print('EXTERIOR_R9_VISIBILITY_PASS',count)
