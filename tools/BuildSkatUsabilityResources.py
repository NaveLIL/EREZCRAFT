"""Append SK05 outfit and access controls to the exact public SK04 geometry.
Original cell IDs, cargo anchors, textures and all unrelated models are retained.
"""
from pathlib import Path
import hashlib,itertools,json,math,zipfile,copy

ROOT=Path(__file__).resolve().parents[1]
BASE=ROOT/'.verification/vehicle-render-final/interstice-0.7.0-preview.135-vehicle-render.jar'
assert hashlib.sha256(BASE.read_bytes()).hexdigest()=='2d5ea5554bcfb89e4a7442233614b46aac9d74e0c2fd3e5d9c1e6629798cf729'
OUT=ROOT/'src/main/resources'
with zipfile.ZipFile(BASE) as jar:base={n:jar.read(n) for n in jar.namelist()}
data=json.loads(base['data/interstice/skat/sk03.json']);old=copy.deepcopy(data)
cells={tuple(c['pos']):c for c in data['cells']};models={};changed=set();access=[];labels=[]
textures=json.loads(base['assets/interstice/models/block/skat/c0.json'])['textures']

def model(c):
    i=c['id']
    if i not in models:
        name=f'assets/interstice/models/block/skat/c{i}.json'
        models[i]=json.loads(base[name]) if i<len(old['cells']) and name in base else dict(loader='interstice:skat',textures=textures,quads=[])
    changed.add(i);return models[i]

def cell(pos):
    pos=tuple(pos)
    if pos not in cells:
        c=dict(pos=list(pos),boxes=[],role='part',cargo=-1,id=len(data['cells']))
        data['cells'].append(c);cells[pos]=c
    return cells[pos]

def face(c,points,material):
    o=c['pos'];model(c)['quads'].append(dict(material=material,vertices=[[round(p[i]-o[i],6) for i in range(3)] for p in points],uv=[[0,1],[1,1],[1,0],[0,0]]))

def box(a,b,material,anchor=None,collision=True):
    """Clip fixed controls into normal cells; an outfit has one air-cell anchor."""
    positions=[anchor] if anchor is not None else itertools.product(*(range(math.floor(a[i]+1e-6),math.ceil(b[i]-1e-6)) for i in range(3)))
    for pos in positions:
        lo=list(a) if anchor is not None else [max(a[i],pos[i]) for i in range(3)]
        hi=list(b) if anchor is not None else [min(b[i],pos[i]+1) for i in range(3)]
        if any(hi[i]-lo[i]<1e-6 for i in range(3)):continue
        c=cell(pos)
        if collision:c['boxes'].append([round(lo[i]-pos[i],6) for i in range(3)]+[round(hi[i]-pos[i],6) for i in range(3)])
        x,y,z=lo;X,Y,Z=hi
        for pts in [((x,y,z),(x,y,Z),(x,Y,Z),(x,Y,z)),((X,y,Z),(X,y,z),(X,Y,z),(X,Y,Z)),
                    ((x,y,Z),(x,y,z),(X,y,z),(X,y,Z)),((x,Y,z),(x,Y,Z),(X,Y,Z),(X,Y,z)),
                    ((X,y,z),(x,y,z),(x,Y,z),(X,Y,z)),((x,y,Z),(X,y,Z),(X,Y,Z),(x,Y,Z))]:face(c,pts,material)

def target(id,kind,bounds,label,**extra):
    entry=dict(id=id,kind=kind,bounds=bounds,label=label,**extra);access.append(entry);return entry

def plate(id,kind,center,width,height,label,back=False,**extra):
    x,y,z=center
    box([x-width/2,y-height/2,z-.025],[x+width/2,y+height/2,z+.025],'brass')
    box([x-width/2+.025,y-height/2+.025,z-.032],[x+width/2-.025,y+height/2-.025,z+.032],'teal')
    box([x-width/2+.035,y-.065,z-.05],[x-width/2+.13,y+.065,z+.05],'cyan')
    target(id,kind,[x-width/2-.08,y-height/2-.08,z-.18,x+width/2+.08,y+height/2+.08,z+.18],label,**extra)
    labels.append(dict(key=label,at=[x,y+.055,z+(-.052 if back else .052)],yaw=180 if back else 0,width=width-.14))

