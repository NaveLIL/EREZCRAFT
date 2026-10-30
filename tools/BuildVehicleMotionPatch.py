"""Preserve the complete alpha.28 artifact, replacing only reviewed movement classes."""
from pathlib import Path
import io,zipfile,hashlib,json
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/vehicle-motion-release';stage.mkdir(exist_ok=True)
base=ROOT/'.verification/eitan-stability-release/interstice-0.7.0-preview.130-eitan-stability.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='8ea5e61fc145c69e64be72d8a7cbe9039b76e6850ee7e16328804b4e8afe8e7c'
version='0.7.0-preview.131-vehicle-motion'
names=['mixin/EitanCameraViewMixin','ship/SkatSeatEntity','ship/SkatHelmEntity','ship/SkatPropulsion','ship/SkatPropellerEntity','mixin/VehicleViewBobbingMixin']
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for name in names:
 n='pro/erez/interstice/'+name+'.class';new[n]=(ROOT/'build/classes/java/main'/n).read_bytes()
m=json.loads(old['interstice.mixins.json']);m['client'].append('VehicleViewBobbingMixin');new['interstice.mixins.json']=(json.dumps(m,indent=2)+'\n').encode()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.130-eitan-stability',version.encode())
changed=[n for n in old if old[n]!=new[n]]
assert len(changed)==7 and set(new)-set(old)=={'pro/erez/interstice/mixin/VehicleViewBobbingMixin.class'}
assert all(new[n]==b for n,b in old.items() if n.startswith(('assets/','data/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):
  i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=stage/('interstice-'+version+'.jar')
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate differs'
else:jar.write_bytes(buf.getvalue())
d=dict(passed=True,mod_version=version,jar=str(jar),jar_sha256=sha(jar.read_bytes()),base_jar_sha256=sha(base.read_bytes()),changed_entries=changed,geometry_and_resources_unchanged=True)
(stage/'input.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
