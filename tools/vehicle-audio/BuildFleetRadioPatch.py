"""Immutable core140 plus the shared source adapter and Skat radio controller only."""
from pathlib import Path
import hashlib,io,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/fleet-radio-release';stage.mkdir(exist_ok=True)
base=root/'.verification/vehicle-audio-release/interstice-0.7.0-preview.140-vehicle-radio.jar';sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='4f1c7d44fd083d24149ba0bdf8a4dd856b28ff3df88ef87c7c1a3718aae26dbf'
version='0.7.0-preview.143-fleet-radio'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'};classes=root/'build/classes/java/main'
for relative,prefix in [('pro/erez/interstice/vehicle','VehicleRadio'),('pro/erez/interstice/ship','SkatHelmEntity'),('pro/erez/interstice/ship','SkatPropulsion')]:
 for f in (classes/relative).glob(prefix+'*.class'):
  n=f.relative_to(classes).as_posix();new[n]=f.read_bytes();allowed.add(n)
for n in ('META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'):new[n]=old[n].replace(b'0.7.0-preview.140-vehicle-radio',version.encode())
changed=[n for n in new if old.get(n)!=new[n]];assert set(changed)<=allowed;assert all(new[n]==b for n,b in old.items() if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=stage/f'interstice-{version}.jar'
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate changed; increment preview'
else:jar.write_bytes(buf.getvalue())
proof=dict(passed=True,version=version,sha256=sha(jar.read_bytes()),jar=str(jar),base_sha256=sha(base.read_bytes()),changed_entries=changed,preserved_entries=sum(new.get(n)==b for n,b in old.items()),worldgen_geometry_physics_and_other_classes_unchanged=True)
(stage/'core.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(dict(passed=True,sha256=proof['sha256'],changed=len(changed),preserved=proof['preserved_entries'])))
