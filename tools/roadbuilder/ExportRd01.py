"""Read-only RD01-A04 -> game geometry. Source metres are Minecraft blocks.

Only an isolated background Blender instance is used. The authored assembly is
never saved; two game screens and their mounting feet are explicitly recorded.
"""
from pathlib import Path
from collections import defaultdict
import ast,bpy,json,math,hashlib
from mathutils import Vector,Matrix
from mathutils.bvhtree import BVHTree

REPO=Path(__file__).resolve().parents[2]
ROOT=Path('D:/repos/Blender/creations/33_road_builder')
OUT=ROOT/'exports/minecraft-r1';OUT.mkdir(parents=True,exist_ok=True)
R=16;N=16;HALF=math.sqrt(3)/(2*R)
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
source=ROOT/'assembly/EREZ_RD01.blend';before=sha(source)
shared=ast.parse((REPO/'tools/hummer/ExportHummer.py').read_text(encoding='utf-8'))
primitives=ast.parse(Path('D:/repos/Blender/creations/31_eitan_apc/tools/export_minecraft.py').read_text(encoding='utf-8'))
exec(compile(ast.Module(body=[n for n in primitives.body if isinstance(n,ast.FunctionDef) and n.name in ['clip','split','merge']],type_ignores=[]),'<geometry primitives>','exec'))
bpy.ops.wm.open_mainfile(filepath=str(source));scene=bpy.context.scene;scene.frame_set(1)
root=bpy.data.objects['EREZ_RD01'];root.animation_data_clear()
for obj in bpy.data.objects:
    if obj.type=='FONT':obj.scale.x*=-1

def game_box(name,loc,size,material):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc)
    obj=bpy.context.object;obj.name=name;obj.dimensions=size
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    obj.parent=root;obj['part_id']=name;obj['material_id']=material
    obj.data.materials.append(bpy.data.materials[material]);return obj

# Portrait telemetry screen to the left of the original landscape work monitor.
# Bounds avoid the steering rim by 3 cm in X; both are attached to the dashboard.
game_box('game telemetry bezel',(-1.04,-2.85,2.80),(.34,.10,.54),'graphite')
game_box('game telemetry face',(-1.04,-2.793,2.80),(.28,.008,.46),'screen')
game_box('game telemetry mounting foot',(-1.04,-2.85,2.48),(.16,.10,.16),'steel')
bpy.context.view_layer.update()
exclude={'display header'}|{'display segment '+str(i) for i in range(4)}
meshes=[o for o in bpy.data.objects if o.type in ['MESH','FONT'] and o.get('part_id') and o.get('material_id') not in ['ground','water','toxin','asphalt','marking','support'] and o.name not in exclude and not o.name.startswith(('demo ','bridge demo','road example'))]
# Use the authoring collection/root lineage rather than scene decorations.
def owned(o):
    p=o
    while p:
        if p==root:return True
        p=p.parent
    return False
meshes=[o for o in meshes if owned(o)]
CHANNELS=['DOOR_LEFT','TOOLS','CRANE','SERVICE_LID','BLADE']

def ancestors(o):
    p=o
    while p and p!=root:
        yield p.name;p=p.parent

def group(o):
    names=list(ancestors(o))
    for name in names:
        if name.startswith('WHEEL_'):return name
    if o.name.startswith(('steering rim','steering spoke')):return 'STEERING'
    if 'DOOR_LEFT' in names:return 'DOOR_LEFT'
    if 'BLADE_LIFT' in names:return 'BLADE'
    if 'SCREED_LIFT' in names or 'BELT_FEED' in names:return 'TOOLS'
    if any(name.startswith('CRANE_') or name.startswith('STABILIZER_') or name=='GRIPPER' for name in names):return 'CRANE'
    if 'SERVICE_LID' in names:return 'SERVICE_LID'
    if o.get('material_id')=='glass':return 'GLASS'
    return None

