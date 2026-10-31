"""Final frozen fleet artifact acceptance. No source-only claims or user profiles."""
from pathlib import Path
import hashlib,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/fleet-radio-release'
load=lambda p:json.loads(p.read_text('utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
e=root/'.verification/vehicle-native-svc-r5';s=root/'.verification/vehicle-native-skat-r3'
a=load(e/'vehicle-validation.json');b=load(s/'vehicle-validation.json');fe=load(e/'vehicle-fixture.json');fs=load(s/'vehicle-fixture.json');core=load(stage/'core.json');cold=load(stage/'dedicated-cold.json');ui=root/'build/libs/erezcraft-client-ui-0.4.1.jar'
assert a['passed'] and b['passed'] and a['dh_loaded'] and b['dh_loaded'] and a['core_version']==b['core_version']==core['version']
assert fe['candidate_sha256']==sha(ui)
if fs['candidate_sha256']!=sha(ui):
 with zipfile.ZipFile(s/'mods'/ui.name) as x,zipfile.ZipFile(ui) as y:
  assert set(x.namelist())==set(y.namelist())
  assert [n for n in x.namelist() if x.read(n)!=y.read(n)]==['assets/erezcraft_ui/provenance/vehicle_audio.json'],'Only nonfunctional provenance wording may be rebound'
assert all(sha(p/'mods'/Path(core['jar']).name)==core['sha256'] for p in [e,s]) and cold['passed'] and cold['sha256']==core['sha256']
for k in ['shared_static_cabin_audio','outside_locational_audio_without_duplicate_cabin','personal_volume_scales_only_radio','strict_24m_range_and_fetch_shutdown','both_shared_presets','resource_reload_recovers_engine_and_keeps_radio','station_off_releases_sources']:assert a[k],k
for k in ['skat_bridge_radio_button','skat_mute_releases_source','skat_unmute_resumes','skat_radio_during_continuous_drive','forward_never_released_between_cruise_and_both_turns','actual_v6_toxin_native_propulsion']:assert b[k],k
assert a['first_preset_nonzero_pcm']>=48000 and a['second_preset_nonzero_pcm']>=48000 and b['skat_shared_preset1_nonzero']>=48000 and b['skat_shared_preset2_nonzero']>=48000 and a['skat_narrow_gui_width']<=420
assert b['continuous_forward_right_yaw_degrees']<-17 and b['continuous_forward_left_yaw_degrees']>17 and b['maximum_tilt_degrees']<20 and 10<b['peak_mps']<14.6
old=root/'.verification/vehicle-audio-release/client/mods/erezcraft-client-ui-0.4.0.jar'
with zipfile.ZipFile(old) as x,zipfile.ZipFile(ui) as y:
 for n in x.namelist():
  if n.endswith('.class') and ('/vehicle/' in n or '/mixin/' in n) and '/SkatDashboard' not in n:assert x.read(n)==y.read(n),'Previously verified UI scope changed: '+n
owner=Path(load(root/'.verification/settings-audio-r1/owner-path.json')['instance'])
sound=lambda p:{l.partition(':')[0]:l.partition(':')[2] for l in p.read_text('utf8').splitlines() if l.startswith('sound')}
for p in [e,s]:assert sha(owner/'options.txt')==load(p/'inherited-settings.json')['owner_options_sha256'] and sound(owner/'options.txt')==sound(p/'options.txt')
settings=dict(passed=True,audio_survived_native_client=True,owner_source_sha256_unchanged=True,sound_keys=len(sound(owner/'options.txt')),owner_options_written=False)
baseline=load(root/'docs/verification/VEHICLE_AUDIO.json');voice=load(root/'.verification/vehicle-audio-r1/voice-filter-fleet/proof.json');assert voice['passed']
proof={**a,**fe,'controls_byte_identical_to_comparative_test':True,'skat':{k:v for k,v in b.items() if k!='trace'},'baseline_140_continuous_turn':{k:v for k,v in load(root/'.verification/vehicle-native-skat-r1/vehicle-validation.json').items() if k not in ['trace','shutdown_settle']},'weak_turn_141':{k:v for k,v in load(root/'.verification/vehicle-native-skat-r2/vehicle-validation.json').items() if k not in ['trace','shutdown_settle']},'scope':'Full integrated native clients and dedicated cold persistence; not ten-player capacity or reproduction of every reported network-only refusal.'}
for name,d in [('native.json',proof),('settings.json',settings)]: (stage/name).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n','utf8')
out=dict(native=proof,settings=settings,cold_save=cold,core=core,previous_audio_report='VEHICLE_AUDIO.json',voice_filter=voice,decoder=baseline['decoder'])
(root/'docs/verification/FLEET_RADIO.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n','utf8')
print(json.dumps(dict(passed=True,ui_sha256=sha(ui),core_sha256=core['sha256'],right=b['continuous_forward_right_yaw_degrees'],left=b['continuous_forward_left_yaw_degrees'])))
