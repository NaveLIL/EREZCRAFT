"""Offline mesh probes for the cabin; not a substitute for native avatar collision."""
from pathlib import Path
import bpy,json,math,hashlib,itertools
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1]
d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));scene=bpy.context.scene;scene.frame_set(1);bpy.context.view_layer.update()
def mesh(ob):
 ev=ob.evaluated_get(bpy.context.evaluated_depsgraph_get());me=ev.to_mesh();v=[ev.matrix_world@x.co for x in me.vertices];f=[list(x.vertices) for x in me.polygons];ev.to_mesh_clear();return dict(name=ob.name,group=ob.get('component'),f=f,v=v,lo=Vector(tuple(min(p[i] for p in v) for i in range(3))),hi=Vector(tuple(max(p[i] for p in v) for i in range(3))),tree=BVHTree.FromPolygons(v,f,epsilon=1e-7))
def inside(t,p):
 dr=Vector((1,.0271,.0137)).normalized();hit,n,_,_=t.ray_cast(p,dr,100);return hit is not None and n.dot(dr)>0

def contact(a,b):
 if min(min(a['hi'][i],b['hi'][i])-max(a['lo'][i],b['lo'][i]) for i in range(3))<.0005:return False
 return bool(a['tree'].overlap(b['tree'])) or inside(a['tree'],b['v'][0]) or inside(b['tree'],a['v'][0])
obs=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component') and not o['component'].startswith('WHEEL_') and o['component']!='ANTENNAS'];fixed=[mesh(o) for o in obs];head_hits=[];head_samples=0
faces=[[1,3,2,0],[6,7,5,4],[4,5,1,0],[3,7,6,2],[2,6,4,0],[5,7,3,1]]
for seat in d['seats']:
 x,y,z=seat['position_m'];y+=.16 if seat['role']=='driver' else 0;orient=(math.pi/2 if x>0 else -math.pi/2) if seat['facing']=='inward' else 0
 for yaw in [-90,-60,-30,0,30,60,90]:
  # Neutral pitch with the declared seated head drop and a conventional 1 px vanilla helmet. Other armour and
  # unrestricted pitch remain a native visual fit test, explicitly pending.
  rot=Matrix.Rotation(orient+math.radians(yaw),3,'Z');pivot=Vector((x,y,z-d['parameters'].get('seated_pose',{}).get('feet_drop_m',.62)+1.4071875-d['parameters'].get('seated_pose',{}).get('head_drop_m',0)));v=[pivot+rot@Vector((a*.29296875,b*.29296875,h)) for a in [-1,1] for b in [-1,1] for h in [-.05859375,.52734375]]
  box=dict(v=v,lo=Vector(tuple(min(p[i] for p in v) for i in range(3))),hi=Vector(tuple(max(p[i] for p in v) for i in range(3))),tree=BVHTree.FromPolygons(v,faces));head_samples+=1
  for p in fixed:
   if contact(box,p):head_hits.append([seat['id'],yaw,p['name']])
# All source-defined moving members, against unrelated stationary interior.
# Own hinge pins, seat upholstery and seals are analysed separately as joints.
motion=[];samples=0
for g in d['groups']:
 if not g.get('axis') or g['id'].startswith('WHEEL'):continue
 group=bpy.data.objects[g['id']];axis='XYZ'.index(g['axis']);initial=group.rotation_euler.copy();members={g['id']}
 for child in d['groups']:
  if child.get('parent') in members:members.add(child['id'])
 moving=[o for o in obs if o.get('component') in members]
 moving_ids={q['id'] for q in d['groups'] if q.get('axis')}
 def joint(p):
  n=p['name']
  if 'actuator' in n:return True # telescoping system has its own driven sweep test
  if g['id'].startswith('TROOP_SEAT') and n.startswith(g['id']+' hinge '):return True
  if 'HATCH' in g['id'] and ('gasket' in n or 'hinge' in n):return True
  if g['id']=='RAMP' and n.startswith(('ramp hinge','ramp main hinge','fixed ramp sill')):return True
  if g['id']=='RAMP_DOOR' and (n.startswith('ramp door rebate') or n.startswith('ramp door lower rebate')):return True
  return False
 stationary=[p for p in fixed if p['group'] not in members and (p['group'] in ['INTERIOR','HULL','ROOF'] or g['id']=='RAMP_DOOR' and p['group']=='RAMP') and not joint(p)]
 if not moving:continue
 for step in range(22):
  group.rotation_euler[axis]=math.radians(g['open_deg'])*step/21;bpy.context.view_layer.update();samples+=1
  for o in moving:
   a=mesh(o)
   for b in stationary:
    if 'hinge' in o.name and (b['name'] in ['roof centre fore','crew roof','continuous ramp frame'] or b['name']==o.name+' fixed strap'):continue # hinge attachment only; never suppress lid/leaf tests
    if contact(a,b):motion.append([g['id'],step,o.name,b['name']])
 group.rotation_euler=initial;bpy.context.view_layer.update()