groups={c:[o for o in meshes if group(o)==c] for c in CHANNELS}
cells={};bones={};triangles=0;kinematics=[];object_bone={}
def cell(p):return cells.setdefault(tuple(p),dict(pos=list(p),base=[],boxes=[],groups={}))
def mc(v):return [float(v.x),float(v.z),float(v.y)]
swap=Matrix(((1,0,0,0),(0,0,1,0),(0,1,0,0),(0,0,0,1)))
for name in ['outward','faces','voxelize']:
    node=next(n for n in shared.body if isinstance(n,ast.FunctionDef) and n.name==name)
    exec(compile(ast.Module(body=[node],type_ignores=[]),'<audited H01 '+name+'>','exec'))

def collidable(o):
    return o.type=='MESH' and o.get('material_id') not in ['glass','white_lamp','amber_lamp','red_lamp','screen'] and not any(k in o.name.lower() for k in ['bolt','label','tread','tire','rim','lamp','beacon','handle','glass','grip','joystick','aggregate piece','steering','mirror','exhaust','decal']) and not any(a.startswith('WHEEL_') for a in ancestors(o))

scene.frame_set(1);graph=bpy.context.evaluated_depsgraph_get()
rests={o.name:o.evaluated_get(graph).matrix_world.copy() for o in meshes}
def set_pose(channel,amount):
    # Sample only relevant authored mechanisms; unrelated channels keep rest.
    scene.frame_set(1)
    if channel==0:bpy.data.objects['DOOR_LEFT'].rotation_euler.z=math.radians(102)*amount
    if channel==1:
        bpy.data.objects['SCREED_LIFT'].rotation_euler.x=math.radians(17)*amount
    if channel==2:
        scene.frame_set(round(1+90*amount))
    if channel==3:bpy.data.objects['SERVICE_LID'].rotation_euler.x=math.radians(-65)*amount
    if channel==4:bpy.data.objects['BLADE_LIFT'].rotation_euler.x=math.radians(-24)*amount
    bpy.context.view_layer.update()

for index,name in enumerate(CHANNELS):
    tracks={o.name:[] for o in groups[name]}
    for step in range(N+1):
        set_pose(index,step/N);graph=bpy.context.evaluated_depsgraph_get()
        for obj in groups[name]:
            delta=swap@obj.evaluated_get(graph).matrix_world@rests[obj.name].inverted_safe()@swap
            tracks[obj.name].append([round(delta[row][col],7) for col in range(4) for row in range(4)])
    batches={}
    for obj in groups[name]:
        lineage=list(ancestors(obj));spin='ROLLER' if 'ROLLER' in lineage else 'AUGER' if 'DISTRIBUTION_AUGER' in lineage else 'BELT' if 'BELT_FEED' in lineage else ''
        track=tracks[obj.name];key=(spin,tuple(round(v,5) for sample in track for v in sample))
        if key not in batches:
            bone='KIN_'+str(len(kinematics));batches[key]=bone
            kinematics.append(dict(name=bone,channel=index,matrices=track,spin=spin,pivot=[0,.4,4.95] if spin=='ROLLER' else [0,.53,4.05]))
        object_bone[obj.name]=batches[key]

scene.frame_set(1);bpy.context.view_layer.update();graph=bpy.context.evaluated_depsgraph_get()
materials=sorted({o.get('material_id') for o in meshes});MAP={name:i for i,name in enumerate(materials)}
for obj in meshes:
    ev=obj.evaluated_get(graph);me=ev.to_mesh();me.calc_loop_triangles()
    verts=[mc(ev.matrix_world@v.co) for v in me.vertices]
    g=object_bone.get(obj.name,group(obj));mat=obj['material_id']
    positive=outward(me)==(ev.matrix_world.to_3x3().determinant()>=0)
    for t in me.loop_triangles:
        poly=[verts[i] for i in (reversed(t.vertices) if positive else t.vertices)]
        for doubled in split([[v*2 for v in p] for p in poly]):
            tile=[math.floor(sum(p[i] for p in doubled)/len(doubled)+1e-8) for i in range(3)]
            piece=[[v/2 for v in p] for p in doubled]
            if g:bones.setdefault(g,[]).extend(faces(piece,mat,[0,0,0],tile))
            else:
                origin=[math.floor(sum(p[i] for p in piece)/len(piece)+1e-8) for i in range(3)]
                cell(origin)['base'].extend(faces(piece,mat,origin,tile))
    ev.to_mesh_clear()
