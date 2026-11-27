"""Selective industrial patch of the exact published alpha43 artifact."""
from pathlib import Path
import hashlib,io,json,re,subprocess,zipfile
from collections import Counter
from BuildResources import specs,main as resources
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-bootstrap-r1';STAGE.mkdir(exist_ok=True)
resources();sha=lambda b:hashlib.sha256(b).hexdigest()
base=ROOT/'.verification/vehicle-contacts-r1/interstice-0.7.0-preview.149-vehicle-contacts-1fa3ac98f4.jar'
assert sha(base.read_bytes())=='1fa3ac98f42845e0ad36077c93fc879cf48bfd65b1bc532a7255498832133d5a'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
def inputs(d):
 if d['type']=='interstice:retort':return Counter({json.dumps(x['ingredient'],sort_keys=True):x['count'] for x in d['inputs']})
 if 'pattern' in d:return Counter(json.dumps(d['key'][c],sort_keys=True) for row in d['pattern'] for c in row if c!=' ')
 return Counter(json.dumps(x,sort_keys=True) for x in d['ingredients'])
checks=[]
for operation,name,ingredients,out,ticks,heat,analogue in specs:
 data=json.loads((ROOT/f'src/main/resources/data/interstice/recipe/industrial/{name}.json').read_text())
 if analogue:
  original=json.loads(old[f'data/interstice/recipe/{analogue}.json']);assert inputs(original)==inputs(data),(name,inputs(original),inputs(data))
  expected=original['outputs'][0] if 'outputs' in original else original['result'];assert out==expected,(name,out,expected)
 else:
  inverse=json.loads(old['data/interstice/recipe/vitriolite_from_shards.json']);assert sum(inputs(inverse).values())==4 and out['count']==4
 assert all(x['id']!=i.get('item') for x in data['results'] for i in ingredients),'Direct self reproduction'
 checks.append(dict(recipe=name,same_cost_as_existing=True,output_count=out['count']))
args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text('utf8');cp=str(base)+';'+str(ROOT/'build/classes/java/main')+';'+re.search(r'-cp "([^"]+)"',args).group(1)
classes=STAGE/'classes';classes.mkdir(exist_ok=True);argfile=STAGE/'javac.args'
argfile.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(ROOT/'src/main/java/pro/erez/interstice/gear/FieldJournal.java').as_posix()+'"\n',encoding='utf8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(argfile)],check=True)
new=dict(old);n='pro/erez/interstice/gear/FieldJournal.class';new[n]=(classes/n).read_bytes()
for lang in ['ru_ru','en_us']:
 n=f'assets/interstice/lang/{lang}.json';data=json.loads(old[n]);source=json.loads((ROOT/'src/main/resources'/n).read_text(encoding='utf8'))
 extra={k:v for k,v in source.items() if k.startswith('journal.interstice.industrial_') or k.startswith('advancements.interstice.industrial_')};assert len(extra)==10;data.update(extra)
 new[n]=(json.dumps(data,ensure_ascii=False,indent=2)+'\n').encode()
for folder in ['recipe/industrial','advancement/trials']:
 for p in (ROOT/'src/main/resources/data/interstice'/folder).glob('*.json'):
  if folder.endswith('trials') and not p.stem.startswith('industrial_'):continue
  n=p.relative_to(ROOT/'src/main/resources').as_posix();assert n not in old,n;new[n]=p.read_bytes()
version='0.7.0-preview.150-industrial-bootstrap'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.149-vehicle-contacts',version.encode())
changed=[n for n in old if new[n]!=old[n]];assert set(changed)<={'pro/erez/interstice/gear/FieldJournal.class','assets/interstice/lang/ru_ru.json','assets/interstice/lang/en_us.json','META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'},changed
assert all(new[n]==b for n,b in old.items() if n.startswith('data/')), 'Existing recipes or world data changed'
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
proof=dict(version=version,jar=str(jar),sha256=digest,base_sha256=sha(base.read_bytes()),changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),material_balance=checks,production_changed=False)
(STAGE/'candidate.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps(proof))
