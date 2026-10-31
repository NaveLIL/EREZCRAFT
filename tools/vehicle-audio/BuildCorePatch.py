"""Only controller commands/radio persistence over the immutable public core137."""
from pathlib import Path
import hashlib,io,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release';stage.mkdir(exist_ok=True)
base=next((root/'.verification/vehicle-ui-release/client/mods').glob('interstice-*.jar'));sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='a9bd3f6b11eb0fbed7803d963d1754551775e24a9d543b5e258d438e4dba7771'
version='0.7.0-preview.138-vehicle-audio'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'}
for f in (root/'build/classes/java/main/pro/erez/interstice/vehicle').glob('EitanController*.class'):
 n=f.relative_to(root/'build/classes/java/main').as_posix();new[n]=f.read_bytes();allowed.add(n)
for lang in ('en_us','ru_ru'):
 n=f'assets/interstice/lang/{lang}.json';d=json.loads(old[n]);d['interstice.eitan.front_seat_required']='Нужно переднее место экипажа' if lang=='ru_ru' else 'Use a front crew seat';new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode();allowed.add(n)
for n in ('META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'):new[n]=old[n].replace(b'0.7.0-preview.137-skat-usability',version.encode())
changed=[n for n in new if old.get(n)!=new[n]];assert set(changed)<=allowed
assert all(new[n]==b for n,b in old.items() if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):
  info=zipfile.ZipInfo(n,(2026,10,31,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,b)
jar=stage/f'interstice-{version}.jar'
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate changed: increment preview'
else:jar.write_bytes(buf.getvalue())
proof={'passed':True,'version':version,'sha256':sha(jar.read_bytes()),'jar':str(jar),'base_sha256':sha(base.read_bytes()),'changed_entries':changed,'preserved_entries':sum(new.get(n)==b for n,b in old.items()),'worldgen_geometry_physics_and_other_classes_unchanged':True}
(stage/'core.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps(proof))