print('RD01_RENDER',len(meshes),triangles,len(bones),flush=True)

direction=Vector((1,.0271,.0137)).normalized()
def encoded(values):
    out=defaultdict(set)
    for v in values:out[tuple(n//R for n in v)].add(tuple(n%R for n in v))
    return {p:merge(v) for p,v in out.items()}
static=[o for o in meshes if group(o) is None]
values=voxelize(static)
for origin,boxes in encoded(values).items():cell(origin)['boxes']=boxes
spec=[]
for index,name in enumerate(CHANNELS):
    poses=[];sweep=set()
    for step in range(N+1):
        set_pose(index,step/N);values=voxelize(groups[name]);poses.append(encoded(values));sweep|=values
    for j in range(N):poses.append({p:poses[j].get(p,[])+poses[j+1].get(p,[]) for p in poses[j].keys()|poses[j+1].keys()})
    positions=set().union(*(set(p) for p in poses));lo=[min(p[i] for p in sweep)/R for i in range(3)];hi=[(max(p[i] for p in sweep)+1)/R for i in range(3)]
    spec.append(dict(name=name,index=index,pose_count=N+1,sweep_count=N,swept_min=lo,swept_max=hi))
    for origin in positions:cell(origin)['groups'][index]=[p.get(origin,[]) for p in poses]
    print('RD01_COLLISION',name,len(sweep),flush=True)

scene.frame_set(1);bpy.context.view_layer.update()
mounts=[]
for ai,z in enumerate([-2.60,.55,2.75]):
    for side in [-1,1]:
        name=f'WHEEL_{ai}_{side}';hub=[side*1.56,.79,z];pos=[math.floor(hub[0]),1,math.floor(z)]
        cell(pos);mounts.append(dict(slot=len(mounts),bone=name,pos=pos,hub=hub,axle=ai,side=side))
controller=[0,1,0];cell(controller)
ordered=[]
for i,(_,c) in enumerate(sorted(cells.items())):
    c['id']=i;c['groups']=[dict(index=k,states=v) for k,v in sorted(c['groups'].items())];ordered.append(c)
seats=[dict(id='driver',role='driver',position_m=[-.46,-1.92,2.385],facing='forward'),dict(id='companion',role='passenger',position_m=[.83,-1.65,2.18],facing='forward')]
displays=[dict(id='work',x=-.07,y=2.800,z=-2.786,width=.66,height=.30),dict(id='telemetry',x=-1.18,y=3.03,z=-2.786,width=.28,height=.46)]
result=dict(revision='RD01-A04-MC1',runtime_revision='rd01-v1',steps=N,geometry_sha256=sha(ROOT/'source/parameters.json'),assembly_sha256=before,cells=ordered,bones=[dict(name=k,quads=v) for k,v in bones.items()],collision_groups=spec,groups=spec,kinematics=kinematics,monitors=displays,steering_pivot=[-.57,2.66,-2.56],steering_axis=[0,.75,.65],mounts=mounts,seats=seats,controller=controller,material_tiles=MAP,render_triangles=triangles,source_objects=len(meshes),game_additions=['portrait telemetry screen .34 x .54 m; fixed dashboard mounting foot'])
(OUT/'rd01_vehicle.json').write_text(json.dumps(result,separators=(',',':'))+'\n',encoding='utf-8')
tex=OUT/'textures';tex.mkdir(exist_ok=True)
import shutil
for name in materials:
    p=ROOT/'exports/textures'/(name+'.png')
    if not p.exists():
        images=[n.image for n in bpy.data.materials[name].node_tree.nodes if n.type=='TEX_IMAGE' and n.image]
        assert images,name
        image=images[0];image.filepath_raw=str(tex/(name+'.png'));image.file_format='PNG';image.save()
    else:shutil.copyfile(p,tex/(name+'.png'))
assert sha(source)==before
print('RD01_EXPORT',json.dumps(dict(cells=len(cells),bones=len(bones),triangles=triangles,assembly_sha256=before)),flush=True)
