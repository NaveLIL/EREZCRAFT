"""Pin intact official NeoForge releases and their required project closure."""
from pathlib import Path
import hashlib,json,urllib.parse,urllib.request,zipfile,tomllib
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/create-expansion-r1';STAGE.mkdir(exist_ok=True);CACHE=STAGE/'downloads';CACHE.mkdir(exist_ok=True)
BASE=ROOT/'.verification/industrial-performance-release/client'
API='https://api.modrinth.com/v2/';headers={'User-Agent':'EREZCRAFT/create-expansion-compatibility (local private test)'}
def get(p):return json.load(urllib.request.urlopen(urllib.request.Request(API+p,headers=headers),timeout=35))
pins={'create-tfmg':'uDi14nbt','create-big-cannons':'bOiDu0LS','create-winery':'mbnef0lU','lets-do-brewery-farmcharm-compat':'ZhOX0GeI','rpl':'hZ6B2Z0x','lets-do-farm-charm':'2eW1JdC8','architectury-api':'1IiqEQGl'}
rows=[];projects={}
for slug,pin in pins.items():
 project=get('project/'+slug);v=get('version/'+pin);assert v['project_id']==project['id'] and 'neoforge' in v['loaders'] and '1.21.1' in v['game_versions']
 f=next(f for f in v['files'] if f['primary']);assert urllib.parse.urlparse(f['url']).hostname=='cdn.modrinth.com'
 p=CACHE/f['filename']
 if not p.exists():p.write_bytes(urllib.request.urlopen(urllib.request.Request(f['url'],headers=headers),timeout=60).read())
 b=p.read_bytes();assert len(b)==f['size'] and hashlib.sha512(b).hexdigest()==f['hashes']['sha512']
 with zipfile.ZipFile(p) as z:
  n=next(n for n in ['META-INF/neoforge.mods.toml','META-INF/mods.toml'] if n in z.namelist());meta=tomllib.loads(z.read(n).decode());(STAGE/(slug+'-metadata.json')).write_text(json.dumps(meta,indent=2)+'\n')
 row=dict(project=slug,project_id=project['id'],version_id=pin,version=v['version_number'],channel=v['version_type'],filename=p.name,bytes=len(b),download_url=f['url'],sha512=f['hashes']['sha512'],sha256=hashlib.sha256(b).hexdigest(),mod_ids=[m['modId'] for m in meta['mods']],dependencies=meta.get('dependencies',{}),project_dependencies=v['dependencies'],license=project['license'],source=project.get('source_url'))
 rows.append(row);projects[project['id']]=row
 print(json.dumps(dict(project=slug,version=row['version'],mods=row['mod_ids'],bytes=row['bytes'])),flush=True)
for r in rows:
 for d in r['project_dependencies']:
  if d['dependency_type']=='required':assert d['project_id'] in projects or d['project_id']=='LNytGWDc',(r['project'],d)
core=next((BASE/'mods').glob('interstice-*.jar'))
info=dict(schema=1,status='candidate; runtime validation pending',minecraft='1.21.1',neoforge='21.1.252',base_sequence=44,base_client_jars=81,candidate_client_jars=81+len(rows),core=dict(version='0.7.0-preview.154-industrial-performance',jar=str(core),sha256=hashlib.sha256(core.read_bytes()).hexdigest()),mods=rows,production_changed=False)
assert info['core']['sha256']=='381453727046c8af86d4dcc2eb14156ff05143376012c8d378408ed23d9dc6de'
(STAGE/'candidate.json').write_text(json.dumps(info,indent=2)+'\n');print('PINNED',len(rows),'NEW_JARS')
