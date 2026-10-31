"""Freeze core143 plus only the bounded upstream reader and OP diagnostics."""
from pathlib import Path
import hashlib,io,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/radio-continuity-release';stage.mkdir(exist_ok=True)
base=root/'.verification/fleet-radio-release/interstice-0.7.0-preview.143-fleet-radio.jar';sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='78c809c6e87d642799ef4accaa2887395b57ab6694d07fd1fad8085fccc5f799'
version='0.7.0-preview.145-radio-continuity'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'};classes=root/'build/classes/java/main'
with zipfile.ZipFile(root/'.verification/radio-continuity-r1/probe-candidate.jar') as probe:
 assert (root/'.verification/radio-continuity-r1/candidate-source.sha256').read_text('ascii')==sha((root/'src/main/java/pro/erez/interstice/vehicle/RadioBuffer.java').read_bytes())
 for relative,prefix in [('pro/erez/interstice/vehicle','RadioBuffer'),('pro/erez/interstice/vehicle','VehicleRadio')]:
  for f in [(classes/relative/(prefix+'.class'))]:
   n=f.relative_to(classes).as_posix()
   new[n]=probe.read(n) if prefix=='RadioBuffer' else f.read_bytes();allowed.add(n)
for n in ('META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'):new[n]=old[n].replace(b'0.7.0-preview.143-fleet-radio',version.encode())
changed=[n for n in new if old.get(n)!=new[n]];assert set(changed)<=allowed;assert all(new[n]==b for n,b in old.items() if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=stage/f'interstice-{version}.jar'
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate changed; increment preview'
else:jar.write_bytes(buf.getvalue())
proof=dict(passed=True,version=version,sha256=sha(jar.read_bytes()),jar=str(jar),base_sha256=sha(base.read_bytes()),changed_entries=changed,preserved_entries=sum(new.get(n)==b for n,b in old.items()),worldgen_geometry_physics_render_network_and_ui_unchanged=True)
(stage/'core.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(proof))
