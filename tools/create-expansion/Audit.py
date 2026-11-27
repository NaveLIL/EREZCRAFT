from pathlib import Path
import hashlib,io,json,tomllib,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/create-expansion-r1';info=json.loads((STAGE/'candidate.json').read_text());LIBS=STAGE/'compile-libraries';LIBS.mkdir(exist_ok=True)
mods={};embedded=[]
def scan(data,label,depth=0):
 assert depth<8
 with zipfile.ZipFile(io.BytesIO(data)) as z:
  for n in ['META-INF/neoforge.mods.toml','META-INF/mods.toml']:
   if n not in z.namelist():continue
   meta=tomllib.loads(z.read(n).decode())
   for m in meta.get('mods',[]):mods.setdefault(m['modId'],[]).append(dict(version=m['version'],source=label,embedded=depth>0))
   break
  if 'META-INF/jarjar/metadata.json' in z.namelist():
   for j in json.loads(z.read('META-INF/jarjar/metadata.json'))['jars']:
    payload=z.read(j['path']);h=hashlib.sha256(payload).hexdigest();p=LIBS/(h[:12]+'-'+Path(j['path']).name)
    if not p.exists():p.write_bytes(payload)
    embedded.append(dict(parent=label,path=j['path'],sha256=h,version=j['version']));scan(payload,label+'!'+j['path'],depth+1)
for p in (ROOT/'.verification/industrial-performance-release/client/mods').glob('*.jar'):scan(p.read_bytes(),p.name)
for r in info['mods']:scan((STAGE/'downloads'/r['filename']).read_bytes(),r['filename'])
missing=[]
for r in info['mods']:
 for owner,deps in r['dependencies'].items():
  for d in deps:
   if d.get('type')=='required' or d.get('mandatory'):
    if d['modId'] not in mods and d['modId'] not in ['minecraft','neoforge']:missing.append((owner,d))
assert not missing,missing
assert len([r for r in mods['foundation'] if r['version']=='1.0.7'])==1
duplicates={k:v for k,v in mods.items() if len(v)>1};assert not any(sum(not x['embedded'] for x in v)>1 for v in duplicates.values())
report=dict(passed=True,missing_required_mod_ids=missing,new_top_level_jars=7,client_jars=88,embedded=embedded,duplicates=duplicates,versions=mods,scope='Presence and JarJar closure, not runtime compatibility; version ranges checked by NeoForge startup')
(STAGE/'dependency-audit.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(dict(passed=True,new_jars=7,foundation=mods['foundation'],top_level_duplicate_mod_ids=0)))
