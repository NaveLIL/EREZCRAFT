"""An Eitan-only R14 release over immutable public preview121."""
from pathlib import Path
import hashlib,io,json,zipfile
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/eitan-r14-release';STAGE.mkdir(exist_ok=True)
VERSION='0.7.0-preview.129-eitan-r14';BASE=ROOT/'.verification/vehicle-release-20261030/interstice-0.7.0-preview.121-vehicle-fleet.jar';sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(BASE.read_bytes())=='156894df634ea49fcf95c48a17ef27ac83f61df9d1bc5725be87ffa408bb94f5'
resources=ROOT/'src/main/resources';classes=ROOT/'build/classes/java/main';v=json.loads((resources/'data/interstice/eitan/vehicle.json').read_text(encoding='utf-8-sig'));assert v['revision']=='E01-R14'
proof=json.loads((ROOT/'docs/verification/EITAN_CABIN_R14.json').read_text(encoding='utf-8-sig'));assert proof['passed'] and proof['geometry_sha256']==v['geometry_sha256'] and proof['assembly_sha256']==v['assembly_sha256']
with zipfile.ZipFile(BASE) as old:original={n:old.read(n) for n in old.namelist()}
new=dict(original)
for f in classes.rglob('Eitan*.class'):new[f.relative_to(classes).as_posix()]=f.read_bytes()
f=classes/'pro/erez/interstice/vehicle/VehicleCommands.class';new[f.relative_to(classes).as_posix()]=f.read_bytes()
for f in resources.rglob('*'):
 if not f.is_file():continue
 n=f.relative_to(resources).as_posix()
 if n.startswith('data/interstice/eitan/') or n.startswith('data/interstice/physics_block_properties/eitan_') or n.startswith('assets/interstice/') and any(q in n for q in ['/eitan','/provenance/eitan']):new[n]=f.read_bytes()
for locale in ['ru_ru','en_us']:
 n='assets/interstice/lang/'+locale+'.json';d=json.loads(original[n]);current=json.loads((resources/n).read_text(encoding='utf-8-sig'))
 for k,value in current.items():
  if 'eitan' in k:d[k]=value
 new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode()
n='interstice.mixins.json';mix=json.loads(original[n]);current=json.loads((resources/n).read_text(encoding='utf-8-sig'))
for side in ['mixins','client']:
 for name in current[side]:
  if name.startswith('Eitan') and name not in mix[side]:mix[side].append(name)
new[n]=(json.dumps(mix,indent=2)+'\n').encode()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=original[n].replace(b'0.7.0-preview.121-vehicle-fleet',VERSION.encode())
changed=sorted(n for n in original if new[n]!=original[n]);added=sorted(set(new)-set(original))
assert all('/Eitan' in n or n=='pro/erez/interstice/vehicle/VehicleCommands.class' for n in changed+added if n.endswith('.class'))
assert all(new[n]==data for n,data in original.items() if any(q in n for q in ['/worldgen/','/geometry/','/ship/Skat','/ship/Marine','/client/Skat','/client/Marine']))
assert not any(n.startswith(('dev/ryanhcode/','com/simibubi/')) for n in new)
jar=STAGE/('interstice-'+VERSION+'.jar');buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as out:
 for n in sorted(new):
  z=zipfile.ZipInfo(n,(2026,10,31,0,0,0));z.compress_type=zipfile.ZIP_DEFLATED;out.writestr(z,new[n])
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable prepared candidate changed'
else:jar.write_bytes(buf.getvalue())
with zipfile.ZipFile(jar) as check:assert check.testzip() is None
r=dict(packaged=True,passed=True,mod_version=VERSION,jar=str(jar),jar_sha256=sha(jar.read_bytes()),base_jar_sha256=sha(BASE.read_bytes()),revision=v['revision'],geometry_sha256=v['geometry_sha256'],assembly_sha256=v['assembly_sha256'],preserved_entries=len(original)-len(changed),changed_entries=changed,added_entries=added,unrelated_classes_unchanged=True,worldgen_and_skat_unchanged=True,native_dedicated_accepted=False,owner_profile_used=False,backups_created=False)
(STAGE/'input.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps({k:x for k,x in r.items() if k not in ['changed_entries','added_entries']}))
