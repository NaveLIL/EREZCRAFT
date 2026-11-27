"""Read only the stopped disposable world to count saved drink item entities."""
from pathlib import Path
import subprocess,json,argparse,re
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='functional6');p.add_argument('--output',default='saved-entity-inspection.json');a=p.parse_args();assert re.fullmatch('functional[0-9]+',a.run) and Path(a.output).name==a.output and a.output.endswith('.json')
code=r'''
from pathlib import Path
import subprocess,json,struct,zlib,gzip,io
data=Path('/opt/minecraft/erezcraft/staging/create-expansion-20261102-functional6/data')
assert data.resolve().is_relative_to(Path('/opt/minecraft/erezcraft/staging').resolve()) and (data/'.owned-create-expansion').is_file()
assert subprocess.check_output(['docker','inspect','--format','{{.State.Status}}','erezcraft-create-expansion-20261102-functional6'],text=True).strip()=='exited'
def decode(raw):
 s=io.BytesIO(raw)
 def r(fmt):return struct.unpack('>'+fmt,s.read(struct.calcsize('>'+fmt)))[0]
 def string():return s.read(r('H')).decode('utf8')
 def tag(t):
  if t in [1,2,3,4,5,6]:return r({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
  if t==7:return list(s.read(r('i')))
  if t==8:return string()
  if t==9:
   k=r('B');n=r('i');return [tag(k) for _ in range(n)]
  if t==10:
   out={}
   while True:
    k=r('B')
    if k==0:return out
    name=string();out[name]=tag(k)
  if t in [11,12]:return [r('i' if t==11 else 'q') for _ in range(r('i'))]
  raise ValueError(t)
 t=r('B');string();return tag(t)
rows=[];files=0
for path in (data/'expansion-owned/entities').glob('*.mca'):
 raw=path.read_bytes();files+=1
 for i in range(1024):
  loc=int.from_bytes(raw[i*4:i*4+4],'big');offset=(loc>>8)*4096
  if offset==0:continue
  size=int.from_bytes(raw[offset:offset+4],'big');kind=raw[offset+4];body=raw[offset+5:offset+4+size]
  nbt=decode(zlib.decompress(body) if kind==2 else gzip.decompress(body) if kind==1 else body)
  for e in nbt.get('Entities',[]):
   if e.get('id')=='minecraft:item':rows.append(dict(file=path.name,pos=e.get('Pos'),item=e.get('Item')))
print(json.dumps(dict(files=files,items=rows,beer_count=sum(r['item'].get('count',0) for r in rows if r['item'].get('id')=='brewery:beer_barley'))))
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code.replace('functional6',a.run),encoding='utf8',capture_output=True,timeout=55);assert r.returncode==0,r.stderr
d=json.loads(r.stdout);(S/a.output).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
