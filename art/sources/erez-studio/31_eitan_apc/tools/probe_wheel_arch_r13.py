from pathlib import Path
import bpy,json,math,hashlib,sys
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1]
d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def mesh(o):
 ev=o.evaluated_get(bpy.context.evaluated_depsgraph_get());me=ev.to_mesh();v=[ev.matrix_world@p.co for p in me.vertices];f=[list(p.vertices) for p in me.polygons];m=[me.materials[p.material_index].name for p in me.polygons];ev.to_mesh_clear();return dict(name=o.name,v=v,f=f,materials=m,lo=Vector(tuple(min(p[k] for p in v) for k in range(3))),hi=Vector(tuple(max(p[k] for p in v) for k in range(3))),tree=BVHTree.FromPolygons(v,f,epsilon=1e-7))
def inward(t,pt):
 dr=Vector((1,.0271,.0137)).normalized();hit,n,_,_=t.ray_cast(pt,dr,100)
 return hit is not None and n.dot(dr)>0

def combined(items):
 v=[];f=[]
 for p in items:
  off=len(v);v+=p['v'];f += [[i+off for i in face] for face in p['f']]
 return v,f
links=[p['name']+' ' for p in d['suspension_links']]
obs=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component') and o['component']!='ANTENNAS']
fixed=[mesh(o) for o in obs if not o['component'].startswith('WHEEL_') and not o.name.startswith(tuple(links))]
hits=[];checks=0;neutral=[];neutral_depths=[];wheel_summaries=[]
for g in [g for g in d['groups'] if g['id'].startswith('WHEEL_')]:
 name=g['id'];hub=Vector(g['pivot']);items=[mesh(o) for o in obs if o['component']==name];v,f=combined(items);axle=int(name[-1])-1
 inputs=[-1,-.5,0,.5,1] if axle<2 else [0];wheelsamples=0;hitposes=0
 for inp in inputs:
  yaw=math.atan((2.445-hub.y)/(5.245/math.tan(inp*math.pi/6)+hub.x)) if inp else 0
  for travel in [-.80,-.50,-.20,0,.10,.20,.30,.35]:
   for spin in [0,11.25,22.5]:
    # source Y is game Z; both source rotation signs invert under the map.
    r=Matrix.Rotation(-yaw,3,'Z')@Matrix.Rotation(-math.radians(spin),3,'X');vv=[hub+Vector((0,0,travel))+r@(p-hub) for p in v]
    lo=Vector(tuple(min(p[k] for p in vv) for k in range(3)));hi=Vector(tuple(max(p[k] for p in vv) for k in range(3)));t=BVHTree.FromPolygons(vv,f,epsilon=1e-7);names=[]
    for b in fixed:
     if any(min(hi[k],b['hi'][k])-max(lo[k],b['lo'][k])<.0005 for k in range(3)):continue
     checks+=1
     pairs=t.overlap(b['tree'])
     if pairs:
      names.append(b['name'])
      if inp==0 and travel==0 and spin==0:
       points=[]
       for idx in sorted({idx for idx,_ in pairs}):
        for vi in f[idx]:
         p=vv[vi]
         if inward(b['tree'],p):
          nearest=b['tree'].find_nearest(p)
          if nearest[0] is not None:points.append((nearest[3],tuple(p),tuple(nearest[0])))
       if points:
        depth,point,surface=max(points);neutral_depths.append(dict(wheel=name,obstacle=b['name'],sampled_inside_depth_m=depth,point_m=point,nearest_surface_m=surface));print('NEUTRAL_PENETRATION',name,b['name'],max(points),flush=True)
    wheelsamples+=1
    if names:
     hitposes+=1;entry=dict(wheel=name,steering_input=inp,yaw_deg=math.degrees(yaw),travel_m=travel,spin_deg=spin,obstacles=names);hits.append(entry)
     if inp==0 and travel==0 and spin==0:neutral.append(entry)
 wheel_summaries.append(dict(wheel=name,samples=wheelsamples,intersecting_poses=hitposes))
 print('WHEEL_PROBE',name,wheelsamples,hitposes,flush=True)
# Sample the exposed inward-facing wall, without tyres/equipment hiding it.
struct=[p for p in fixed if any(p['name'].startswith(n) for n in ['wheel arch inner wall ','front wheelwell liner ','raised wheelwell ','inner side floor underlap ','sloped modular side ','projecting aft hull shoulder ','V belly '])]
materials={};miss=0;backface=0;sample_count=0;examples=[]
for side in [-1,1]:
 for yi in range(150):
  y=-3.5+yi*.05
  for zi in range(15):
   z=.90+zi*.05
   # wall x is ~1.2m; start inside wheel bay, not outside armor.
   origin=Vector((side*1.235,y,z));dr=Vector((-side,0,0));candidates=[]
   for p in struct:
    hit,n,face,dist=p['tree'].ray_cast(origin,dr,1.235)
    if hit is not None:candidates.append((dist,p['name'],p['materials'][face],tuple(hit),n.dot(dr)))
   sample_count+=1
   if not candidates:miss+=1;continue
   hit=min(candidates)
   if hit[4]>=0:backface+=1;continue
   materials[hit[2]]=materials.get(hit[2],0)+1
   if not hit[2].endswith('wheelwell') and len(examples)<16:examples.append(dict(y=y,z=z,side=side,hit=hit))
report=dict(revision=d['revision'],geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),passed=not hits,neutral_intersections=neutral,neutral_penetration_samples=neutral_depths,wheels=wheel_summaries,obstacle_pairs=checks,intersecting_poses=len(hits),intersections=hits,lining=dict(rays=sample_count,missing=miss,backfacing_or_inside_origin=backface,first_hit_materials=materials,other_material_examples=examples),scope='Diagnostic discrete actual evaluated tyre/rim meshes vs fixed body. Suspension links excluded from fixed body; no native physics and no continuous envelope proof. Lining samples include open underside and end boundaries, so misses are diagnostic only.')
(ROOT/'reports/WHEEL_ARCH_R13_DIAGNOSTIC.json').write_text(json.dumps(report,indent=2)+'\n');print('WHEEL_ARCH_DONE',len(hits),'poses; neutral',len(neutral),flush=True)