# The four previously decorative lids are now loading ports, not stair entrances.
for n,z in enumerate([-.4,2.65]):
    for side,x in enumerate([-1.2,2.2]):
        bay=n*2+side;target('cargo_'+str(bay),'cargo',[x-1.3,3.95,z-1.02,x+1.3,4.43,z+1.02],'cargo_port',bay=bay)
        # A clear teal/brass load plate on the existing hatch, kept outside the aisle.
        box([x-.40,4.202,z-.20],[x+.40,4.228,z+.20],'brass',collision=False)
        box([x-.37,4.229,z-.17],[x+.37,4.238,z+.17],'teal',collision=False)
        labels.append(dict(key='cargo_port',at=[x,4.241,z],yaw=0,pitch=-90,width=.7))

# Always reachable controls; opening a door does not hide its control.
plate('doors_out','doors',[1.8,5.1,-2.14],.50,.38,'cabin_doors')
plate('doors_in','doors',[1.8,5.1,-2.46],.50,.38,'cabin_doors',back=True)
plate('fuel','fuel',[2.78,4.88,-2.14],.90,.58,'fuel_intake')
# Coal fragments make the intake distinguishable without reading the label.
for dx,dy in [(-.19,-.12),(0,-.10),(.15,-.12)]:
    box([2.78+dx-.055,4.88+dy-.04,-2.085],[2.78+dx+.055,4.88+dy+.04,-2.04],'graphite')

# Main stair hatch: visible deck control plus a separate control in the hold.
box([-.99,4.06,9.48],[-.59,4.14,9.88],'brass')
box([-.96,4.14,9.51],[-.62,4.16,9.85],'cyan')
target('hold_deck','hatch',[-1.08,3.97,9.4,-.5,4.30,9.96],'hold_hatch')
labels.append(dict(key='hold_hatch',at=[-.79,4.165,9.67],pitch=-90,yaw=0,width=.34))
plate('hold_inside','hatch',[-.79,3.18,4.38],.40,.34,'hold_hatch')

# The pilot's existing dark control grip doubles as the horn switch.
target('bridge_horn','horn',[-.775,5.60,-5.11,-.525,5.74,-4.97],'horn')
labels.append(dict(key='horn',at=[-.65,5.69,-4.975],yaw=0,width=.20))

# Old inventories stay where they were. Expand only the deck crates' front access.
for c in data['cargo']:
    if c.get('deck'):
        c['half'][2]=.56
        x,y,z=c['center'];labels.append(dict(key='cargo_crate',at=[x,y+.08,8.005],yaw=180,width=.65))

