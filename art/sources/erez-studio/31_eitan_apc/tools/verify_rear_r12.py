"""Targeted sheet/overlap/lining sightlines at the rear wall, closed and open."""
from pathlib import Path
import bpy,json,hashlib,math,sys
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));s=bpy.context.scene;s.frame_set(1);bpy.context.view_layer.update();dg=bpy.context.evaluated_depsgraph_get()
# Hardware, chairs and loose equipment cannot mask a hole in this check.
prefixes=['projecting aft hull shoulder ','fixed ramp jamb ','ramp side seal ','ramp door rebate ','ramp door lower rebate','ramp door upper rebate','rear aperture ','interior liner ','inner side floor underlap ']
exact=['continuous ramp frame','ramp door leaf','recessed aft roof lintel','aft passage floor extension','central floor','troop roof','rear threshold overlap']
names=[o.name for o in bpy.data.objects if o.type=='MESH' and (o.name in exact or o.name.startswith(tuple(prefixes)))]
owners=[]
def tree():
 global owners
 owners=[];v=[];f=[];dg=bpy.context.evaluated_depsgraph_get()
 for name in names:
  ev=bpy.data.objects[name].evaluated_get(dg);me=ev.to_mesh();me.calc_loop_triangles();off=len(v);v.extend(ev.matrix_world@p.co for p in me.vertices);f.extend(tuple(off+i for i in t.vertices) for t in me.loop_triangles);owners.extend([name]*len(me.loop_triangles));ev.to_mesh_clear()
 return BVHTree.FromPolygons(v,f,all_triangles=True)
b=tree();miss=[];backface=[];count=0

def grid(tag,xs,zs):
 global count
 for x in xs:
  for z in zs:
   for sign in [-1,1]:
    start=Vector((x,3.19 if sign>0 else 3.80,z));dr=Vector((0,sign,0));v,n,face,_=b.ray_cast(start,dr,.75);count+=1
    if v is None:miss.append([tag,sign,x,z])
    elif n.dot(dr)>.01:backface.append([tag,sign,x,z,owners[face],list(n)])
def seq(lo,hi,step):return [lo+(i+.5)*step for i in range(round((hi-lo)/step))]
grid('rear aperture',seq(-.713,.713,.005),seq(.875,2.515,.005))
for sign in [-1,1]:grid('ramp side joint',seq(sign*.713,sign*.690,.0005) if sign<0 else seq(.690,.713,.0005),seq(.89,2.495,.0025))
grid('ramp upper joint',seq(-.69,.69,.0025),seq(2.490,2.520,.0005))
grid('ramp lower joint',seq(-.69,.69,.0025),seq(.875,.892,.0005))
grid('door upper joint',seq(-.34,.34,.0025),seq(2.307,2.330,.0005))
for sign in [-1,1]:grid('door side joint',seq(-.367,-.337,.0005) if sign<0 else seq(.337,.367,.0005),seq(1.10,2.30,.005))
grid('door lower joint',seq(-.34,.34,.0025),seq(1.066,1.094,.0005))
# Independent rear fan from the actual compartment, finite half-space only.
fan=0;fan_miss=[]
for start in [Vector((x,y,z)) for x in [-.55,0,.55] for y in [2.5,2.9] for z in [1.10,1.65,2.35]]:
 for ix in range(-12,13):
  for iz in range(0,31):
   endpoint=Vector((ix*.055,4.4,.89+iz*.053));dr=endpoint-start;v,_,_,_=b.ray_cast(start,dr.normalized(),dr.length);fan+=1
   if v is None:fan_miss.append([list(start),list(endpoint)])
# Centre of each designed opening must become open when commanded.
opening_errors=[]
for group in ['RAMP_DOOR','RAMP']:
 obj=bpy.data.objects[group];axis=2 if group=='RAMP_DOOR' else 0;obj.rotation_euler[axis]=math.radians(next(g for g in d['groups'] if g['id']==group)['open_deg']);bpy.context.view_layer.update();t=tree()
 for x in [-.20,0,.20]:
  for z in [1.30,1.70,2.10]:
   v,_,_,_=t.ray_cast(Vector((x,3.05,z)),Vector((0,1,0)),1.3)
   if v is not None:opening_errors.append([group,x,z,list(v)])
 obj.rotation_euler[axis]=0;bpy.context.view_layer.update()
report=dict(revision=d['revision'],geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),passed=not(miss or backface or fan_miss or opening_errors),sheet_objects=names,inside_plane_y_m=3.19,scope_floor_top_m=.875,closed_joint_rays=count,miss_count=len(miss),miss_samples=miss[:150],backface_count=len(backface),backface_samples=backface[:10],rear_view_fan_rays=fan,rear_fan_miss_count=len(fan_miss),rear_fan_miss_samples=fan_miss[:30],open_portal_samples=18,opening_errors=opening_errors,scope='Finite geometric sightlines from an air plane behind the central floor end, above the 0.875 m aft floor; targeted seams sampled at 0.5 mm across and 2.5/5 mm along. Not continuous watertight certification or a native shader check.')
name='REAR_BEFORE_R12.json' if '--before' in sys.argv else f"REAR_WALL_{d['revision'].split('-')[-1]}.json";(ROOT/'reports'/name).write_text(json.dumps(report,indent=2)+'\n');print('REAR_WALL',count,len(miss),'misses',len(backface),'backfaces',len(fan_miss),'fan misses',len(opening_errors),'blocked openings')
