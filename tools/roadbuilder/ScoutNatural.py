"""Read-only diagnostics of NORMAL terrain in an owned native test world."""
from pathlib import Path
import argparse, collections, gzip, io, json, struct, zlib
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('profile');a=p.parse_args()
assert a.profile.startswith('rd01-native-')
region=ROOT/'.verification'/a.profile/'saves/rd01-owned-normal/region'
source=(ROOT/'tools/roadbuilder/InspectBuiltBridge.py').read_text(encoding='utf-8')
namespace=dict(io=io,struct=struct)
exec(source[source.index('def nbt('):source.index('files={};chunks={}')],namespace)
nbt=namespace['nbt'];data={};columns={};biomes=collections.Counter();names=collections.Counter()
for file in region.glob('*.mca'):
 raw=file.read_bytes()
 for slot in range(1024):
  offset=(int.from_bytes(raw[slot*4:slot*4+4],'big')>>8)*4096
  if offset==0:continue
  size=int.from_bytes(raw[offset:offset+4],'big');mode=raw[offset+4];payload=raw[offset+5:offset+4+size]
  tag=nbt(gzip.decompress(payload) if mode==1 else zlib.decompress(payload) if mode==2 else payload)
  if tag.get('Status')!='minecraft:full':continue
  data[tag['xPos'],tag['zPos']]=tag
  for section in tag['sections']:
   for biome in section.get('biomes',{}).get('palette',[]):biomes[biome]+=1

def block(tag,x,y,z):
 s=next((s['block_states'] for s in tag['sections'] if s['Y']==y//16 and 'block_states' in s),None)
 if s is None:return 'minecraft:air'
 pal=s['palette']
 if len(pal)==1:return pal[0]['Name']
 bits=max(4,(len(pal)-1).bit_length());per=64//bits;i=(y%16*16+z%16)*16+x%16
 return pal[(s['data'][i//per]>>(i%per*bits))&((1<<bits)-1)]['Name']

allowed={'minecraft:'+s for s in ['grass_block','dirt','coarse_dirt','sand','red_sand','stone','gravel']}
for (cx,cz),tag in data.items():
 hm=tag['Heightmaps']['WORLD_SURFACE']
 for z in range(16):
  for x in range(16):
   i=z*16+x;y=((hm[i//7]>>((i%7)*9))&511)-65
   for _ in range(48):
    name=block(tag,x,y,z)
    if name in allowed:columns[cx*16+x,cz*16+z]=y+1;names[name]+=1;break
    if name in ['minecraft:air','minecraft:cave_air','minecraft:short_grass','minecraft:tall_grass','minecraft:snow','minecraft:dead_bush'] or name.endswith(('_flower','_tulip','_leaves','_log')):y-=1;continue
    names[name]+=1;break
cache=ROOT/'.verification'/a.profile/'natural-columns.json.gz'
cache.write_bytes(gzip.compress(json.dumps([[x,z,h] for (x,z),h in columns.items()]).encode()))
result={'full_chunks':len(data),'biomes':biomes.most_common(12),'surface_blocks':names.most_common(16)}
best=[]
for x in range(-16,530,2):
 for z in range(-6,510,4):
  score=0;ranges=[]
  for lane in [-10,0,10]:
   heights=[columns.get((x+lane+a,z+5-r)) for r in range(-5,140) for a in range(-2,3)]
   valid=sum(h is not None for h in heights);score+=valid
   if valid==len(heights):ranges.append((min(heights),max(heights)))
  if len(best)<8 or score>best[-1][0]:best.append((score,x,z,ranges));best.sort(reverse=True);best=best[:8]
result['best_ground_columns']=best
(ROOT/'.verification'/a.profile/'rd01-natural-scout.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result))
