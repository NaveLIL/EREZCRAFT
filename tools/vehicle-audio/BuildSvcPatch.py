"""Frozen core137 plus the vehicle controller and isolated radio service only."""
from pathlib import Path
import hashlib,io,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release';sha=lambda b:hashlib.sha256(b).hexdigest()
base=next((root/'.verification/vehicle-ui-release/client/mods').glob('interstice-*.jar'));assert sha(base.read_bytes())=='a9bd3f6b11eb0fbed7803d963d1754551775e24a9d543b5e258d438e4dba7771'
version='0.7.0-preview.140-vehicle-radio'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'}
classes=root/'build/classes/java/main';prefixes=('EitanController','VehicleRadio','RadioBuffer')
for f in (classes/'pro/erez/interstice/vehicle').glob('*.class'):
 if f.stem.startswith(prefixes):n=f.relative_to(classes).as_posix();new[n]=f.read_bytes();allowed.add(n)
for lang in ('en_us','ru_ru'):
 n=f'assets/interstice/lang/{lang}.json';d=json.loads(old[n]);d['interstice.eitan.front_seat_required']='\u041d\u0443\u0436\u043d\u043e \u043f\u0435\u0440\u0435\u0434\u043d\u0435\u0435 \u043c\u0435\u0441\u0442\u043e \u044d\u043a\u0438\u043f\u0430\u0436\u0430' if lang=='ru_ru' else 'Use a front crew seat';new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode();allowed.add(n)
for n in ('META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'):new[n]=old[n].replace(b'0.7.0-preview.137-skat-usability',version.encode())
resources=root/'src/clientUi/resources';library=next(Path('C:/Users/Dimon/.gradle/caches/modules-2/files-2.1/javazoom/jlayer/1.0.1').rglob('jlayer-1.0.1.jar'));assert sha(library.read_bytes())=='850508c837454a1b06017c32a36876fae516de1e89a829f725fee1e6dcc52000'
for f,n in [(library,'META-INF/jarjar/jlayer-1.0.1.jar'),(resources/'META-INF/jarjar/metadata.json','META-INF/jarjar/metadata.json'),*[(f,'META-INF/licenses/'+f.name) for f in (resources/'META-INF/licenses').iterdir() if f.is_file()]]:
 assert n not in old;new[n]=f.read_bytes();allowed.add(n)
changed=[n for n in new if old.get(n)!=new[n]];assert set(changed)<=allowed;assert all(new[n]==b for n,b in old.items() if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=stage/f'interstice-{version}.jar'
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate changed: increment preview'
else:jar.write_bytes(buf.getvalue())
proof=dict(passed=True,version=version,sha256=sha(jar.read_bytes()),jar=str(jar),base_sha256=sha(base.read_bytes()),changed_entries=changed,preserved_entries=sum(new.get(n)==b for n,b in old.items()),worldgen_geometry_physics_and_other_classes_unchanged=True)
(stage/'svc-core.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(dict(passed=True,sha256=proof['sha256'],changed=len(changed),preserved=proof['preserved_entries'])))
