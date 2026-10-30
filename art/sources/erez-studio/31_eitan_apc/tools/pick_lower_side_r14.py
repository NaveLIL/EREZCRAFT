from pathlib import Path
import bpy,json
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1];bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));s=bpy.context.scene;s.frame_set(1);c=s.camera;c.location=(13,.5,2.25);c.rotation_euler=(Vector((0,.1,1.36))-c.location).to_track_quat('-Z','Y').to_euler();bpy.context.view_layer.update();r=c.rotation_euler.to_matrix();dg=bpy.context.evaluated_depsgraph_get();obs=[]
for o in bpy.data.objects:
 if o.type!='MESH' or not o.get('component') or o['component'].startswith('WHEEL_'):continue
 ev=o.evaluated_get(dg);obs.append((ev,ev.matrix_world.inverted()))
for px,py in [(557,340),(557,380),(557,420),(550,385),(565,385)]:
 start=c.location+r@Vector(((px/1600-.5)*9.5,(.5-py/800)*4.75,0));dr=r@Vector((0,0,-1));hits=[]
 for o,inv in obs:
  ok,p,n,face=o.ray_cast(inv@start,inv.to_3x3()@dr,distance=30)
  if ok:
   world=o.matrix_world@p;hits.append(((world-start).length,o.name,tuple(world)))
 print('PICK',px,py,sorted(hits)[:2],flush=True)
