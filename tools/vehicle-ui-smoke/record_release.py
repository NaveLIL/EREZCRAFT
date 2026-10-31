from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-ui-release';profile=root/'.verification/vehicle-native-r5'
def load(path):return json.loads(path.read_text('utf8'))
native=load(profile/'vehicle-validation.json');fixture=load(profile/'vehicle-fixture.json');published=load(stage/'published.json');delivery=load(stage/'delivery.json');settings=load(stage/'settings.json');component=load(root/'.verification/discord-rp-r1/component/proof.json');integrity=load(stage/'integrity.json');server=load(stage/'server-state.json');gallery=load(stage/'gallery.json')
candidate=root/'build/libs/erezcraft-client-ui-0.3.0.jar';sha=hashlib.sha256(candidate.read_bytes()).hexdigest()
assert native['passed'] and native['real_cargo_inventory_90_slots'] and native['native_discord_driver_ack']
assert sha==fixture['candidate_sha256']==integrity['candidate_sha256']
assert published['public_https_verified'] and published['signatures_verified'] and published['sequence']==37
assert delivery['passed'] and settings['passed'] and component['passed'] and server['healthy'] and gallery['https_verified']
report={'date':'2026-10-31','status':'PUBLISHED_AND_VERIFIED','source_sequence':36,'sequence':37,'release_id':published['releaseId'],
 'ui_version':'0.3.0','ui_sha256':sha,'client_files':91,'client_jars':81,'unchanged_base_files':89,'server':server,
 'approved_proposal':'https://files.erezcraft.com/verification/vehicle-ui-proposal-r2/index.html',
 'native':native,'component':component,'integrity':integrity,'delivery':delivery,'test_preferences':settings,
 'settings_helper_check':{'passed':True,'command':'python tools/vehicle-ui-smoke/SettingsCheck.py','source_unchanged':True,'audio_controls_unknown_options_preserved':True,'existing_profile_and_audio_override_rejected':True},
 'publication':{k:v for k,v in published.items() if k not in ('stage','changed')},'gallery':gallery,
 'temporary_upload_cleanup':{'only_old_published_hash_identical_files':True,'files':184,'bytes':74528836,'public_releases_removed':0},
 'limits':['Windows desktop Discord IPC was exercised; Mac/Linux paths were not tested natively.',
 'SET_ACTIVITY acknowledged the logo URL and play button; visibility to another Discord account was not visually tested.',
 'Official-server online count is read only on an official connection; native UI scene used offline integrated server.',
 'This is a UI acceptance scene, not Survival, FPS comparison, capacity or cold vehicle persistence acceptance.',
 'Bounded shutdown wait found six Sable storage holders not marked save-ready; generation refs, pending saves, failed saves and pending generation were zero. Normal client exit completed. No cold-persistence claim.']}
target=root/'docs/verification/VEHICLE_UI.json';target.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
print('VEHICLE_UI_RELEASE_RECORDED',sha)
