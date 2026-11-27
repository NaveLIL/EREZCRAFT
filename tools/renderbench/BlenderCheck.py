"""Background Blender geometry/UV visual comparison; original assemblies are read-only."""
from pathlib import Path
import bpy,hashlib,json,math,sys,zipfile
import numpy as np
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[2]
args=sys.argv[sys.argv.index('--')+1:];vehicle=args[0];assert vehicle in ('hummer','rd01')
project=Path('D:/repos/Blender/creations')/('34_hummer_h1' if vehicle=='hummer' else '33_road_builder')
assembly=project/'assembly'/('EREZ_H01.blend' if vehicle=='hummer' else 'EREZ_RD01.blend');sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();source_hash=sha(assembly)
out=project/'verification'/'runtime153';out.mkdir(parents=True,exist_ok=True)
base=ROOT/'.verification/vehicle-contacts-r1/interstice-0.7.0-preview.149-vehicle-contacts-1fa3ac98f4.jar'
candidate=json.loads((ROOT/'.verification/renderbench-r1/shader-candidate.json').read_text());optimized=Path(candidate['jar']);assert sha(optimized)==candidate['sha256']
bpy.ops.wm.read_factory_settings(use_empty=True);scene=bpy.context.scene;scene.render.resolution_x=960;scene.render.resolution_y=640;scene.render.resolution_percentage=100;scene.render.film_transparent=True
formats=[x.identifier for x in scene.render.image_settings.bl_rna.properties['file_format'].enum_items];scene.render.image_settings.file_format=next(x for x in formats if x=='PNG')
if hasattr(scene,'eevee') and hasattr(scene.eevee,'taa_render_samples'):scene.eevee.taa_render_samples=32
scene.world=bpy.data.worlds.new('Inspection ambient');scene.world.use_nodes=True;world=next(n for n in scene.world.node_tree.nodes if n.type=='BACKGROUND');world.inputs['Color'].default_value=(.15,.15,.15,1);world.inputs['Strength'].default_value=.7
materials={};textures=out/'textures';textures.mkdir(exist_ok=True)
with zipfile.ZipFile(optimized) as z:
 for n in z.namelist():
  if n.startswith(f'assets/interstice/textures/block/{vehicle}/') and n.endswith('.png'):(textures/Path(n).name).write_bytes(z.read(n))
 for p in sorted(textures.glob('*.png')):
  mat=bpy.data.materials.new(p.stem);mat.use_nodes=True;bsdf=next(n for n in mat.node_tree.nodes if n.type=='BSDF_PRINCIPLED');bsdf.inputs['Roughness'].default_value=.8;image=mat.node_tree.nodes.new('ShaderNodeTexImage');image.image=bpy.data.images.load(str(p));mat.node_tree.links.new(image.outputs['Color'],bsdf.inputs['Base Color'])
  if p.stem=='glass':bsdf.inputs['Alpha'].default_value=.15
  materials[p.stem]=mat
fallback=bpy.data.materials.new('Fallback');fallback.diffuse_color=(.3,.3,.3,1)
def make(path,label):
 collection=bpy.data.collections.new(label);scene.collection.children.link(collection);points=[];polys=[];uvs=[];mats=[]
 with zipfile.ZipFile(path) as z:
  data=json.loads(z.read(f'data/interstice/{vehicle}/vehicle.json'));parts=[]
  for bone in data['bones']:
   if bone['name']=='SOFT_TOP_INSTALLED':continue
   ns,p=bone['model'].split(':');parts.append((f'assets/{ns}/models/{p}_0.json',[0,0,0]))
  for c in data['cells']:parts.append((f'assets/interstice/models/block/{vehicle}_vehicle/c{c["id"]}_0.json',c['pos']))
  material_names=[]
  for name,offset in parts:
   model=json.loads(z.read(name))
   for q in model['quads']:
    count=3 if q['vertices'][2]==q['vertices'][3] and q['uv'][2]==q['uv'][3] else 4
    order=list(reversed(range(count)));ids=[];faceuv=[]
    for i in order:
     v=q['vertices'][i];ids.append(len(points));points.append((v[0]+offset[0],v[2]+offset[2],v[1]+offset[1]));faceuv.append(q['uv'][i])
    polys.append(ids);uvs.append(faceuv)
    material=q['material']
    if material not in material_names:material_names.append(material)
    mats.append(material_names.index(material))
 mesh=bpy.data.meshes.new(label);mesh.from_pydata(points,[],polys);mesh.update();obj=bpy.data.objects.new(label,mesh);collection.objects.link(obj)
 for m in material_names:mesh.materials.append(materials.get(m,fallback))
 layer=mesh.uv_layers.new(name='Original atlas UV')
 for face,faceuv,mat in zip(mesh.polygons,uvs,mats):
  face.material_index=mat
  for loop,uv in zip(face.loop_indices,faceuv):layer.data[loop].uv=uv
 mesh.calc_loop_triangles();array=np.asarray(points,dtype=float);bounds=np.stack((array.min(0),array.max(0)))
 return collection,obj,dict(vertices=len(points),faces=len(polys),triangles=len(mesh.loop_triangles),bounds=bounds.tolist())
