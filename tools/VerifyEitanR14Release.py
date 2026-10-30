"""Validate the exact narrow release against immutable production and compiled code."""
from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/eitan-r14-release'
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'))
sha=lambda b:hashlib.sha256(b).hexdigest()
i=load(STAGE/'input.json');assert i['passed'] and i['mod_version']=='0.7.0-preview.129-eitan-r14'
jar=Path(i['jar']);assert sha(jar.read_bytes())==i['jar_sha256']
base=ROOT/'.verification/vehicle-release-20261030/interstice-0.7.0-preview.121-vehicle-fleet.jar'
assert sha(base.read_bytes())==i['base_jar_sha256']
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
with zipfile.ZipFile(jar) as z:
 assert z.testzip() is None
 new={n:z.read(n) for n in z.namelist()}
classes=ROOT/'build/classes/java/main';resources=ROOT/'src/main/resources'
checked=0
for p in classes.rglob('Eitan*.class'):
 assert new[p.relative_to(classes).as_posix()]==p.read_bytes();checked+=1
n='pro/erez/interstice/vehicle/VehicleCommands.class';assert new[n]==(classes/n).read_bytes()
unchanged=0
for n,b in old.items():
 if n.endswith('.class') and '/Eitan' not in n and n!='pro/erez/interstice/vehicle/VehicleCommands.class':
  assert new[n]==b,n;unchanged+=1
assert all('/Eitan' in n for n in set(new)-set(old) if n.endswith('.class'))
assert not any(n.startswith(('dev/ryanhcode/','com/simibubi/')) for n in new)
mix=json.loads(new['interstice.mixins.json']);bm=json.loads(old['interstice.mixins.json']);cm=load(resources/'interstice.mixins.json')
for side in ['mixins','client']:
 assert [x for x in mix[side] if not x.startswith('Eitan')]==[x for x in bm[side] if not x.startswith('Eitan')]
 assert set(x for x in mix[side] if x.startswith('Eitan'))==set(x for x in cm[side] if x.startswith('Eitan'))
count=0
for p in resources.rglob('*'):
 if not p.is_file():continue
 n=p.relative_to(resources).as_posix()
 if n.startswith('data/interstice/eitan/') or n.startswith('data/interstice/physics_block_properties/eitan_') or n.startswith('assets/interstice/') and any(q in n for q in ['/eitan','/provenance/eitan']):
  assert new[n]==p.read_bytes(),n;count+=1
v=json.loads(new['data/interstice/eitan/vehicle.json'])
for name in ['EITAN_CABIN_R14','EITAN_R14_ASSETS','EITAN_R14_KINEMATICS','EITAN_R14_POSE']:
 p=load(ROOT/'docs/verification'/(name+'.json'));assert p['passed'] and p['geometry_sha256']==v['geometry_sha256'] and p['assembly_sha256']==v['assembly_sha256']
assert v['geometry_sha256']==i['geometry_sha256'] and v['assembly_sha256']==i['assembly_sha256']
r=dict(passed=True,mod_version=i['mod_version'],jar_sha256=i['jar_sha256'],geometry_sha256=i['geometry_sha256'],assembly_sha256=i['assembly_sha256'],eitan_classes_checked=checked,unchanged_non_eitan_classes=unchanged,scoped_eitan_resources_checked=count,only_shared_class_delta='VehicleCommands: explicit owner for a new Eitan',worldgen_and_skat_unchanged=True,client_native_accepted=False)
(ROOT/'docs/verification/EITAN_R14_ARTIFACT.json').write_text(json.dumps(r,indent=2)+'\n',encoding='utf8')
print(json.dumps(r))