# Swept crouching-player-sized boxes through the central access route.
# Minecraft's upright pose is 1.8 m; this cabin's floor/roof demand crouch.
aisle_hits=[];aisle_samples=0
for cy in [-.70,-.40,-.10,.20,.50,.80,1.10,1.40,1.70,2.00,2.30,2.60,2.85]:
 v=[Vector((x,y,z)) for x in [-.30,.30] for y in [cy-.30,cy+.30] for z in [.9475,2.4475]];box=dict(v=v,lo=Vector((-.30,cy-.30,.9475)),hi=Vector((.30,cy+.30,2.4475)),tree=BVHTree.FromPolygons(v,faces));aisle_samples+=1
 for p in fixed:
  if contact(box,p):aisle_hits.append([cy,p['name']])
# Runtime-style affine link sweep, including cabin covers at wheel compression.
suspension_hits=[];suspension_samples=0
for link in d['suspension_links']:
 a=Vector(link['fixed']);rest=Vector(link['moving'])-a;up=Vector((0,0,1));initial=up.rotation_difference(rest.normalized()).to_matrix()
 selected=[p for p in fixed if p['name'].startswith(link['name']+' ')]
 obstacles=[p for p in fixed if p['group']=='INTERIOR' or p['name'] in ['central floor','sealed fore footwell floor','raised wheelwell -1','raised wheelwell 1']]
 for travel in ([-.8,-.5,-.2,0,.1,.2,P] if (P:=d['parameters'].get('wheel_compression_limit_m')) is not None else [-.2,-.1,0,.1,.2,.3,.4]):
  delta=rest+Vector((0,0,travel));scale=Matrix.Diagonal(Vector((1,1,delta.length/rest.length)));xf=up.rotation_difference(delta.normalized()).to_matrix()@scale@initial.transposed();suspension_samples+=1
  for p in selected:
   vs=[a+xf@(v-a) for v in p['v']];q=dict(v=vs,lo=Vector(tuple(min(v[k] for v in vs) for k in range(3))),hi=Vector(tuple(max(v[k] for v in vs) for k in range(3))),tree=BVHTree.FromPolygons(vs,p['f']))
   for b in obstacles:
    if contact(q,b):suspension_hits.append([link['name'],travel,p['name'],b['name']])
report=dict(revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),head_samples=head_samples,head_hits=head_hits,aisle_samples=aisle_samples,aisle_hits=aisle_hits,motion_samples=samples,motion_hits=motion,suspension_samples=suspension_samples,suspension_hits=suspension_hits,scope='Diagnostic evaluated meshes. Neutral-pitch vanilla 1 px helmet and 22 discrete poses per motion channel; not continuous clearance certification or native collision acceptance.')
(ROOT/f"reports/CABIN_PROBES_{d['revision'].split('-')[-1]}.json").write_text(json.dumps(report,indent=2)+'\n');print('CABIN_PROBES',len(head_hits),'head hits',len(motion),'motion hits',len(aisle_hits),'aisle hits')
