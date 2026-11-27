"""Install only the H01 exported assets into source resources, never a profile."""
from pathlib import Path
import json,hashlib,shutil,sys
REPO=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(REPO/'tools/renderbench'))
from OptimizeMeshes import optimize
ROOT=Path('D:/repos/Blender/creations/34_hummer_h1')
src=ROOT/'exports/minecraft-r1/hummer_vehicle.json';d=json.loads(src.read_text())
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert d['assembly_sha256']==sha(ROOT/'assembly/EREZ_H01.blend')
RES=REPO/'src/main/resources';AS=RES/'assets/interstice';out=AS/'models/block/hummer_vehicle';out.mkdir(parents=True,exist_ok=True)
textures={m:'interstice:block/hummer/'+m for m in d['material_tiles']};textures['particle']=textures['paint']
dest=AS/'textures/block/hummer';dest.mkdir(parents=True,exist_ok=True)
for name in d['material_tiles']:shutil.copyfile(ROOT/'exports/minecraft-r1/textures'/f'{name}.png',dest/f'{name}.png')
def write(p,data):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(data,separators=(',',':'))+'\n')
def model(name,quads,lit=True):write(out/(name+'.json'),dict(loader='interstice:hummer_vehicle',textures=textures,quads=quads,lit=lit))
def loc(name):return {'model':'interstice:block/hummer_vehicle/'+name}
lookup={tuple(c['pos']):c for c in d['cells']};variants={};cells=[]
for c in d['cells']:
    for lit in [False,True]:
        model(f'c{c["id"]}_{int(lit)}',c['base'],lit)
        for motion in [False,True]:variants[f'cell={c["id"]},lit={str(lit).lower()},motion={str(motion).lower()}']=loc(f'c{c["id"]}_{int(lit)}')
    cells.append({**{k:c[k] for k in ['id','pos','boxes','groups']},'light':12 if any(q['material']=='headlamp' for q in c['base']) else 0,'ramp_light':False})
write(AS/'blockstates/hummer_part.json',dict(variants=variants))
control=lookup[tuple(d['controller'])]
write(AS/'blockstates/hummer_controller.json',dict(variants={f'lit={str(lit).lower()},motion={str(motion).lower()}':loc(f'c{control["id"]}_{int(lit)}') for lit in [False,True] for motion in [False,True]}))
write(AS/'blockstates/hummer_wheel_mount.json',dict(variants={f'facing={f},slot={m["slot"]},motion={str(motion).lower()}':loc(f'c{lookup[tuple(m["pos"])]["id"]}_1') for m in d['mounts'] for f in ['north','south','east','west'] for motion in [False,True]}))
names=[]
for i,b in enumerate(d['bones']):
    quads=optimize(b['quads'])
    for lit in [False,True]:model(f'bone{i}_{int(lit)}',quads,lit)
    names.append(dict(name=b['name'],model='interstice:block/hummer_vehicle/bone'+str(i)))
server={k:v for k,v in d.items() if k not in ['bones','cells','material_tiles']};server['cells']=cells;server['bones']=names
write(RES/'data/interstice/hummer/vehicle.json',server)
def mass(c):return max(.005,sum((b[3]-b[0])*(b[4]-b[1])*(b[5]-b[2]) for b in c['boxes'])*1.2)
write(RES/'data/interstice/physics_block_properties/hummer_part.json',dict(selector='interstice:hummer_part',properties={'sable:mass':.005,'sable:volume':0},overrides={f'cell={c["id"]}':{'sable:mass':mass(c),'sable:volume':0} for c in cells}))
for name,value in [('controller',mass(control)+.5),('wheel_mount',.06)]:write(RES/f'data/interstice/physics_block_properties/hummer_{name}.json',dict(selector='interstice:hummer_'+name,properties={'sable:mass':value,'sable:volume':0}))
for name,icon in [('blueprint','paper'),('tire','black_dye')]:write(AS/f'models/item/hummer_{name}.json',dict(parent='minecraft:item/generated',textures={'layer0':'minecraft:item/'+icon}))
write(AS/'provenance/hummer_vehicle.json',dict(source_revision='H01-A10',assembly_sha256=d['assembly_sha256'],geometry_sha256=d['geometry_sha256'],export_sha256=sha(src),atlas_sha256=sha(ROOT/'materials/minecraft-r1/h01_material_atlas.png'),texture_origin='Original imagegen material sheet; power-of-two swatch bake in Blender. No wool or third-party vehicle pixels.',objects=d['source_objects'],render_triangles=d['render_triangles'],cells=len(cells),bones=len(names),native_accepted=False))
print(json.dumps(dict(cells=len(cells),bones=len(names),materials=len(d['material_tiles']))))