old,old_obj,old_stats=make(base,'Original runtime149');new,new_obj,new_stats=make(optimized,'Optimized runtime153');bounds=np.asarray(old_stats['bounds']);need_bounds=np.asarray(new_stats['bounds']);assert np.allclose(bounds,need_bounds,rtol=0,atol=1e-7)
centre=Vector(((bounds[0]+bounds[1])/2).tolist());radius=float(np.linalg.norm(bounds[1]-bounds[0])/2)
light=bpy.data.lights.new('Inspection key','AREA');light.energy=1800;light.shape='DISK';light.size=8;key=bpy.data.objects.new('Inspection key',light);scene.collection.objects.link(key);key.location=centre+Vector((3,-5,7));key.rotation_euler=(centre-key.location).to_track_quat('-Z','Y').to_euler()
sun=bpy.data.lights.new('Inspection fill','SUN');sun.energy=2;fill=bpy.data.objects.new('Inspection fill',sun);scene.collection.objects.link(fill);fill.rotation_euler=(.35,-.7,1.2)
camera=bpy.data.cameras.new('Inspection camera');cam=bpy.data.objects.new('Inspection camera',camera);scene.collection.objects.link(cam);scene.camera=cam;camera.type='ORTHO';camera.ortho_scale=radius*2.25
checks=[]
for name,direction in [('front',(5,-8,4)),('rear',(5,8,4)),('side',(8,0,2))]:
 cam.location=centre+Vector(direction).normalized()*radius*3;cam.rotation_euler=(centre-cam.location).to_track_quat('-Z','Y').to_euler();renders=[]
 for label,visible,hidden in [('baseline',old,new),('optimized',new,old)]:
  visible.hide_render=False;hidden.hide_render=True;scene.render.filepath=str(out/f'{label}-{name}.png');bpy.ops.render.render(write_still=True)
  image=bpy.data.images.load(scene.render.filepath,check_existing=False);pixels=np.asarray(image.pixels[:],dtype=np.float32).reshape((-1,4));renders.append(pixels);bpy.data.images.remove(image)
 a,b=renders;ma=a[:,3]>.05;mb=b[:,3]>.05;union=np.count_nonzero(ma|mb);iou=np.count_nonzero(ma&mb)/max(1,union);diff=np.abs(a-b);row=dict(view=name,silhouette_iou=float(iou),rgb_p99_difference=float(np.quantile(diff[:,:3],.99)),max_difference=float(diff.max()));checks.append(row)
assert sha(assembly)==source_hash,'Authored assembly changed'
report=dict(vehicle=vehicle,blender=bpy.app.version_string,engine=scene.render.engine,assembly_sha256=source_hash,assembly_written=False,candidate_sha256=candidate['sha256'],before=old_stats,after=new_stats,views=checks,passed=all(r['silhouette_iou']>.9995 and r['rgb_p99_difference']<.02 for r in checks),scope='Derived geometry visual inspection in Blender, not in-game screenshots or an engineering certification')
(out/'inspection.json').write_text(json.dumps(report,indent=2)+'\n');print('BLENDER_RUNTIME_INSPECTION',json.dumps(report));assert report['passed'],checks
