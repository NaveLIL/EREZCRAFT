"""Read-only hashes and saved ore palettes from the owned server fixture."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='runtime12');a=p.parse_args();assert a.run.isalnum()
code="from pathlib import Path\nimport json,subprocess,hashlib,struct,zlib,gzip,collections\ndata=Path("+repr('/opt/minecraft/erezcraft/staging/ntm-20261105-'+a.run+'/data')+")\n"
code+='''
assert (data/'.owned-ntm-probe').is_file()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
before=json.loads((data/'production-mod-hashes.json').read_text())
after={p.name:sha(p) for p in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar')}
assert before==after
class NBT:
 def __init__(self,b):self.b=b;self.i=0
 def take(self,n):v=self.b[self.i:self.i+n];assert len(v)==n;self.i+=n;return v
 def num(self,f):return struct.unpack('>'+f,self.take(struct.calcsize('>'+f)))[0]
 def string(self):return self.take(self.num('H')).decode('utf-8',errors='replace')
 def value(self,t):
  if t in (1,2,3,4,5,6):return self.num({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
  if t==8:return self.string()
  if t==9:
   kind=self.num('B');n=self.num('i');return [self.value(kind) for _ in range(n)]
  if t==10:
   out={}
   while True:
    kind=self.num('B')
    if kind==0:return out
    name=self.string();out[name]=self.value(kind)
  if t==12:return [self.num('q') for _ in range(self.num('i'))]
  if t in (7,11):self.take(self.num('i')*{7:1,11:4}[t]);return None
  raise ValueError(t)
def names(v):
 if isinstance(v,dict):
  n=v.get('Name')
  if isinstance(n,str) and n.startswith(('hbm:ore_','hbm:deepslate_ore_')):yield n
  for x in v.values():yield from names(x)
 elif isinstance(v,list):
  for x in v:yield from names(x)
ores=collections.Counter();chunks=0;machine_cells={}
for f in (data/'ntm-owned/region').glob('*.mca'):
 b=f.read_bytes()
 for i in range(1024):
  off=int.from_bytes(b[i*4:i*4+3],'big')*4096
  if not off:continue
  size=int.from_bytes(b[off:off+4],'big');kind=b[off+4];raw=b[off+5:off+4+size]
  if kind==2:raw=zlib.decompress(raw)
  elif kind==1:raw=gzip.decompress(raw)
  elif kind!=3:continue
  n=NBT(raw);tag=n.num('B');n.string();root=n.value(tag);chunks+=1;ores.update(set(names(root)))
  if root.get('xPos') in (0,-1) and root.get('zPos')==0:
   section=next(s for s in root['sections'] if s['Y']==6);states=section['block_states'];palette=states['palette'];bits=max(4,(len(palette)-1).bit_length());perlong=64//bits
   for x in [v for v in [0,-10] if v>>4==root.get('xPos')]:
    index=(14<<8)|(x&15);entry=0 if len(palette)==1 else ((states['data'][index//perlong]&((1<<64)-1))>>((index%perlong)*bits))&((1<<bits)-1)
    machine_cells[str(x)+',110,0']={'block':palette[entry]['Name'],'block_entity':next((v.get('id') for v in root.get('block_entities',[]) if v.get('x')==x and v.get('y')==110 and v.get('z')==0),None)}
assert ores,'Natural HBM ore palettes in saved ordinary world'
runtime_config={}
for line in (data/'config/hbm-runtime.toml').read_text().splitlines():
 key,separator,value=line.partition('=')
 if separator and key.strip() in ['mk5_algorithm','mk5_millis_per_tick','chunks_in_flight','max_threads']:
  runtime_config[key.strip()]=int(value.partition('#')[0].strip())
assert runtime_config=={'mk5_algorithm':2,'mk5_millis_per_tick':8,'chunks_in_flight':8,'max_threads':1},runtime_config
proof={'production_jars_unchanged':len(after),'compat_sha256':sha(data/'mods/erez-ntm-compat-0.1.0-candidate.jar'),'ntm_sha256':sha(next((data/'mods').glob('ntm-decentralized-*.jar'))),'saved_overworld_chunks':chunks,'natural_ntm_ore_palettes':dict(ores),'machine_cells':machine_cells,'persisted_explosion_config':runtime_config,'main_health':subprocess.check_output(['docker','inspect','--format','{{.State.Health.Status}}','erezcraft-minecraft-1'],text=True).strip()}
print(json.dumps(proof))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,encoding='utf-8',capture_output=True,timeout=80)
assert r.returncode==0,r.stderr[-2500:]
proof=json.loads(r.stdout);(OUT/(a.run+'-host.json')).write_text(json.dumps(proof,indent=2)+'\n')
print(json.dumps(proof))
