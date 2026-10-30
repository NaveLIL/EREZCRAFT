"""Render the accepted saved scene without mutating its assembly bytes."""
from pathlib import Path
import bpy,argparse,sys,json,hashlib,math,shutil
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser();parser.add_argument('--views',default='');args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []);selected=set(args.views.split(',')) if args.views else None
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));d=json.loads((ROOT/'source/eitan_E01.json').read_text());s=bpy.context.scene;s.cycles.samples=16
objects=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component')]
views=[('r10-front',(10,-13,6),(0,0,1.55),10.8,(1200,900),1),('r10-rear',(10,13,7),(0,.5,1.55),10.8,(1200,900),1),('r10-top',(0,.2,20),(0,.2,0),10.2,(1100,1500),1),('r10-side',(15,0,2.8),(0,0,1.55),9.8,(1400,900),1),('r10-open',(-8,13,6),(0,.8,1.35),11.2,(1200,900),41),('r10-driver',tuple(d['parameters']['driver_eye_m']),(-.60,-2.56,2.00),4,(1200,675),1),('r10-cutaway',(9,9,10),(0,0,1.3),10.5,(1200,900),1)]
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();images={}
for name,pos,target,scale,wh,frame in views:
 if selected and name not in selected:continue
 for o in objects:o.hide_render=False
 s.frame_set(frame);s.render.resolution_x,s.render.resolution_y=wh;s.camera.data.type='PERSP' if name=='r10-driver' else 'ORTHO';s.camera.data.ortho_scale=scale;s.camera.location=pos;s.camera.rotation_euler=(Vector(target)-s.camera.location).to_track_quat('-Z','Y').to_euler()
 if name=='r10-driver':s.camera.data.lens=36/(2*math.tan(math.radians(70)/2)*(16/9))
 if name=='r10-cutaway':
  for o in bpy.data.objects['ROOF'].children_recursive+bpy.data.objects['ANTENNAS'].children_recursive:
   if o.type=='MESH':o.hide_render=True
  for o in objects:
   if o.name.startswith(('sloped modular side 1','interior liner 1','projecting aft hull shoulder 1','overhead service channel 1')):o.hide_render=True
 path=ROOT/('preview/'+name+'.png');s.render.filepath=str(path);bpy.ops.render.render(write_still=True);images[path.name]=sha(path)
 mapped={'r10-front':'hero','r10-rear':'rear','r10-side':'side','r10-open':'boarding','r10-driver':'driver','r10-cutaway':'cutaway','r10-top':'top'}[name];shutil.copyfile(path,ROOT/('preview/eitan_E01_'+mapped+'.png'))
report=dict(revision=d['revision'],geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),images_sha256=images,views=list(images),scope='Blender studio previews, not Minecraft screenshots. Rendering does not save or modify the verified scene.')
(ROOT/'reports/RENDER_R10.json').write_text(json.dumps(report,indent=2)+'\n');print('R10_PREVIEWS_READY',len(images))
