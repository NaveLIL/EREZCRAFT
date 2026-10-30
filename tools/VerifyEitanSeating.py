"""Check the imported model/Java pose contract without launching Minecraft."""
from pathlib import Path
import hashlib,json,subprocess
ROOT=Path(__file__).resolve().parents[1];JDK=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin';OUT=ROOT/'.verification/eitan-r12/pose-classes';OUT.mkdir(parents=True,exist_ok=True)
subprocess.run([str(JDK/'javac.exe'),'-d',str(OUT),str(ROOT/'src/main/java/pro/erez/interstice/vehicle/EitanSeatedPose.java'),str(ROOT/'tools/ReadEitanSeatedPose.java')],check=True,cwd=ROOT)
runtime=json.loads(subprocess.check_output([str(JDK/'java.exe'),'-Xmx64m','-cp',str(OUT),'ReadEitanSeatedPose'],cwd=ROOT))
restore_checks=runtime.pop('_restore_checks');assert restore_checks==1004
vehicle=json.loads((ROOT/'src/main/resources/data/interstice/eitan/vehicle.json').read_text());assert vehicle['revision'] in ['E01-R12','E01-R13','E01-R14'];pose=vehicle['seated_pose'];assert all(abs(pose[k]-v)<1e-6 for k,v in runtime.items()),(pose,runtime)
assert .23<pose['head_drop_m']<.26 and 1.35<pose['eye_height_m']<1.40
mix=json.loads((ROOT/'src/main/resources/interstice.mixins.json').read_text());assert mix['mixins'].count('EitanSeatedEyeMixin')==1 and mix['client'].count('EitanHumanoidPoseMixin')==1
old=subprocess.check_output(['git','show','460e1f87600beca03b8d8212bca560a6e9c2d971:src/main/resources/data/interstice/eitan/vehicle.json'],cwd=ROOT);previous=json.loads(old)
assert [(c['id'],c['pos']) for c in vehicle['cells']]==[(c['id'],c['pos']) for c in previous['cells']]
assert [{k:v for k,v in m.items() if k!='hub'} for m in vehicle['mounts']]==[{k:v for k,v in m.items() if k!='hub'} for m in previous['mounts']]
if vehicle['revision']=='E01-R12':assert vehicle['mounts']==previous['mounts']
else:
 assert all(abs(m['hub'][0])==1.74 and m['hub'][1:]==p['hub'][1:] for m,p in zip(vehicle['mounts'],previous['mounts']))
assert [s['id'] for s in vehicle['seats']]==[s['id'] for s in previous['seats']]
assert [b['name'] for b in vehicle['bones']]==[b['name'] for b in previous['bones']]
seats={s['role']:s for s in vehicle['seats']};driver=seats['driver'];eye=driver['position_m'][2]-runtime['feet_drop_m']+runtime['eye_height_m'];assert abs(eye-2.04)<.035,eye
report=dict(passed=True,revision=vehicle['revision'],geometry_sha256=vehicle['geometry_sha256'],assembly_sha256=vehicle['assembly_sha256'],pose=runtime,driver_eye_z_m=eye,persistent_storage_ids_unchanged=True,cells=len(vehicle['cells']),bones=len(vehicle['bones']),seats=len(vehicle['seats']),mixins_registered=True,normal_pose_restore_checks=restore_checks,native_accepted=False,scope='Java constants match exported authored pose, stable registry and mixin registration. Does not apply mixins in a game or verify native animation.')
(ROOT/f"docs/verification/EITAN_{vehicle['revision'].split('-')[-1]}_POSE.json").write_text(json.dumps(report,indent=2)+'\n');print('EITAN_POSE_CONTRACT_PASS',json.dumps(report))
