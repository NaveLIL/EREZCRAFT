"""Read saved NORMAL-world roads without starting or changing Minecraft."""
from pathlib import Path
import argparse,gzip,io,json,math,struct,zlib
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('profile');a=p.parse_args()
assert a.profile.startswith('rd01-native-')
profile=ROOT/'.verification'/a.profile
assert (profile/'.owned-rd01-fleet').is_file()
native=json.loads((profile/'rd01-validation.json').read_text(encoding='utf-8'))
if native.get('cold'):
    assert native['passed'];native=json.loads((profile/'rd01-warm-validation.json').read_text(encoding='utf-8'))
assert native['passed'] and native['dimension']=='minecraft:overworld'
region=profile/'saves/rd01-owned-normal/region'
# Reuse the already verified Anvil/NBT decoder, without running that script's scenario.
source=Path(__file__).with_name('InspectBuiltBridge.py').read_text(encoding='utf-8')
exec(source[source.index('def nbt('):source.index('centre=512')])
def state(x,y,z):
    s=chunk(x//16,z//16).get(y//16)
    if s is None:return {'Name':'minecraft:air'}
    palette=s['palette']
    if len(palette)==1:return palette[0]
    bits=max(4,(len(palette)-1).bit_length());per=64//bits;index=(y%16*16+z%16)*16+x%16
    return palette[(s['data'][index//per]>>(index%per*bits))&((1<<bits)-1)]
lanes=[]
for i,expected in enumerate(native['lanes']):
    x=native['natural_sites_xyz_min_max'][i][0];cells={}
    for xx in range(x-2,x+3):
        for z in range(-125,28):
            for y in range(63,92):
                s=state(xx,y,z)
                if s['Name']=='interstice:asphalt_road':cells[xx,y,z]=s
    assert len(cells)==expected['asphalt_blocks'],(i,len(cells),expected)
    rows=sorted({z for xx,y,z in cells},reverse=True)
    assert len(rows)==expected['finished_m'] and rows==list(range(max(rows),min(rows)-1,-1))
    previous=None;shoulders=0
    for z in rows:
        pairs=set()
        for xx in range(x-2,x+3):
            column={y:s for (cx,y,cz),s in cells.items() if cx==xx and cz==z};assert column
            for y,s in column.items():
                props=s['Properties'];assert props['facing']=='north'
                n0=y*16+int(props['base'])-2;n1=n0+int(props['rise'])-2;pairs.add((n0,n1))
            assert sorted(column)==list(range((min(n0,n1)-1)//16,(max(n0,n1)-1)//16+1))
        assert len(pairs)==1,(i,z,pairs)
        n0,n1=pairs.pop();assert abs(n1-n0)<=2
        if previous is not None:assert previous==n0,(i,z,previous,n0)
        previous=n1
        for xx in [x-3,x+3]:
            for y in range((min(n0,n1)-1)//16,(max(n0,n1)-1)//16+1):
                s=state(xx,y,z);assert s['Name'] in ['interstice:road_foundation','interstice:bridge_road_deck']
                props=s['Properties'];assert props['facing']=='north' and y*16+int(props['base'])-2==n0 and int(props['rise'])-2==n1-n0,(i,(xx,y,z),s,(n0,n1))
                shoulders+=1
    lanes.append(dict(lane=i,metres=len(rows),asphalt_cells=len(cells),profiled_shoulder_cells=shoulders,all_five_columns_complete=True,all_profile_joins_exact=True))
result=dict(passed=True,read_only=True,owner_world_used=False,profile=a.profile,lanes=lanes,files_read=len(files),chunks_decoded=len(chunks))
(profile/'rd01-saved-fleet-check.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8');print(json.dumps(result))
