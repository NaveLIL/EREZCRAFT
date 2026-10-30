"""Preserve the complete alpha.28 artifact, replacing only reviewed movement classes."""
from pathlib import Path
import io,zipfile,hashlib,json
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/skat-rudder-release';stage.mkdir(exist_ok=True)
base=ROOT/'.verification/vehicle-motion-release/interstice-0.7.0-preview.131-vehicle-motion.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='56554ad653fe56370eb10ce2e3ad3e64611b98d7abe7644067d395ae194e9edf'
version='0.7.0-preview.132-skat-rudder'
names=['ship/SkatPropulsion','ship/SkatPropellerEntity']
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for name in names:
 n='pro/erez/interstice/'+name+'.class';new[n]=(ROOT/'build/classes/java/main'/n).read_bytes()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.131-vehicle-motion',version.encode())
changed=[n for n in old if old[n]!=new[n]]
assert len(changed)==3 and set(new)==set(old)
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