utilities=[]
def outfit(kind,anchor):
    assert tuple(anchor) not in cells,'Workshop must start in a genuinely empty cell'
    c=cell(anchor);x,y,z=anchor
    # The authored hold floor is y=1.60; the air-cell anchor is y=2.
    # Negative local Y keeps the pedestal on the floor without replacing it.
    for dx,dz in [(.10,.12),(.78,.12),(.10,.76),(.78,.76)]:box([x+dx,1.60,z+dz],[x+dx+.12,2.30,z+dz+.12],'steel',anchor,False)
    box([x+.06,2.20,z+.05],[x+.94,2.38,z+.95],'graphite',anchor,False)
    box([x+.06,2.38,z+.05],[x+.94,2.46,z+.95],'brass',anchor,False)
    if kind=='workbench':
        box([x+.09,2.46,z+.08],[x+.91,2.52,z+.92],'wood',anchor,False)
        for v in [.36,.64]:
            box([x+v-.008,2.52,z+.11],[x+v+.008,2.53,z+.89],'brass',anchor,False)
            box([x+.11,2.52,z+v-.008],[x+.89,2.53,z+v+.008],'brass',anchor,False)
    elif kind=='grindstone':
        box([x+.15,2.43,z+.29],[x+.27,2.78,z+.69],'steel',anchor,False)
        box([x+.73,2.43,z+.29],[x+.85,2.78,z+.69],'steel',anchor,False)
        # Twelve-sided stationary grinding wheel, with a brass axle.
        for i in range(12):
            a=2*math.pi*i/12;b=2*math.pi*(i+1)/12
            pts=[[x+.30,2.75+math.sin(a)*.27,z+.49+math.cos(a)*.27],[x+.70,2.75+math.sin(a)*.27,z+.49+math.cos(a)*.27],
                 [x+.70,2.75+math.sin(b)*.27,z+.49+math.cos(b)*.27],[x+.30,2.75+math.sin(b)*.27,z+.49+math.cos(b)*.27]]
            face(c,pts,'ivory')
            for xx,reverse in [(x+.30,True),(x+.70,False)]:
                pts=[[xx,2.75,z+.49],[xx,2.75+math.sin(a)*.27,z+.49+math.cos(a)*.27],[xx,2.75+math.sin(b)*.27,z+.49+math.cos(b)*.27]]
                if reverse:pts.reverse()
                face(c,pts+[pts[-1]],'ivory')
        box([x+.10,2.71,z+.45],[x+.90,2.79,z+.53],'brass',anchor,False)
    else:
        box([x+.1,2.46,z+.09],[x+.9,2.54,z+.91],'steel',anchor,False)
        for i in range(12):
            a=2*math.pi*i/12;b=2*math.pi*(i+1)/12
            p=[x+.5+math.cos(a)*.25,2.52+math.sin(a)*.25];q=[x+.5+math.cos(b)*.25,2.52+math.sin(b)*.25]
            face(c,[[p[0],p[1],z+.46],[p[0],p[1],z+.54],[q[0],q[1],z+.54],[q[0],q[1],z+.46]],'steel')
            for zz,rev in [(z+.46,True),(z+.54,False)]:
                pts=[[x+.5,2.52,zz],[p[0],p[1],zz],[q[0],q[1],zz]]
                if rev:pts.reverse()
                face(c,pts+[pts[-1]],'ivory')
        for i in range(10):
            a=math.pi*i/9
            xx=x+.5+math.cos(a)*.28;yy=2.52+math.sin(a)*.28
            box([xx-.045,yy-.035,z+.45],[xx+.045,yy+.035,z+.55],'ivory',anchor,False)
    c['boxes']=[[.06,-.4,.05,.94,.55,.95]]
    if kind=='grindstone':c['boxes'].append([.15,.55,.22,.85,1.02,.76])
    if kind=='stonecutter':c['boxes'].append([.18,.55,.45,.82,.84,.55])
    entry=dict(kind=kind,cell=c['id'],anchor=anchor);utilities.append(entry)
    target('work_'+kind,kind,[x+.02,1.55,z+.01,x+.98,3.06,z+.99],kind,cell=c['id'])

outfit('workbench',[-1,2,-4]);outfit('stonecutter',[1,2,-4]);outfit('grindstone',[-1,2,-6])
data.update(revision='SK05',access=access,labels=labels,utilities=utilities,refit_cells=[c['id'] for c in data['cells'][len(old['cells']):]])
assert all(c['pos']==old['cells'][i]['pos'] and c['id']==old['cells'][i]['id'] for i,c in enumerate(data['cells'][:len(old['cells'])]))
assert [c['center'] for c in data['cargo']]==[c['center'] for c in old['cargo']]
def dump(path,value):
    path=OUT/path;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(value,separators=(',',':'),ensure_ascii=False)+'\n',encoding='utf-8')
for i,m in models.items():dump(Path(f'assets/interstice/models/block/skat/c{i}.json'),m)
variants={f"cell={c['id']}":{'model':f"interstice:block/skat/c{c['id']}"} for c in data['cells']}
for name in ['skat_part','skat_cargo','skat_helm','skat_seat','skat_opening','skat_boarding']:
    dump(Path('assets/interstice/blockstates')/(name+'.json'),dict(variants=variants))
dump(Path('data/interstice/skat/sk03.json'),data)
report=dict(revision='SK05',base_sha256=hashlib.sha256(BASE.read_bytes()).hexdigest(),legacy_cells=len(old['cells']),cells=len(data['cells']),changed_models=sorted(changed),cargo_inventories=len(data['cargo']),access_targets=len(access),utilities=utilities,original_texture_bytes_preserved=True)
dump(Path('assets/interstice/provenance/skat_usability.json'),report)
stage=ROOT/'.verification/skat-usability';stage.mkdir(exist_ok=True)
(stage/'resources.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
print(json.dumps(report))
