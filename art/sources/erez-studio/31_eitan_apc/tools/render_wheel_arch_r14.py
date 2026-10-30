from pathlib import Path
import bpy,json,math,hashlib
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1];bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));d=json.loads((ROOT/'source/eitan_E01.json').read_text());s=bpy.context.scene;s.cycles.samples=12;images={};sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
views=[('r14-front',(10,-13,6),(0,0,1.55),10.8,(1400,1000),1),('r14-wheelbays',(13,.5,2.25),(0,.1,1.36),9.5,(1600,800),1),('r14-wheel-turn',(6,-6,2.6),(1.25,-2.45,1.25),4.7,(1400,1000),1),('r14-aisle',(0,3.05,2.05),(0,-1.2,1.65),4,(1200,772),41)]
for name,pos,target,scale,wh,frame in views:
 s.frame_set(frame)
 for o in bpy.data.objects:
  if o.type=='MESH' and o.get('component'):o.hide_render=name=='r14-wheelbays' and o['component'].startswith('WHEEL_')
 if name=='r14-wheel-turn':
  for g in d['groups']:
   if not g['id'].startswith('WHEEL_'):continue
   hub=Vector(g['pivot']);o=bpy.data.objects[g['id']];o.location.z=.72+.35
   if int(g['id'][-1])<3:o.rotation_euler.z=-math.atan((2.445-hub.y)/(5.245/math.tan(math.pi/6)+hub.x))
 s.camera.data.type='PERSP' if name=='r14-aisle' else 'ORTHO';s.camera.data.ortho_scale=scale;s.camera.data.lens=20;s.camera.location=pos;s.camera.rotation_euler=(Vector(target)-s.camera.location).to_track_quat('-Z','Y').to_euler();s.render.resolution_x,s.render.resolution_y=wh
 p=ROOT/('preview/'+name+'.png');s.render.filepath=str(p);bpy.ops.render.render(write_still=True);images[p.name]=sha(p)
report=dict(revision=d['revision'],geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),images_sha256=images,scope='Unmodified Blender studio renders, not Minecraft. Wheel-bay view hides wheels for lining inspection; wheel-turn view sets declared maximum compression and full steering. No scene file saved.')
(ROOT/'reports/RENDER_R14.json').write_text(json.dumps(report,indent=2)+'\n');print('R14_PREVIEWS_READY',len(images))
