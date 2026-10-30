"""Read-only evaluated-mesh audit. Candidates need engineering classification, not blanket suppression."""
from pathlib import Path
import bpy,json,hashlib,itertools,math
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));s=bpy.context.scene;s.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get()
meshes=[]
for ob in bpy.data.objects:
 if ob.type!='MESH' or not ob.get('component') or ob['component'].startswith('WHEEL_') or ob['component']=='ANTENNAS':continue
 ev=ob.evaluated_get(dg);me=ev.to_mesh();vs=[ev.matrix_world@v.co for v in me.vertices];ff=[list(f.vertices) for f in me.polygons];ev.to_mesh_clear();lo=Vector(tuple(min(v[i] for v in vs) for i in range(3)));hi=Vector(tuple(max(v[i] for v in vs) for i in range(3)))
 meshes.append(dict(name=ob.name,group=ob['component'],lo=lo,hi=hi,vertex=vs[0],tree=BVHTree.FromPolygons(vs,ff,epsilon=1e-7)))
def overlap(a,b):return [min(a['hi'][i],b['hi'][i])-max(a['lo'][i],b['lo'][i]) for i in range(3)]
def inside(t,p):
 direction=Vector((1,.0271,.0137)).normalized();hit,normal,_,_=t.ray_cast(p,direction,100);return hit is not None and normal.dot(direction)>0
pairs=[]
for a,b in itertools.combinations(meshes,2):
 if not(a['group']=='INTERIOR' or b['group']=='INTERIOR'):continue
 depth=overlap(a,b)
 if min(depth)<.0005:continue
 hits=a['tree'].overlap(b['tree']);contain=not hits and (inside(a['tree'],b['vertex']) or inside(b['tree'],a['vertex']))
 if hits or contain:pairs.append(dict(a=a['name'],b=b['name'],depth_mm=[round(v*1000,2) for v in depth],surface_pairs=len(hits),containment_candidate=bool(contain)))
heads=[]
for seat in d['seats']:
 x,y,z=seat['position_m'];y+=.16 if seat['role']=='driver' else 0
 box=dict(lo=Vector((x-.25,y-.25,z+.7286)),hi=Vector((x+.25,y+.25,z+1.3146)))
 hits=[]
 for a in meshes:
  dep=overlap(a,box)
  if min(dep)>.002:hits.append(dict(part=a['name'],aabb_penetration_mm=[round(v*1000,2) for v in dep]))
 heads.append(dict(seat=seat['id'],position=[x,y,z],head_candidates=hits))
report=dict(revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),interior_meshes=sum(a['group']=='INTERIOR' for a in meshes),solid_intersection_candidates=pairs,seated_head_candidates=heads,scope='Raw audit, not pass/fail acceptance. Surface contacts and intended embedded fasteners require explicit classification. Head AABBs are conservative visual envelopes, not certified human factors.')
(ROOT/f"reports/CABIN_AUDIT_{d['revision'].split('-')[-1]}.json").write_text(json.dumps(report,indent=2)+'\n');print('CABIN_AUDIT',len(pairs),'pair candidates',sum(len(h['head_candidates']) for h in heads),'head candidates')
