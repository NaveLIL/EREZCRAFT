"""Conservative solid wheel envelope including continuous spin and suspension travel.
Yaw intervals use inflated sampled convex volumes; this is geometric, not dynamics."""
from pathlib import Path
import bpy,bmesh,json,math,hashlib
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def mesh(o):
 ev=o.evaluated_get(dg);me=ev.to_mesh();v=[ev.matrix_world@q.co for q in me.vertices];f=[list(q.vertices) for q in me.polygons];ev.to_mesh_clear();return dict(name=o.name,v=v,f=f,lo=[min(q[k] for q in v) for k in range(3)],hi=[max(q[k] for q in v) for k in range(3)],tree=BVHTree.FromPolygons(v,f))
def inside(t,p):
 ray=Vector((1,.0271,.0137)).normalized();h,n,_,_=t.ray_cast(p,ray,100);return h is not None and n.dot(ray)>0
links=tuple(p['name']+' ' for p in d['suspension_links']);obs=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component')];fixed=[mesh(o) for o in obs if not o['component'].startswith('WHEEL_') and o['component']!='ANTENNAS' and not o.name.startswith(links)]
rows=[];hits=[];intervals=0;margin=.012;travel=(-1.17,.35);step=math.radians(1);segments=96
for g in [g for g in d['groups'] if g['id'].startswith('WHEEL_')]:
 hub=Vector(g['pivot']);wheel=[mesh(o) for o in obs if o['component']==g['id']];vertices=[p-hub for q in wheel for p in q['v']];half=max(abs(p.x) for p in vertices);radius=max(math.hypot(p.y,p.z) for p in vertices);yaw=[]
 if int(g['id'][-1])<3:
  for sign in [-1,1]:yaw.append(math.atan((2.445-hub.y)/(5.245/math.tan(sign*math.pi/6)+hub.x)))
 else:yaw=[0,0]
 n=max(1,math.ceil((max(yaw)-min(yaw))/step));max_interval=(max(yaw)-min(yaw))/n
 # Every point between yaw nodes is within this displacement of the nearest node.
 bound=math.hypot(half,radius)*max_interval/2
 sag=(radius+margin)*(1-math.cos(math.pi/segments))
 assert bound+sag<margin,(bound,sag,margin)
 base=[Vector((x,(radius+margin)*math.cos(k*math.tau/segments),z+(radius+margin)*math.sin(k*math.tau/segments))) for x in [-half-margin,half+margin] for z in travel for k in range(segments)]
 bm=bmesh.new();verts=[bm.verts.new(p) for p in base];bmesh.ops.convex_hull(bm,input=verts,use_existing_faces=False);bm.verts.ensure_lookup_table();bm.verts.index_update();vv=[v.co.copy() for v in bm.verts];ff=[[v.index for v in f.verts] for f in bm.faces];bm.free();rowhits=0
 for i in range(n+1):
  angle=min(yaw)+(max(yaw)-min(yaw))*i/n;r=Matrix.Rotation(-angle,3,'Z');v=[hub+r@p for p in vv];lo=[min(p[k] for p in v) for k in range(3)];hi=[max(p[k] for p in v) for k in range(3)];tree=BVHTree.FromPolygons(v,ff);intervals+=1
  for q in fixed:
   if any(min(hi[k],q['hi'][k])-max(lo[k],q['lo'][k])<1e-6 for k in range(3)):continue
   if tree.overlap(q['tree']) or any(inside(tree,p) for p in q['v']) or any(inside(q['tree'],p) for p in v):hits.append(dict(wheel=g['id'],yaw_deg=math.degrees(angle),obstacle=q['name']));rowhits+=1
 rows.append(dict(wheel=g['id'],radius_m=radius,half_width_m=half,yaw_min_deg=math.degrees(min(yaw)),yaw_max_deg=math.degrees(max(yaw)),yaw_nodes=n+1,max_yaw_displacement_bound_m=bound,polygon_sag_bound_m=sag,contacts=rowhits))
 print('R13_ENVELOPE',g['id'],n+1,rowhits,flush=True)
report=dict(revision=d['revision'],geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),passed=not hits,continuous_spin_enclosed=True,continuous_vertical_travel_m=travel,yaw_inflation_margin_m=margin,angular_nodes=intervals,wheels=rows,intersections=hits,scope='Conservative solid cylinder hull encloses all evaluated wheel vertices at every spin and all travel in the declared interval. Inflated yaw samples bound inter-node displacement and polygon sag. Against fixed rendered meshes, not a native Offroad/Sable solver or exported voxel-collision acceptance.')
(ROOT/'reports/WHEEL_ENVELOPE_R13.json').write_text(json.dumps(report,indent=2)+'\n');print('R13_ENVELOPE_RESULT',len(hits),flush=True)
