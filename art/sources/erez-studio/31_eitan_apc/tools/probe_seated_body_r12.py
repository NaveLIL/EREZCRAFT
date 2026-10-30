"""Neutral vanilla-scale compact rider fit: diagnostic, not native acceptance."""
from pathlib import Path
import bpy,json,math,hashlib
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get()
faces=[[1,3,2,0],[6,7,5,4],[4,5,1,0],[3,7,6,2],[2,6,4,0],[5,7,3,1]]
def shape(name,v):return dict(name=name,v=v,tree=BVHTree.FromPolygons(v,faces),lo=Vector(tuple(min(p[i] for p in v) for i in range(3))),hi=Vector(tuple(max(p[i] for p in v) for i in range(3))))
obs=[]
for o in bpy.data.objects:
 if o.type!='MESH' or not o.get('component') or o['component'].startswith('WHEEL_') or o['component']=='ANTENNAS':continue
 ev=o.evaluated_get(dg);me=ev.to_mesh();v=[ev.matrix_world@p.co for p in me.vertices];f=[list(p.vertices) for p in me.polygons];ev.to_mesh_clear();q=shape(o.name,v);q['tree']=BVHTree.FromPolygons(v,f);obs.append(q)
def inside(t,p):
 dr=Vector((1,.0271,.0137)).normalized();at,n,_,_=t.ray_cast(p,dr,100);return at is not None and n.dot(dr)>0

def hit(a,b):
 dep=[min(a['hi'][i],b['hi'][i])-max(a['lo'][i],b['lo'][i]) for i in range(3)]
 if min(dep)<.001:return None
 if a['tree'].overlap(b['tree']) or inside(a['tree'],b['v'][0]) or inside(b['tree'],a['v'][0]):return [round(v*1000,2) for v in dep]
 return None
S=.9375/16;avatars=[];rows=[];toe=[]
for seat in d['seats']:
 x,y,z=seat['position_m'];y+=.16 if seat['role']=='driver' else 0;orient=(math.pi/2 if x<0 else -math.pi/2) if seat['facing']=='inward' else 0;rz=Matrix.Rotation(orient,3,'Z');foot=Vector((x,y,z-.54))
 parts=[('torso',(-4,0,-2),(4,12,2),(0,3.2,-4),(.5,0,0))]
 for side in [-1,1]:parts.append(('leg '+str(side),(-2,0,-2),(2,12,2),(side*1.9,11.8 if seat['role']=='troop' else 12.2,1.37 if seat['role']=='troop' else 0),(-1.4 if seat['role']=='troop' else -1.0 if seat['role'] in ['driver','commander'] else -.92,-side*.06,-side*.01)))
 for name,lo,hi,pivot,ang in parts:
  mat=Matrix.Rotation(ang[2],3,'Z')@Matrix.Rotation(ang[1],3,'Y')@Matrix.Rotation(ang[0],3,'X');v=[]
  for a in [lo[0],hi[0]]:
   for b in [lo[1],hi[1]]:
    for c in [lo[2],hi[2]]:
     p=Vector(pivot)+mat@Vector((a,b,c));v.append(foot+rz@Vector((p.x*S,p.z*S,1.4071875-p.y*S)))
  q=shape(seat['id']+' '+name,v);q['seat']=seat['id'];avatars.append(q)
  if name.startswith('leg'):toe.append(dict(seat=seat['id'],leg=name,min_z_m=q['lo'].z,above_visual_floor_m=q['lo'].z-d['parameters']['floor_z_m']))
  for ob in obs:
   dep=hit(q,ob)
   if dep:rows.append(dict(seat=seat['id'],body_part=name,obstacle=ob['name'],aabb_depth_mm=dep))
pairs=[]
for i,a in enumerate(avatars):
 for b in avatars[:i]:
  if a['seat']==b['seat']:continue
  dep=hit(a,b)
  if dep:pairs.append([a['name'],b['name'],dep])
r=dict(revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),contacts=rows,passenger_contacts=pairs,feet=toe,scope='Neutral torso and rigid single-piece legs from the declared pose; armour, arms/items and dynamic animation remain native checks. Upholstery contact is retained for review, not silently suppressed.')
(ROOT/f"reports/SEATED_BODY_{d['revision'].split('-')[-1]}.json").write_text(json.dumps(r,indent=2)+'\n');print('R12_BODY_CONTACTS',len(rows),len(pairs))
