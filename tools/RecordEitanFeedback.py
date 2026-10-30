"""Collect original native evidence. No owner profiles, rendered substitutes or acceptance by metadata alone."""
from pathlib import Path
import argparse,hashlib,json,shutil
ROOT=Path(__file__).resolve().parents[1];MODEL=Path('D:/repos/Blender/creations/31_eitan_apc')
p=argparse.ArgumentParser();p.add_argument('--feedback',type=Path,required=True);p.add_argument('--workstation',type=Path,required=True);a=p.parse_args()
load=lambda f:json.loads(f.read_text(encoding='utf-8-sig'));sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
profiles=[a.feedback.resolve()/'studioEitanWorkstation',a.workstation.resolve()/'studioEitanWorkstation']
assert all(q.parent.parent==ROOT/'.verification' and (q/'eitan-workstation-automated-profile').is_file() and not(q/'eitan-owner-profile').exists() for q in profiles)
paths=[profiles[0]/'eitan-workstation-feedback.json',profiles[1]/'eitan-workstation-create.json',profiles[1]/'eitan-workstation-shader.json'];runs=[load(q) for q in paths]
vehicle=load(ROOT/'src/main/resources/data/interstice/eitan/vehicle.json');geometry=vehicle['geometry_sha256']
for r in runs:
 assert r['passed'] and r['process_exit_code']==0 and not r['source_changed_during_run'] and r['geometry_sha256']==geometry
 assert r['dh_loaded'] and r['offroad_loaded'] and not r['owner_profile_used']
 for name,digest in r['runtime_source_sha256'].items():
  if name.startswith('src/main/'):assert sha(ROOT/name)==digest,name
f,first,cold=runs
assert f['real_slope_dismount_walk_remount'] and len(f['controlled_pose_exits'])==25
assert f['slope_walk_min_floor_y']>.9 and f['exit_tilt_rad']>.25 and f['rolled_camera_horizon_alignment']>.995
assert f['ramp_floodlight_actual_block_light_15'] and f['ramp_floodlight_off_when_closed']
for r in [first,cold]:assert r['three_native_monitor_clicks'] and r['native_engine_lights_parking_buttons'] and r['native_drive_distance_m']>5
assert cold['cold_body_and_passenger_restored'] and cold['complementary_enabled'] and cold['body_uuid']==first['body_uuid']
checks={name:load(MODEL/f'reports/{name}.json') for name in ['MODEL_CHECK','ROOF_FIT','HATCH_SEAL','FOOTWELL','COCKPIT_R8','FEEDBACK_R10']}
for r in checks.values():assert r['passed'] and r['geometry_sha256']==geometry and r['assembly_sha256']==sha(MODEL/'assembly/eitan_E01.blend')
assert load(ROOT/'docs/verification/EITAN_R10_ASSETS.json')['passed'];assert load(ROOT/'docs/verification/EITAN_R10_NUMERICAL.json')['passed']
out=ROOT/'docs/verification/eitan-r10';out.mkdir(exist_ok=True);images=[]
for path in paths:shutil.copyfile(path,out/path.name)
for profile in profiles:
 for path in list((profile/'screenshots').glob('*.png'))+list(profile.glob('workstation-*-sensor.png')):
  shutil.copyfile(path,out/path.name);images.append(path.name)
report=dict(passed=True,revision='E01-R10',geometry_sha256=geometry,assembly_sha256=sha(MODEL/'assembly/eitan_E01.blend'),runtime_sha256=sha(MODEL/'exports/minecraft/eitan_vehicle.json'),runtime_source_sha256={k:v for k,v in cold['runtime_source_sha256'].items() if k.startswith('src/main/')},native_runs=[str(q.relative_to(ROOT)) for q in paths],native_feedback=f,native_create=first,native_shader=cold,geometry_checks=checks,images=sorted(set(images)),production_changed=False,published=False,limits=['Prepared disposable Overworld scenes with the full pinned pack and DH; not Survival or a server capacity test.','Controlled pose exits pause rigid-body integration only in the test world; the separate hill drive and walking use actual unpaused physics.','Finite geometric samples are not continuous proof of all terrain/occupant collisions.','R9 shader-toggle static-mesh disappearance and distant sensor artifacts are not declared fixed by these checks.','Weapon model remains decorative; thermal and weapon systems are a separate stage.'])
(ROOT/'docs/verification/EITAN_FEEDBACK_R10.json').write_text(json.dumps(report,indent=2)+'\n')
(out/'README.md').write_text('# E01-R10 — оригинальные игровые кадры\n\nПолная сборка с DH. Снимки сохранены без ретуши; это подготовленные тестовые сцены.\n\n'+'\n'.join(f'- [{name}]({name})' for name in sorted(set(images)))+'\n',encoding='utf-8')
print('EITAN_FEEDBACK_R10_ACCEPTED',len(images),'original images')
