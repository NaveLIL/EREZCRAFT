from pathlib import Path
import bpy,json,itertools,math,hashlib
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get();items=[]
for o in bpy.data.objects:
 if o.type!='MESH' or not o.get('component') or o['component']=='ANTENNAS':continue
 ev=o.evaluated_get(dg);me=ev.to_mesh();v=[ev.matrix_world@x.co for x in me.vertices];ff=[list(x.vertices) for x in me.polygons];ev.to_mesh_clear();items.append(dict(name=o.name,group=o['component'],v=v,lo=[min(p[i] for p in v) for i in range(3)],hi=[max(p[i] for p in v) for i in range(3)],tree=BVHTree.FromPolygons(v,ff)))
parent=list(range(len(items)));links=[]
def root(a):
 while parent[a]!=a:parent[a]=parent[parent[a]];a=parent[a]
 return a
for i,a in enumerate(items):
 for j in range(i):
  b=items[j]
  if a['group']!='INTERIOR' and b['group']!='INTERIOR':continue
  gap=math.sqrt(sum(max(a['lo'][k]-b['hi'][k],b['lo'][k]-a['hi'][k],0)**2 for k in range(3)))
  if gap>.008:continue
  near=bool(a['tree'].overlap(b['tree']))
  if not near:
   near=any((n:=tt.find_nearest(p)) and n[0] is not None and n[3]<.008 for vv,tt in [(a['v'],b['tree']),(b['v'],a['tree'])] for p in vv)
  if near:parent[root(i)]=root(j);links.append([a['name'],b['name']])
anchors={root(i) for i,a in enumerate(items) if a['group'] in ['HULL','ROOF']};floating={}
for i,a in enumerate(items):
 if a['group']=='INTERIOR' and root(i) not in anchors:floating.setdefault(root(i),[]).append(a['name'])
report=dict(geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),scope='Discrete surface proximity graph within 8 mm; intended internal clearances may appear connected. Does not prove strength or every attachment.',floating_components=list(floating.values()),surface_connections=links)
(ROOT/f"reports/CABIN_MOUNTS_{json.loads((ROOT/'source/eitan_E01.json').read_text())['revision'].split('-')[-1]}.json").write_text(json.dumps(report,indent=2)+'\n');print('CABIN_MOUNTS',json.dumps(report['floating_components']))
