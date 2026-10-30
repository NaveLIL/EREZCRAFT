"""Render the accepted saved scene without mutating its assembly bytes."""
from pathlib import Path
import bpy,argparse,sys,json,hashlib,math,shutil
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser();parser.add_argument('--views',default='');args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []);selected=set(args.views.split(',')) if args.views else None
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));d=json.loads((ROOT/'source/eitan_E01.json').read_text());s=bpy.context.scene;s.cycles.samples=8
objects=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component')]
views=[('r11-cutaway',(9,9,10),(0,0,1.3),10.5,(1200,858),1),('r11-driver',tuple(d['parameters']['driver_eye_m']),(-.60,-2.56,1.75),4,(1200,676),1),('r11-aisle',(0,3.05,2.05),(0,-1.2,1.65),4,(1200,772),41),('r11-seat',(0,.90,2.20),(-1.02,.6,1.55),4,(1200,900),1),('r11-open',(-8,13,6),(0,.8,1.35),11.2,(1200,858),41)]
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();images={}
previous=ROOT/'reports/RENDER_R11.json'
if previous.exists():
 old=json.loads(previous.read_text())
 if old.get('geometry_sha256')==sha(ROOT/'source/eitan_E01.json') and old.get('assembly_sha256')==sha(ROOT/'assembly/eitan_E01.blend'):images.update(old['images_sha256'])
inspection_lights=[]
for y in [-2.2,-.9,.6,2.0]:
 light=bpy.data.lights.new('CABIN QA studio softbox '+str(y),'AREA');light.energy=35;light.shape='DISK';light.size=.45;ob=bpy.data.objects.new(light.name,light);s.collection.objects.link(ob);ob.location=(0,y,2.39);inspection_lights.append(ob)

for name,pos,target,scale,wh,frame in views:
 if selected and name not in selected:continue
 for o in objects:o.hide_render=False
 for o in inspection_lights:o.hide_render=name!='r11-driver'
 s.frame_set(frame);s.render.resolution_x,s.render.resolution_y=wh;s.camera.data.type='PERSP' if name in ['r11-driver','r11-aisle','r11-seat'] else 'ORTHO';s.camera.data.ortho_scale=scale;s.camera.location=pos;s.camera.rotation_euler=(Vector(target)-s.camera.location).to_track_quat('-Z','Y').to_euler()
 if name=='r11-driver':s.camera.data.lens=36/(2*math.tan(math.radians(70)/2)*(16/9))
 if name in ['r11-aisle','r11-seat']:s.camera.data.lens=20 if name=='r11-aisle' else 26
 if name=='r11-cutaway':
  for o in bpy.data.objects['ROOF'].children_recursive+bpy.data.objects['ANTENNAS'].children_recursive:
   if o.type=='MESH':o.hide_render=True
  for o in objects:
   if o.name.startswith(('sloped modular side 1','interior liner 1','projecting aft hull shoulder 1','overhead service channel 1')):o.hide_render=True
 path=ROOT/('preview/'+name+'.png');s.render.filepath=str(path);bpy.ops.render.render(write_still=True);images[path.name]=sha(path)
 mapped={'r11-aisle':'aisle','r11-seat':'seat','r11-front':'hero','r11-rear':'rear','r11-side':'side','r11-open':'boarding','r11-driver':'driver','r11-cutaway':'cutaway','r11-top':'top'}[name];shutil.copyfile(path,ROOT/('preview/eitan_E01_'+mapped+'.png'))
report=dict(revision=d['revision'],geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),images_sha256=images,views=list(images),scope='Blender studio previews, not Minecraft screenshots. Rendering does not save or modify the verified scene. Driver inspection uses Blender softboxes, not evidence of game lighting or video feeds.')
(ROOT/'reports/RENDER_R11.json').write_text(json.dumps(report,indent=2)+'\n');print('R11_PREVIEWS_READY',len(images))
