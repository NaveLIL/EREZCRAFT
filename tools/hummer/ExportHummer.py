"""Export the saved H01-A10, never modifying its assembly or authoring exports.

Run in background Blender. Static solids become ordinary chunk geometry; only
articulated groups are rendered by the vehicle controller. Metres = blocks.
"""
from pathlib import Path
from collections import defaultdict
import ast,bpy,json,math,hashlib,sys
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree

REPO=Path(__file__).resolve().parents[2]
ROOT=Path('D:/repos/Blender/creations/34_hummer_h1')
OUT=ROOT/'exports/minecraft-r1';OUT.mkdir(parents=True,exist_ok=True)
R=16;N=16;HALF=math.sqrt(3)/(2*R)
# Same audited clipping/merging primitives as our existing E01 adapter.
tree=ast.parse(Path('D:/repos/Blender/creations/31_eitan_apc/tools/export_minecraft.py').read_text())
exec(compile(ast.Module(body=[n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name in ['clip','split','merge']],type_ignores=[]),'<shared vehicle geometry>','exec'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
source=ROOT/'assembly/EREZ_H01.blend';before=sha(source)
bpy.ops.wm.open_mainfile(filepath=str(source));scene=bpy.context.scene;scene.frame_set(1)
root=bpy.data.objects['EREZ_H01'];root.animation_data_clear()
# Game-only ergonomic revision: keep housing, switches and legends together.
for o in bpy.data.objects:
    # XZY changes handedness: reflect glyph-local X to retain readable lettering.
    if o.type=='FONT':o.scale.x*=-1
    if o.name=='centre switch console' or o.name.startswith(('control rocker ','control legend ')):
        o.location.y-=.10;o.location.z+=.045
# A shallow mounting plinth bridges the 4–5 cm authored gap below both gates.
# This is a game-cabin addition, with a stable ID and explicit metre dimensions.
bpy.ops.mesh.primitive_cube_add(size=1,location=(-.01,-.055,1.015))
plinth=bpy.context.object;plinth.name='game selector mounting plinth';plinth.dimensions=(.46,.42,.08)
bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
plinth['part_id']=plinth.name;plinth['material_id']='dashboard';plinth.parent=root
for i,y in enumerate([-.15,.04]):
    bpy.ops.mesh.primitive_cone_add(vertices=12,radius1=.030,radius2=.015,depth=.055,location=(-.12+i*.22,y-.004,1.0975))
    boot=bpy.context.object;boot.name='game selector boot '+str(i);boot['part_id']=boot.name;boot['material_id']='seal';boot.parent=root
bpy.context.view_layer.update()
CHANNELS=['DOOR_FL','DOOR_FR','DOOR_RL','DOOR_RR','HOOD','TAILGATE']
PROPS=['door_FL','door_FR','door_RL','door_RR','hood','tailgate']
ANGLES=[82, -82, 82, -82, 67,90]
# Driver radians have the opposite sign for the left doors in source coordinates.
OPEN=[math.radians(82)]*4+[math.radians(67),math.pi/2]
for p in PROPS:root[p]=0.
bpy.context.view_layer.update()
meshes=[o for o in bpy.data.objects if o.type in ['MESH','FONT'] and o.get('part_id') and o.get('material_id')!='ground']
MAP={'paint':0,'paint_dark':1,'rubber':2,'tread':2,'seal':3,'alloy':4,'steel':5,'seat':6,'seat_seam':7,'lining':8,'ivory':8,'floor':9,'dashboard':3,'canvas':10,'canvas_seam':10,'headlamp':11,'amber':12,'needle':12,'red':13,'chassis':14,'dial':15,'screen':15,'glass':3}
cells={};bones={};triangles=0;kinematic_parts={};kinematics=[]
def cell(p):return cells.setdefault(tuple(p),dict(pos=list(p),base=[],boxes=[],groups={}))
def mc(v):return [float(v.x),float(v.z),float(v.y)]
def outward(me):
    # Closed authored prisms may have a clockwise input profile. Blender's
    # two-sided preview conceals that; vanilla culling requires outward winding.
    volume=sum(me.vertices[t.vertices[0]].co.dot(me.vertices[t.vertices[1]].co.cross(me.vertices[t.vertices[2]].co)) for t in me.loop_triangles)/6
    return volume>=-1e-9
def group(o):
    if o.name in kinematic_parts:return kinematic_parts[o.name]
    if o.name.startswith('rear circular lamp') and o.get('material_id')=='red':return 'BRAKE_LIGHTS'
    p=o
    while p and p!=root:
        if p.name.startswith(('DOOR_','WHEEL_','HOOD','TAILGATE','STEERING_WHEEL','WINDOW_','SOFT_TOP_','WIPER_')):return p.name
        if p.name.startswith('STEER_'):return p.name
        if p.name.startswith('SUSPENSION_'):return 'POD_'+p.name[-2:]
        p=p.parent
    return 'GLASS' if o.get('material_id')=='glass' else None
# Constraint-driven rods and saddles are exported from evaluated source poses.
# Rigid transforms sharing the same track are batched into one render bone.
graph=bpy.context.evaluated_depsgraph_get()
dependent=[o for o in meshes if group(o) is None]
rest={o.name:o.evaluated_get(graph).matrix_world.copy() for o in dependent}
swap=Matrix(((1,0,0,0),(0,0,1,0),(0,1,0,0),(0,0,0,1)))
for prop,low,high in [('hood',0,OPEN[4]),('tailgate',0,OPEN[5])]+[('suspension_'+tag,-math.radians(10),math.radians(10)) for tag in ['FL','FR','RL','RR']]:
    tracks={o.name:[] for o in dependent if o.name not in kinematic_parts}
    for step in range(17):
        root[prop]=low+(high-low)*step/16;root.update_tag();bpy.context.view_layer.update()
        graph=bpy.context.evaluated_depsgraph_get()
        for name,track in tracks.items():
            delta=swap@bpy.data.objects[name].evaluated_get(graph).matrix_world@rest[name].inverted_safe()@swap
            track.append([round(delta[row][col],7) for col in range(4) for row in range(4)])
    root[prop]=0;root.update_tag();bpy.context.view_layer.update()
    batches={}
    identity=[1 if row==col else 0 for col in range(4) for row in range(4)]
    for name,track in tracks.items():
        if max(abs(a-b) for sample in track for a,b in zip(sample,identity))<1e-5:continue
        key=tuple(round(v,4) for sample in track for v in sample)
        if key not in batches:
            bone='KIN_'+str(len(kinematics));batches[key]=bone;kinematics.append(dict(name=bone,driver=prop,min=low,max=high,matrices=track))
        kinematic_parts[name]=batches[key]
print('H01_KINEMATICS',len(kinematic_parts),len(kinematics),flush=True)
def faces(poly,mat,origin,tile):
    global triangles
    out=[]
    for k in range(1,len(poly)-1):
        tri=[poly[0],poly[k],poly[k+1]]
        n=(Vector(tri[1])-Vector(tri[0])).cross(Vector(tri[2])-Vector(tri[0]))
        if n.length<1e-10:continue
        axis=max(range(3),key=lambda i:abs(n[i]));uv=[]
        for p in tri:
            loc=[p[i]*2-tile[i] for i in range(3)]
            u,v=(loc[2],1-loc[1]) if axis==0 else (loc[0],loc[2]) if axis==1 else (loc[0],1-loc[1])
            uv.append([round(max(0,min(1,u)),7),round(max(0,min(1,v)),7)])
        vs=[[round(p[i]-origin[i],7) for i in range(3)] for p in tri]
        # Discard zero-area fragments after storage quantization, not source parts.
        if (Vector(vs[1])-Vector(vs[0])).cross(Vector(vs[2])-Vector(vs[0])).length_squared<1e-16:continue
        out.append(dict(material=mat,vertices=vs+[vs[-1]],uv=uv+[uv[-1]]));triangles+=1
        if mat=='glass':
            out.append(dict(material=mat,vertices=[vs[2],vs[1],vs[0],vs[0]],uv=[uv[2],uv[1],uv[0],uv[0]]));triangles+=1
    return out
graph=bpy.context.evaluated_depsgraph_get();display=None
for o in meshes:
    ev=o.evaluated_get(graph);me=ev.to_mesh();me.calc_loop_triangles()
    verts=[mc(ev.matrix_world@v.co) for v in me.vertices]
    if o.name=='dashboard live display':
        display=dict(corners=verts,width_m=.596,height_m=.190)
        ev.to_mesh_clear();continue
    g=group(o);mat=o.get('material_id','paint');assert mat in MAP,mat
    if mat=='floor' and any(s in o.name for s in ['dashboard','tunnel','console']):mat='dashboard'
    positive=outward(me)==(ev.matrix_world.to_3x3().determinant()>=0)
    for t in me.loop_triangles:
        poly=[verts[i] for i in (reversed(t.vertices) if positive else t.vertices)]
        # Half-metre projected UV tiles: fine paint grain, no stretched giant swatches.
        for doubled in split([[v*2 for v in p] for p in poly]):
            tile=[math.floor(sum(p[i] for p in doubled)/len(doubled)+1e-8) for i in range(3)]
            piece=[[v/2 for v in p] for p in doubled]
            if g:bones.setdefault(g,[]).extend(faces(piece,mat,[0,0,0],tile))
            else:
                origin=[math.floor(sum(p[i] for p in piece)/len(piece)+1e-8) for i in range(3)]
                cell(origin)['base'].extend(faces(piece,mat,origin,tile))
    ev.to_mesh_clear()
print('H01_RENDER',len(meshes),triangles,len(bones),flush=True)
direction=Vector((1,.0271,.0137)).normalized()
def collidable(o):
    # Small fittings, transparent panes and running gear never become floor solids.
    return o.type=='MESH' and o.get('material_id') not in ['glass','headlamp','amber','red'] and not any(x in o.name.lower() for x in ['bolt','badge','label','tread','tyre','seal','hinge','chain','strap','knob','wiper','shock','spring','shaft','suspension','cv ','a arm','upright','axle stub','portal hub','brake','antenna'])
def voxelize(objects):
    values=set();graph=bpy.context.evaluated_depsgraph_get()
    for o in objects:
        if not collidable(o):continue
        ev=o.evaluated_get(graph);me=ev.to_mesh();me.calc_loop_triangles();vs=[ev.matrix_world@v.co for v in me.vertices]
        if not vs:ev.to_mesh_clear();continue
        positive=outward(me)==(ev.matrix_world.to_3x3().determinant()>=0)
        bvh=BVHTree.FromPolygons(vs,[list(t.vertices) if positive else list(reversed(t.vertices)) for t in me.loop_triangles],all_triangles=True)
        lo=[math.floor(min(v[i] for v in vs)*R+1e-7) for i in range(3)];hi=[math.ceil(max(v[i] for v in vs)*R-1e-7) for i in range(3)]
        for x in range(lo[0],hi[0]):
            for y in range(lo[1],hi[1]):
                for z in range(lo[2],hi[2]):
                    key=(x,z,y)
                    if key in values:continue
                    center=Vector(((x+.5)/R,(y+.5)/R,(z+.5)/R));_,_,_,distance=bvh.find_nearest(center)
                    hit,normal,_,_=bvh.ray_cast(center,direction,100) if distance>HALF else (None,None,None,None)
                    if distance<=HALF+1e-7 or hit is not None and normal.dot(direction)>0:values.add(key)
        ev.to_mesh_clear()
    return values
def encoded(values):
    out=defaultdict(set)
    for v in values:out[tuple(n//R for n in v)].add(tuple(n%R for n in v))
    return {p:merge(v) for p,v in out.items()}
static=[o for o in meshes if group(o) is None]
for p,boxes in encoded(voxelize(static)).items():cell(p)['boxes']=boxes
groups=[];spec=[]
for index,(name,prop,angle) in enumerate(zip(CHANNELS,PROPS,OPEN)):
    joint=bpy.data.objects[name];closed=joint.matrix_world.copy()
    root[prop]=angle;root.update_tag();bpy.context.view_layer.update()
    delta=swap@joint.matrix_world@closed.inverted_safe()@swap
    axis_index=1 if index<4 else 0;axis_name='Y' if index<4 else 'X'
    angles=delta.to_euler('XYZ');game_angle=angles[axis_index]
    assert max(abs(angles[i]) for i in range(3) if i!=axis_index)<1e-5
    root[prop]=0;root.update_tag();bpy.context.view_layer.update()
    parts=[o for o in meshes if (lambda g:g==name or g and g.startswith('WINDOW_') and name=='DOOR_'+g[-2:])(group(o))]
    states=[];whole=set();pose_error=0.;pivot=mc(joint.matrix_world.translation)
    for j in range(N+1):
        root[prop]=angle*j/N;root.update_tag();bpy.context.view_layer.update()
        actual=swap@joint.matrix_world@closed.inverted_safe()@swap
        expected=Matrix.Translation(Vector(pivot))@Matrix.Rotation(game_angle*j/N,4,axis_name)@Matrix.Translation(-Vector(pivot))
        pose_error=max(pose_error,max(abs(actual[row][col]-expected[row][col]) for row in range(4) for col in range(4)))
        values=voxelize(parts);whole.update(values);states.append(encoded(values))
    assert pose_error<1e-5,(name,pose_error)
    root[prop]=0;root.update_tag();bpy.context.view_layer.update()
    # Union adjacent samples for the contact state during movement.
    for j in range(N):
        merged={}
        for p in states[j].keys()|states[j+1].keys():merged[p]=states[j].get(p,[])+states[j+1].get(p,[])
        states.append(merged)
    for j,state in enumerate(states):
        for p,boxes in state.items():cell(p)['groups'].setdefault(index,[[] for _ in states])[j]=boxes
    pivot=mc(bpy.data.objects[name].matrix_world.translation)
    lo=[min(v[i] for v in whole)/R for i in range(3)];hi=[(max(v[i] for v in whole)+1)/R for i in range(3)]
    groups.append(dict(name=name,index=index,pose_count=N+1,sweep_count=N,swept_min=lo,swept_max=hi))
    spec.append(dict(id=name,pivot=pivot,axis=axis_name,angle_deg=round(math.degrees(game_angle),5),pose_max_matrix_error=pose_error))
    print('H01_COLLISION',name,len(whole),flush=True)
controller=[0,0,0];mounts=[]
for tag in ['FL','FR','RL','RR']:
    hub=mc(bpy.data.objects['WHEEL_'+tag].matrix_world.translation);side=-1 if tag[1]=='L' else 1
    pos=[-1 if side<0 else 0,0,-2 if tag[0]=='F' else 1]
    mounts.append(dict(slot=len(mounts),bone='WHEEL_'+tag,pos=pos,hub=hub,axle=0 if tag[0]=='F' else 1,side=side));cell(pos)
cell(controller)
ordered=[]
for i,(p,c) in enumerate(sorted(cells.items())):
    c['id']=i;c['groups']=[dict(index=k,states=v) for k,v in sorted(c['groups'].items())];ordered.append(c)
seats=[]
for s in json.loads((ROOT/'source/interfaces.json').read_text())['seats']:
    p=s['hip_m'];seats.append(dict(id=s['id'],role='driver' if not seats else 'passenger',position_m=p,facing='forward'))
result=dict(revision='H01-A10-MC1',runtime_revision='h01-v1',steps=N,geometry_sha256=sha(ROOT/'source/parameters.json'),assembly_sha256=before,cells=ordered,bones=[dict(name=k,quads=v) for k,v in bones.items()],collision_groups=groups,groups=spec,kinematics=kinematics,monitors=[],display=display,steering_pivot=mc(bpy.data.objects['STEERING_WHEEL'].matrix_world.translation),steering_axis=[0,-.45,-.893],mounts=mounts,seats=seats,controller=controller,material_tiles=MAP,render_triangles=triangles,source_objects=len(meshes))
(OUT/'hummer_vehicle.json').write_text(json.dumps(result,separators=(',',':'))+'\n')
# Bake each authored swatch to a power-of-two game texture. This is a lossless
# material assignment workflow, with a small inset to exclude atlas boundaries.
# Keeping NPOT image sizes out of the block atlas preserves global mip levels.
import numpy as np
atlas=bpy.data.images.load(str(ROOT/'materials/minecraft-r1/h01_material_atlas.png'))
w,h=atlas.size;pixels=np.array(atlas.pixels[:],dtype=np.float32).reshape(h,w,4)
tex=OUT/'textures';tex.mkdir(exist_ok=True)
for name,tile in MAP.items():
    col,row=tile%4,tile//4
    xs=np.linspace(col*w/4+4,(col+1)*w/4-5,256).astype(int)
    ys=np.linspace((3-row)*h/4+4,(4-row)*h/4-5,256).astype(int)
    values=pixels[ys[:,None],xs[None,:],:].copy()
    if name=='glass':values[:,:,:3]=(.70,.84,.79);values[:,:,3]=1
    image=bpy.data.images.new('H01-MC-'+name,width=256,height=256,alpha=True)
    image.pixels.foreach_set(values.ravel());image.filepath_raw=str(tex/(name+'.png'));image.file_format='PNG';image.save()
    bpy.data.images.remove(image)
assert sha(source)==before
print('H01_EXPORT',json.dumps(dict(cells=len(cells),bones=len(bones),triangles=triangles,assembly_sha256=before)),flush=True)
