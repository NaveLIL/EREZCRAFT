"""Narrow stability delta over the exact public R14 artifact."""
from pathlib import Path
import hashlib,json,zipfile,io
root=Path(__file__).resolve().parents[1];stage=root/'.verification/eitan-stability-release';stage.mkdir(exist_ok=True)
base=root/'.verification/eitan-r14-release/interstice-0.7.0-preview.129-eitan-r14.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='c1499880784776c52de3f802790fba0e9874ec6f29143084cdb3fdf7add47175'
version='0.7.0-preview.130-eitan-stability'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
names=['vehicle/EitanDynamics','vehicle/EitanController','vehicle/EitanWheelEntity','mixin/EitanSensorShadowMixin']
for name in names:
 n='pro/erez/interstice/'+name+'.class';new[n]=(root/'build/classes/java/main'/n).read_bytes()
m=json.loads(old['interstice.mixins.json']);assert 'EitanSensorShadowMixin' not in m['client'];m['client'].append('EitanSensorShadowMixin');new['interstice.mixins.json']=(json.dumps(m,indent=2)+'\n').encode()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.129-eitan-r14',version.encode())
changed=[n for n in old if old[n]!=new[n]];added=sorted(set(new)-set(old));assert set(changed).issubset({"pro/erez/interstice/"+n+".class" for n in names}|{"interstice.mixins.json","META-INF/neoforge.mods.toml","META-INF/MANIFEST.MF"}) and len(added)==1
assert all(new[n]==b for n,b in old.items() if n.startswith(('assets/','data/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):
  info=zipfile.ZipInfo(n,(2026,10,31,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,b)
jar=stage/('interstice-'+version+'.jar')
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate differs'
else:jar.write_bytes(buf.getvalue())
report=dict(passed=True,mod_version=version,jar=str(jar),jar_sha256=sha(jar.read_bytes()),base_jar_sha256=sha(base.read_bytes()),changed_entries=changed,added_entries=added,geometry_and_resources_unchanged=True,revision='E01-R14',native_client_accepted=False)
(stage/'input.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8');print(json.dumps(report))
