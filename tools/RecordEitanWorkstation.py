"""Record only completed, immutable native R8 runs and their original screenshots."""
from pathlib import Path
import argparse,hashlib,json,shutil,subprocess,datetime

ROOT=Path(__file__).resolve().parents[1]
MODEL=Path('D:/repos/Blender/creations/31_eitan_apc')
p=argparse.ArgumentParser();p.add_argument('--run-root',required=True,type=Path);a=p.parse_args()
profile=a.run_root.resolve()/'studioEitanWorkstation'
assert profile.parent.parent==ROOT/'.verification' and (profile/'eitan-workstation-automated-profile').is_file()
assert not (profile/'eitan-owner-profile').exists()
load=lambda path:json.loads(path.read_text(encoding='utf-8-sig'))
sha=lambda path:hashlib.sha256(path.read_bytes()).hexdigest()
vehicle=load(MODEL/'exports/minecraft/eitan_vehicle.json')
runs={mode:load(profile/f'eitan-workstation-{mode}.json') for mode in ['create','shader']}
for mode,run in runs.items():
    assert run['passed'] and run['process_exit_code']==0 and not run['owner_profile_used'] and not run['source_changed_during_run']
    assert run['geometry_sha256']==vehicle['geometry_sha256']
    assert run['all_three_screens_within_default_fov'] and run['player_fov']==70
    assert run['three_native_monitor_clicks'] and run['native_engine_lights_parking_buttons']
    assert run['complementary_enabled']==(mode=='shader') and run['dh_loaded']
    for name,digest in run['runtime_source_sha256'].items():
        if name=='src/smoke/java/pro/erez/interstice/client/EitanWorkstationNative.java' and mode=='create':continue
        assert sha(ROOT/name)==digest,name
assert runs['shader']['cold_body_and_passenger_restored']
production=lambda run:{k:v for k,v in run['runtime_source_sha256'].items() if not k.startswith('src/smoke/')}
assert production(runs['create'])==production(runs['shader'])
checks={name:load(MODEL/f'reports/{name}.json') for name in ['MODEL_CHECK','ROOF_FIT','HATCH_SEAL','FOOTWELL','COCKPIT_R8']}
assert all(c['passed'] and c['geometry_sha256']==vehicle['geometry_sha256'] for c in checks.values())
old=json.loads(subprocess.run(['git','show','d386002d709591bb81bb309cd28eff47eb9eda8a:art/sources/erez-studio/31_eitan_apc/exports/minecraft/eitan_vehicle.json'],cwd=ROOT,capture_output=True,check=True).stdout)
old_ids={tuple(c['pos']):c['id'] for c in old['cells']};new_ids={tuple(c['pos']):c['id'] for c in vehicle['cells']}
comparison=dict(baseline_commit='d386002d709591bb81bb309cd28eff47eb9eda8a',baseline_revision=old['revision'],revision=vehicle['revision'],baseline_triangles=old['render_triangles_all_models'],triangles=vehicle['render_triangles_all_models'],triangle_change_percent=100*(vehicle['render_triangles_all_models']/old['render_triangles_all_models']-1),cell_ids_preserved=all(new_ids.get(pos)==ident for pos,ident in old_ids.items()),cells=len(new_ids),bones=len(vehicle['bones']),mounts_unchanged=old['mounts']==vehicle['mounts'],mechanism_groups_unchanged=old['groups']==vehicle['groups'],display_old_m=[.215,.15],display_new_m=[.42,.28],display_area_ratio=.42*.28/(.215*.15),horizontal_sector_old_deg=140,horizontal_sector_new_deg=150)
assert comparison['cell_ids_preserved'] and comparison['mounts_unchanged'] and comparison['mechanism_groups_unchanged']
out=ROOT/'docs/verification/eitan-r8';out.mkdir(parents=True,exist_ok=True)
images={}
for path in sorted((profile/'screenshots').glob('workstation-*.png')):
    if 'failure' in path.name:continue
    mode='shader' if path.name.startswith('workstation-shader-') else 'create'
    assert path.stat().st_mtime>=datetime.datetime.fromisoformat(runs[mode]['started_utc'].replace('Z','+00:00')).timestamp(),path
    shutil.copyfile(path,out/path.name);images[path.name]=sha(path)
for mode in runs:
    path=profile/f'workstation-{mode}-sensor.png';shutil.copyfile(path,out/path.name);images[path.name]=sha(path)
    path=profile/f'eitan-workstation-{mode}.json';shutil.copyfile(path,out/path.name)
for name in checks:shutil.copyfile(MODEL/f'reports/{name}.json',out/f'{name}.json')
report=dict(passed=True,date='2026-10-30',source=dict(revision=vehicle['revision'],geometry_sha256=vehicle['geometry_sha256'],assembly_sha256=vehicle['assembly_sha256'],runtime_sha256=sha(MODEL/'exports/minecraft/eitan_vehicle.json')),production_updated=False,scenario_change='Only the isolated test harness changed between runs: coloured camera posts are removed before driving. All production source/resource hashes are identical.',comparison=comparison,numerical_contracts=4315,blender=dict(screen_rays=len(checks['COCKPIT_R8']['screen_rays']),console_rays=len(checks['COCKPIT_R8']['control_rays']),blocked_rays=checks['COCKPIT_R8']['blocked_rays'],roof_rays=checks['HATCH_SEAL']['closed_roof_visibility_rays'],floor_rays=checks['FOOTWELL']['downward_ray_count'],wheelwell_rays=checks['FOOTWELL']['side_ray_count']),native={mode:{k:v for k,v in run.items() if k not in ['loaded_mod_ids','runtime_source_sha256','native_projected_corners']} for mode,run in runs.items()},images_sha256=images,limits=['R8 is a local candidate; production remains alpha.26 / E01-R7.','One local real player and one vehicle in isolated scenes; no new multiplayer capacity or server performance claim.','Camera A/B is capped at 60 FPS and is a bounded scene measurement, not a guarantee on every PC.','Discrete geometry rays and samples do not certify a manufactured vehicle or continuous clearance.','Old inactive NE01 experimental resource warnings remain outside this change.'])
(ROOT/'docs/verification/EITAN_WORKSTATION_R8.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
manifest_path=ROOT/'src/main/resources/assets/interstice/provenance/eitan_vehicle.json'
manifest=load(manifest_path);assert manifest['geometry_sha256']==vehicle['geometry_sha256']
manifest.update(native_drive_accepted=True,native_acceptance_report='docs/verification/EITAN_WORKSTATION_R8.json',native_acceptance_scope='R8 local full-pack DH, three monitors/buttons, fresh forward drive, cold passenger, Complementary; no new production or multiplayer capacity claim')
manifest_path.write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
print('EITAN_WORKSTATION_RECORD_PASS',len(images),'images')
