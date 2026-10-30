"""Finite full-cabin shell fan, without furniture masking a missing panel."""
from pathlib import Path
import bpy,json,math,hashlib
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));bpy.context.scene.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get();vv=[];ff=[]
selected=[]
for o in bpy.data.objects:
 if o.type!='MESH' or not o.get('component'):continue
 group=o['component'];n=o.name
 if not(group in ['HULL','ROOF','RAMP','RAMP_DOOR','DRIVER_HATCH','COMMANDER_HATCH','TROOP_HATCH_L','TROOP_HATCH_R'] or n.startswith('interior liner ') or n=='engine partition liner'):continue
 if n.startswith(('WHEEL_','actuator ','RAMP_ACTUATOR','headlight','rear light','marker light','ramp floodlight','roof rack','exhaust')):continue
 ev=o.evaluated_get(dg);me=ev.to_mesh();me.calc_loop_triangles();off=len(vv);vv.extend(ev.matrix_world@p.co for p in me.vertices);ff.extend(tuple(off+i for i in t.vertices) for t in me.loop_triangles);ev.to_mesh_clear();selected.append(n)
t=BVHTree.FromPolygons(vv,ff,all_triangles=True);origins=[(-.6,-1.92,1.5),(-.6,-1.92,2.05),(0,-.8,1.5),(0,-.8,2.25)]+[(x,y,z) for x in [-.4,0,.4] for y in [.3,1.5,2.8] for z in [1.3,2.3]];miss=[];count=0
for pos in origins:
 start=Vector(pos)
 for elev in range(-85,86,5):
  e=math.radians(elev)
  for azimuth in range(0,360,5):
   a=math.radians(azimuth);dr=Vector((math.cos(e)*math.cos(a),math.cos(e)*math.sin(a),math.sin(e)));v,_,_,_=t.ray_cast(start,dr,20);count+=1
   if v is None:miss.append(dict(origin=pos,elevation=elev,azimuth=azimuth))
r=dict(passed=not miss,revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),viewpoints=len(origins),visibility_rays=count,miss_count=len(miss),miss_samples=miss[:50],scope='5 degree directional sampling from empty cabin viewpoints, excluding seats, loose equipment, wheels and actuators; not continuous sealing or native shader validation.')
(ROOT/f"reports/CABIN_SHELL_{d['revision'].split('-')[-1]}.json").write_text(json.dumps(r,indent=2)+'\n');print('CABIN_SHELL_R12',count,len(miss))
