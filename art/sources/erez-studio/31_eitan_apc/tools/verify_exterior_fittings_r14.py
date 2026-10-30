from pathlib import Path
import bpy,json,hashlib,math
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get()
def mesh(o):
 ev=o.evaluated_get(dg);m=ev.to_mesh();v=[ev.matrix_world@p.co for p in m.vertices];f=[list(p.vertices) for p in m.polygons];ev.to_mesh_clear();return dict(name=o.name,v=v,tree=BVHTree.FromPolygons(v,f),lo=[min(p[k] for p in v) for k in range(3)],hi=[max(p[k] for p in v) for k in range(3)])
body=[mesh(o) for o in bpy.data.objects if o.type=='MESH' and o.name.startswith(('sloped modular side ','bow cheek ','projecting aft hull shoulder '))]
fittings=[mesh(o) for o in bpy.data.objects if o.type=='MESH' and o.name.startswith(('armor fastener ','engine grille '))]
def near(a,b):
 if any(max(a['lo'][k]-b['hi'][k],b['lo'][k]-a['hi'][k])>.003 for k in range(3)):return False
 if a['tree'].overlap(b['tree']):return True
 return any((q:=tree.find_nearest(p))[0] is not None and q[3]<=.003 for vv,tree in [(a['v'],b['tree']),(b['v'],a['tree'])] for p in vv)
anchored={p['name'] for p in fittings if any(near(p,b) for b in body)};direct=sorted(anchored);edges=[]
while True:
 old=len(anchored)
 for a in fittings:
  if a['name'] in anchored:continue
  for b in fittings:
   if b['name'] in anchored and near(a,b):anchored.add(a['name']);edges.append([a['name'],b['name']]);break
 if len(anchored)==old:break
missing=[p['name'] for p in fittings if p['name'] not in anchored];r=dict(revision=d['revision'],passed=not missing,geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),fitting_count=len(fittings),direct_body_contacts=direct,assembly_connections=edges,unmounted=missing,proximity_m=.003,scope='Evaluated surface contact or <=3 mm joining gap for side fasteners and grille assembly to actual armour sheets, not material strength or manufacturing tolerance.')
(ROOT/'reports/EXTERIOR_FITTINGS_R14.json').write_text(json.dumps(r,indent=2)+'\n');print('R14_FITTINGS',len(fittings),missing,flush=True);assert not missing,missing
