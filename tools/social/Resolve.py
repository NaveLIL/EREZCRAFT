"""Resolve official NeoForge social addons without updating existing pack mods."""
from pathlib import Path
import hashlib,json,urllib.parse,urllib.request,zipfile,tomllib

ROOT=Path(__file__).resolve().parents[2]
S=ROOT/'.verification/social-economy-r1';S.mkdir(exist_ok=True)
CACHE=S/'downloads';CACHE.mkdir(exist_ok=True)
BASE=ROOT/'.verification/create-expansion-release/client'
HEADERS={'User-Agent':'EREZCRAFT/social-economy-integration (private compatibility test)'}
def get(p):
 return json.load(urllib.request.urlopen(urllib.request.Request('https://api.modrinth.com/v2/'+p,headers=HEADERS),timeout=35))
def metadata(p):
 with zipfile.ZipFile(p) as z:
  for n in ['META-INF/neoforge.mods.toml','META-INF/mods.toml']:
   if n in z.namelist():return tomllib.loads(z.read(n).decode('utf8'))
 return {}
base_ids={m['modId'] for p in (BASE/'mods').glob('*.jar') for m in metadata(p).get('mods',[])}
pins={'couples-mod':'o6nyqdS5','emotecraft':'fu6N0NgM','exposure':'iBvaR6AK','lightmans-currency':'XMHRtEIk','open-parties-and-claims':'yWmXD7GW'}
queue=list(pins.items());rows=[];seen=set()
while queue:
 slug,pin=queue.pop(0);project=get('project/'+slug)
 if project['id'] in seen:continue
 v=get('version/'+pin) if pin else get('project/'+project['id']+'/version?'+urllib.parse.urlencode({'loaders':json.dumps(['neoforge']),'game_versions':json.dumps(['1.21.1'])}))[0]
 assert v['project_id']==project['id'] and 'neoforge' in v['loaders'] and '1.21.1' in v['game_versions']
 f=next(f for f in v['files'] if f['primary']);assert urllib.parse.urlparse(f['url']).hostname=='cdn.modrinth.com'
 p=CACHE/f['filename'];assert p.parent==CACHE
 if not p.exists():p.write_bytes(urllib.request.urlopen(urllib.request.Request(f['url'],headers=HEADERS),timeout=60).read())
 b=p.read_bytes();assert len(b)==f['size'] and hashlib.sha512(b).hexdigest()==f['hashes']['sha512']
 meta=metadata(p);ids={m['modId'] for m in meta.get('mods',[])};assert ids
 if ids & base_ids:
  assert ids<=base_ids,('Partial base dependency overlap',ids)
  seen.add(project['id']);print(json.dumps({'already_in_base':sorted(ids),'not_added':project['slug']}),flush=True);continue
 row=dict(project=project['slug'],project_id=project['id'],version_id=v['id'],version=v['version_number'],channel=v['version_type'],filename=p.name,installed_filename=p.name.replace('+','-'),bytes=len(b),download_url=f['url'],sha512=f['hashes']['sha512'],sha256=hashlib.sha256(b).hexdigest(),mod_ids=sorted(ids),dependencies=meta.get('dependencies',{}),project_dependencies=v['dependencies'],license=project['license'],source=project.get('source_url'))
 rows.append(row);seen.add(project['id']);(S/(project['slug']+'-metadata.json')).write_text(json.dumps(meta,indent=2)+'\n',encoding='utf8')
 print(json.dumps({'project':row['project'],'version':row['version'],'ids':row['mod_ids'],'bytes':len(b)}),flush=True)
 for d in v['dependencies']:
  if d['dependency_type']=='required' and d.get('project_id') not in seen:
   assert d.get('project_id'),d
   queue.append((d['project_id'],d.get('version_id')))
assert len({r['installed_filename'].lower() for r in rows})==len(rows)
info=dict(schema=1,status='local candidate; runtime verification pending',base_sequence=45,base_client_jars=89,base_server_jars=77,minecraft='1.21.1',neoforge='21.1.252',mods=rows,production_changed=False)
(S/'candidate.json').write_text(json.dumps(info,indent=2)+'\n',encoding='utf8')
print(json.dumps({'pinned_new_jars':len(rows),'production_changed':False}))
