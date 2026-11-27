"""Finite road shapes baked as ordinary terrain; original RD01 material PNGs."""
from pathlib import Path
import json,shutil,hashlib
ROOT=Path(__file__).resolve().parents[2];RES=ROOT/'src/main/resources';AS=RES/'assets/interstice'
SOURCE=Path('D:/repos/Blender/creations/33_road_builder/exports/textures')
def write(p,data):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf-8')
dest=AS/'textures/block/road';dest.mkdir(parents=True,exist_ok=True)
for name,source in [('asphalt','asphalt'),('aggregate','aggregate'),('steel','steel'),('marking','ivory')]:shutil.copyfile(SOURCE/(source+'.png'),dest/(name+'.png'))
def height(base,rise,u):return min(1,max(0,(base+rise*u)/16))
def coords(face,u,v,h):
    x=u if face=='east' else 1-u if face=='west' else v
    z=1-u if face=='north' else u if face=='south' else v
    return [round(x,7),round(h,7),round(z,7)]
def quad(v,material='body'):
    a=[v[1][i]-v[0][i] for i in range(3)];b=[v[2][i]-v[0][i] for i in range(3)]
    n=[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
    delta=[sum(p[i] for p in v)/4-centre[i] for i in range(3)]
    if (n[1] if material=='line' else sum(n[i]*delta[i] for i in range(3)))<0:v=list(reversed(v))
    return dict(material=material,vertices=v,uv=[[0,0],[0,1],[1,1],[1,0]])
all_faces={d:{'texture':'#all','cullface':d} for d in ['up','down','north','south','east','west']}
model_count=0
for name,texture in [('asphalt_road','asphalt'),('road_foundation','aggregate'),('bridge_road_deck','steel')]:
    variants={};models={}
    for base in range(-2,19):
        for rise in range(-2,3):
            breaks=sorted({0.,1.}|{(boundary-base)/rise for boundary in [0,16] if rise and 0<(boundary-base)/rise<1})
            for facing in ['north','south','east','west']:
                for mark in [False,True]:
                    quads=[]
                    for lo,hi in zip(breaks,breaks[1:]):
                        a,b=height(base,rise,lo),height(base,rise,hi)
                        if max(a,b)<=0:continue
                        centre=coords(facing,(lo+hi)/2,.5,(a+b)/4)
                        top=[coords(facing,lo,0,a),coords(facing,hi,0,b),coords(facing,hi,1,b),coords(facing,lo,1,a)]
                        # XZY-derived coordinates reverse winding on north/west.
                        if facing in ['south','west']:top.reverse()
                        quads.append(quad(top))
                        bottom=[coords(facing,lo,1,0),coords(facing,hi,1,0),coords(facing,hi,0,0),coords(facing,lo,0,0)]
                        if facing in ['south','west']:bottom.reverse()
                        quads.append(quad(bottom))
                        for v in [0,1]:
                            side=[coords(facing,lo,v,0),coords(facing,hi,v,0),coords(facing,hi,v,b),coords(facing,lo,v,a)]
                            if (facing in ['south','west'])^(v==0):side.reverse()
                            quads.append(quad(side))
                        for u,h in [(lo,a),(hi,b)]:
                            side=[coords(facing,u,0,0),coords(facing,u,1,0),coords(facing,u,1,h),coords(facing,u,0,h)]
                            if (facing in ['south','west'])^(u==hi):side.reverse()
                            quads.append(quad(side))
                        if mark and name=='asphalt_road':
                            line=[coords(facing,lo,.46,a+.0008),coords(facing,hi,.46,b+.0008),coords(facing,hi,.54,b+.0008),coords(facing,lo,.54,a+.0008)]
                            if facing in ['south','west']:line.reverse()
                            quads.append(quad(line,'line'))
                    full=min(base,base+rise)>=16
                    if full and not (mark and name=='asphalt_road'):
                        model=dict(parent='minecraft:block/cube_all',textures={'all':'interstice:block/road/'+texture})
                    else:model=dict(loader='interstice:rd01_vehicle',lit=False,textures={'body':'interstice:block/road/'+texture,'line':'interstice:block/road/marking','particle':'interstice:block/road/'+texture},quads=quads)
                    signature=json.dumps(model,sort_keys=True,separators=(',',':'))
                    if signature not in models:
                        model_id=f'interstice:block/road/{name}_{len(models)}';models[signature]=model_id
                        write(AS/'models/block/road'/f'{name}_{len(models)-1}.json',model);model_count+=1
                    variants[f'base={base+2},facing={facing},mark={str(mark).lower()},rise={rise+2}']={'model':models[signature]}
    write(AS/'blockstates'/f'{name}.json',{'variants':variants})
for name,texture in [('road_bridge_support','steel'),('road_fill','aggregate')]:
    write(AS/'models/block'/f'{name}.json',dict(parent='minecraft:block/cube_all',textures={'all':'interstice:block/road/'+texture}))
    write(AS/'blockstates'/f'{name}.json',{'variants':{'':{'model':'interstice:block/'+name}}})
for name,texture in [('road_mix','minecraft:block/gravel'),('road_bridge_module','minecraft:item/iron_ingot')]:write(AS/'models/item'/f'{name}.json',dict(parent='minecraft:item/generated',textures={'layer0':texture}))
for name,item in [('asphalt_road','interstice:road_mix'),('road_foundation','minecraft:gravel'),('bridge_road_deck','interstice:road_bridge_module'),('road_bridge_support','interstice:road_bridge_module'),('road_fill','minecraft:cobblestone')]:
    write(RES/'data/interstice/loot_table/blocks'/f'{name}.json',dict(type='minecraft:block',pools=[dict(rolls=1,entries=[{'type':'minecraft:item','name':item}],conditions=[{'condition':'minecraft:survives_explosion'}])]))
write(RES/'data/interstice/recipe/road_mix.json',dict(type='minecraft:crafting_shapeless',ingredients=[{'item':'minecraft:gravel'},{'item':'minecraft:sand'},{'item':'minecraft:clay_ball'},{'tag':'c:dyes/black'}],result={'id':'interstice:road_mix','count':8}))
write(RES/'data/interstice/recipe/road_bridge_module.json',dict(type='minecraft:crafting_shaped',pattern=['III','SBS','III'],key={'I':{'item':'minecraft:iron_ingot'},'S':{'item':'minecraft:stone_bricks'},'B':{'item':'minecraft:iron_bars'}},result={'id':'interstice:road_bridge_module','count':8}))
# Conservative excavation list: no ores, containers, logs, or building masonry.
cut=['minecraft:dirt','minecraft:grass_block','minecraft:coarse_dirt','minecraft:rooted_dirt','minecraft:podzol','minecraft:mycelium','minecraft:gravel','minecraft:sand','minecraft:red_sand','minecraft:clay','minecraft:snow','minecraft:snow_block','minecraft:mud','minecraft:muddy_mangrove_roots']
write(RES/'data/interstice/tags/block/road_cuttable.json',{'replace':False,'values':cut})
write(AS/'provenance/road_surfaces.json',dict(origin='Original RD01 PNG copied unchanged; cached chunk models and finite block states.',models=model_count,collision_steps=8,per_road_cell_tick=False,textures={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in dest.glob('*.png')},recipe_scope='Game composite road mixture; not a real asphalt production claim.'))
print(json.dumps({'road_models':model_count,'states_per_road_block':840}))
