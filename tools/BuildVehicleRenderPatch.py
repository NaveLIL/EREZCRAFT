"""Client render optimisation over the exact published alpha.30 artifact."""
from pathlib import Path
import io,zipfile,hashlib,json
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/vehicle-render-final';stage.mkdir(exist_ok=True)
base=ROOT/'.verification/skat-rudder-release/interstice-0.7.0-preview.132-skat-rudder.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='a155305e779aa1344a4efbdb6c37b3e0579a95d35d99dd79d538b34c2088f877'
version='0.7.0-preview.135-vehicle-render'
names=['EitanClient','EitanRenderer','SkatClient$Bridge','EitanCameras','EitanCameras$Monitor','EitanCameras$Control','VehicleRenderVisibility']
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for name in names:
 n='pro/erez/interstice/client/'+name+'.class';new[n]=(ROOT/'build/classes/java/main'/n).read_bytes()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.132-skat-rudder',version.encode())
changed=[n for n in new if old.get(n)!=new[n]]
assert all(n.startswith('pro/erez/interstice/client/') or n=='META-INF/neoforge.mods.toml' for n in changed)
assert all(new[n]==b for n,b in old.items() if n.startswith(('assets/','data/','pro/erez/interstice/ship/','pro/erez/interstice/vehicle/','pro/erez/interstice/mixin/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):
  i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=stage/('interstice-'+version+'.jar')
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate differs'
else:jar.write_bytes(buf.getvalue())
d=dict(passed=True,mod_version=version,jar=str(jar),jar_sha256=sha(jar.read_bytes()),base_jar_sha256=sha(base.read_bytes()),changed_entries=changed,geometry_and_resources_unchanged=True,server_classes_unchanged=True)
(stage/'input.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
