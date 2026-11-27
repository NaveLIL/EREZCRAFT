"""Read-only inspection of blocks saved by the completed owned native scenario."""
from pathlib import Path
import argparse,gzip,io,json,math,struct,zlib
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('profile');a=p.parse_args()
assert a.profile.startswith('rd01-native-')
profile=ROOT/'.verification'/a.profile
native=json.loads((profile/'rd01-validation.json').read_text(encoding='utf-8'))
if native.get('cold'):
    assert native['passed'];native=json.loads((profile/'rd01-warm-validation.json').read_text(encoding='utf-8'))
v6=native.get('dimension')=='interstice:islands_v6'
assert native['passed'] and (native.get('supported_bridge_completed') or native.get('v6_bridge_finished')==32)
region=profile/('saves/rd01-owned-v6/dimensions/interstice/islands_v6/region' if v6 else 'saves/rd01-owned/region')

def nbt(raw):
    f=io.BytesIO(raw)
    def number(fmt):return struct.unpack('>'+fmt,f.read(struct.calcsize(fmt)))[0]
    def string():return f.read(number('H')).decode('utf-8',errors='replace')
    def value(tag):
        if tag in [1,2,3,4,5,6]:return number({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[tag])
        if tag==7:return f.read(number('i'))
        if tag==8:return string()
        if tag==9:
            kind=number('B');return [value(kind) for _ in range(number('i'))]
        if tag==10:
            result={}
            while (kind:=number('B'))!=0:
                name=string();result[name]=value(kind)
            return result
        if tag in [11,12]:return [number('i' if tag==11 else 'q') for _ in range(number('i'))]
        raise ValueError('NBT tag '+str(tag))
    kind=number('B');assert kind==10;string();return value(kind)

files={};chunks={}
def chunk(cx,cz):
    if (cx,cz) in chunks:return chunks[cx,cz]
    path=region/f'r.{cx//32}.{cz//32}.mca'
    if path not in files:files[path]=path.read_bytes()
    raw=files[path];slot=(cx%32+cz%32*32)*4;location=int.from_bytes(raw[slot:slot+4],'big');offset=(location>>8)*4096
    assert offset>=8192 and offset+5<=len(raw)
    size=int.from_bytes(raw[offset:offset+4],'big');mode=raw[offset+4];assert mode in [1,2,3]
    payload=raw[offset+5:offset+4+size]
    data=nbt(gzip.decompress(payload) if mode==1 else zlib.decompress(payload) if mode==2 else payload)
    assert (data['xPos'],data['zPos'])==(cx,cz)
    sections={s['Y']:s['block_states'] for s in data['sections'] if 'block_states' in s}
    chunks[cx,cz]=sections;return sections

def block(x,y,z):
    state=chunk(x//16,z//16).get(y//16)
    if state is None:return 'minecraft:air'
    palette=state['palette']
    if len(palette)==1:return palette[0]['Name']
    bits=max(4,(len(palette)-1).bit_length());per_long=64//bits;index=(y%16*16+z%16)*16+x%16
    code=(state['data'][index//per_long]>>(index%per_long*bits))&((1<<bits)-1)
    return palette[code]['Name']

centre=512 if v6 else 0;sea=native.get('lower_sea_top',100)
supports={(x,y,z) for x in range(centre-3,centre+4) for z in range(-150,10) for y in range(sea-25,sea+5) if block(x,y,z)=='interstice:road_bridge_support'}
assert supports,'No saved bridge supports'
beam_y=max(y for x,y,z in supports);rows=sorted({z for x,y,z in supports});xs=sorted({x for x,y,z in supports})
assert len(xs)==5 and rows==list(range(min(rows),max(rows)+1))
assert all((x,beam_y,z) in supports for x in xs for z in rows),'Missing transverse beam cell'
columns={}
for x,y,z in supports:
    if y<beam_y:columns.setdefault((x,z),[]).append(y)
assert columns and all(x in [min(xs),max(xs)] for x,z in columns),'Pier in driving lane'
for (x,z),ys in columns.items():
    assert sorted(ys)==list(range(min(ys),beam_y)),'Disconnected pier'
    assert block(x,min(ys)-1,z)=='minecraft:dirt','Pier does not reach the prepared bed'
    assert block(x,beam_y+1,z)=='interstice:asphalt_road','Beam has no finished deck'
assert len(rows) in [13,20]
liquid='interstice:heavy_toxin' if v6 else 'minecraft:water'
result=dict(profile=a.profile,read_only=True,world='owned native V6 fixture' if v6 else 'owned native fixture',bridge_length_m=len(rows),beam_cells=len(xs)*len(rows),pier_columns=len(columns),pier_cells=sum(map(len,columns.values())),all_piers_reach_bed=True,all_beam_rows_complete=True,liquid=liquid,liquid_cells_below_deck=sum(block(x,beam_y-1,z)==liquid for x in xs for z in rows),passed=True)
assert result['liquid_cells_below_deck']>0
if native.get('earthwork_fixture'):
    assert all(block(x,98,z)=='interstice:road_fill' and block(x,97,z)=='minecraft:dirt' for x in range(-2,3) for z in range(-20,-16))
    assert all(block(x,y,z)=='minecraft:air' for x in range(-2,3) for z in range(-13,-8) for y in range(100,103))
    result.update(trench_fill_cells=20,cut_ridge_clear=True)
(profile/'rd01-saved-bridge-check.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result))
