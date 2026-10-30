"""Verify candidate byte identity; smoke and compile-only APIs never ship."""
from pathlib import Path
import argparse,hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('jar',type=Path);p.add_argument('--exterior-r9',action='store_true');p.add_argument('--feedback-r10',action='store_true');p.add_argument('--offline-cabin-r11',action='store_true');p.add_argument('--offline-seating-r12',action='store_true');p.add_argument('--offline-wheel-r13',action='store_true');p.add_argument('--baseline-jar',type=Path);a=p.parse_args()
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'))
digest=lambda b:hashlib.sha256(b).hexdigest()
assert sum([a.feedback_r10,a.exterior_r9,a.offline_cabin_r11,a.offline_seating_r12,a.offline_wheel_r13])<=1
if a.offline_cabin_r11 or a.offline_seating_r12 or a.offline_wheel_r13:
 revision="E01-R13" if a.offline_wheel_r13 else "E01-R12" if a.offline_seating_r12 else "E01-R11"
 acceptance=load(ROOT/('docs/verification/EITAN_CABIN_R13.json' if a.offline_wheel_r13 else 'docs/verification/EITAN_CABIN_R12.json' if a.offline_seating_r12 else 'docs/verification/EITAN_CABIN_R11.json'));assert acceptance['passed'] and not acceptance['native_accepted']
 vehicle=load(ROOT/'src/main/resources/data/interstice/eitan/vehicle.json');assert vehicle['revision']==revision and vehicle['geometry_sha256']==acceptance['geometry_sha256'] and vehicle['assembly_sha256']==acceptance['assembly_sha256']
 source_hashes={str(f.relative_to(ROOT)).replace('\\','/'):digest(f.read_bytes()) for f in (ROOT/'src/main/java').rglob('*Eitan*.java')}
else:
 acceptance=load(ROOT/('docs/verification/EITAN_FEEDBACK_R10.json' if a.feedback_r10 else 'docs/verification/EITAN_EXTERIOR_R9.json' if a.exterior_r9 else 'docs/verification/EITAN_DRIVE.json'));assert acceptance['passed']
 source_hashes=acceptance['runtime_source_sha256'] if a.feedback_r10 else load(ROOT/'docs/verification/eitan-r9/eitan-workstation-create.json')['runtime_source_sha256'] if a.exterior_r9 else acceptance['runtime_source_sha256']
for name,expected in source_hashes.items():assert digest((ROOT/name).read_bytes())==expected,name
classes={}
with zipfile.ZipFile(a.jar) as archive:
 names=set(archive.namelist())
 assert not any(n.startswith(('dev/ryanhcode/','com/simibubi/')) for n in names),'Compile-only APIs leaked'
 smoke_types={q.relative_to(ROOT/'src/smoke/java').with_suffix('').as_posix() for q in (ROOT/'src/smoke/java').rglob('*.java')}
 assert not any(n==s+'.class' or n.startswith(s+'$') and n.endswith('.class') for n in names for s in smoke_types),'Smoke harness leaked'
 for path in sorted((ROOT/'build/classes/java/main/pro/erez/interstice').rglob('Eitan*.class')):
  name=path.relative_to(ROOT/'build/classes/java/main').as_posix();assert archive.read(name)==path.read_bytes(),name;classes[name]=digest(path.read_bytes())
 resources=[];base=ROOT/'src/main/resources'
 for folder in ['data/interstice/eitan','assets/interstice/models/block/eitan_vehicle','assets/interstice/textures/block/eitan']:resources.extend(q for q in (base/folder).rglob('*') if q.is_file())
 resources.extend((base/'assets/interstice/provenance').glob('eitan*.json'))
 resources.append(base/'interstice.mixins.json')
 for path in resources:
  name=path.relative_to(base).as_posix();assert archive.read(name)==path.read_bytes(),name
 for name in ['META-INF/licenses/SecurityCraft-camera-reference-MIT.txt','META-INF/licenses/EITAN_CAMERA_NOTICE.txt']:assert name in names,name
 assert classes and resources
 comparison={}
 if a.baseline_jar:
  with zipfile.ZipFile(a.baseline_jar) as baseline:old={n:digest(baseline.read(n)) for n in baseline.namelist() if n.endswith('.class')}
  new={n:digest(archive.read(n)) for n in names if n.endswith('.class')}
  changed=[n for n in sorted(set(old)|set(new)) if old.get(n)!=new.get(n)]
  assert all('/Eitan' in n for n in changed),changed
  comparison=dict(baseline_sha256=digest(a.baseline_jar.read_bytes()),changed_classes=changed,non_eitan_classes_identical=True)
report=dict(passed=True,scope=('Offline binary/resource identity only; no gameplay acceptance' if a.offline_cabin_r11 or a.offline_seating_r12 or a.offline_wheel_r13 else 'Native-accepted artifact identity'),runtime_source_sha256=source_hashes,native_accepted=not(a.offline_cabin_r11 or a.offline_seating_r12 or a.offline_wheel_r13),jar=str(a.jar.resolve()),sha256=digest(a.jar.read_bytes()),main_classes=classes,baseline_comparison=comparison,resource_files_checked=len(resources),smoke_harness_bundled=False,compile_only_apis_bundled=False,installed=False,published=False)
(ROOT/('docs/verification/EITAN_R13_ARTIFACT.json' if a.offline_wheel_r13 else 'docs/verification/EITAN_R12_ARTIFACT.json' if a.offline_seating_r12 else 'docs/verification/EITAN_R11_ARTIFACT.json' if a.offline_cabin_r11 else 'docs/verification/EITAN_R10_ARTIFACT.json' if a.feedback_r10 else 'docs/verification/EITAN_R9_ARTIFACT.json' if a.exterior_r9 else 'docs/verification/EITAN_ARTIFACT.json')).write_text(json.dumps(report,indent=2)+chr(10))
print(json.dumps({k:v for k,v in report.items() if k not in ['main_classes','runtime_source_sha256']}))
