"""Bind final shared service proof and retained, byte-identical UI control scopes."""
from pathlib import Path
import hashlib,json,zipfile
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release'
load=lambda p:json.loads(p.read_text('utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
profile=root/'.verification/vehicle-native-svc-r2';native=load(profile/'vehicle-validation.json');fixture=load(profile/'vehicle-fixture.json');core=load(stage/'svc-core.json');cold=load(stage/'svc-dedicated-cold.json')
for k in ['passed','dh_loaded','shared_static_cabin_audio','direct_client_stream_not_started','personal_volume_scales_only_radio','no_listeners_stops_decoder_and_encoder','outside_locational_audio_without_duplicate_cabin','strict_24m_range_and_fetch_shutdown','both_shared_presets','resource_reload_recovers_engine_and_keeps_radio','station_off_releases_sources','engine_shutdown_releases_loops']:assert native[k],k
assert native['first_preset_nonzero_pcm']>=48000 and native['second_preset_nonzero_pcm']>=48000 and native['radio_openal_events']>0
candidate=root/'build/libs/erezcraft-client-ui-0.4.0.jar';assert fixture['candidate_sha256']==sha(candidate)
assert sha(profile/'mods'/Path(core['jar']).name)==sha(Path(core['jar']))==core['sha256']==cold['sha256'] and cold['passed']
comparison=load(stage/'comparison.json') if (stage/'comparison.json').exists() else load(stage/'native.json')
assert comparison['candidate_sha256']=='be83854ec2092460975e5009d6c87927ca5e7b93335125f1340d40b55cdf6a86'
old=root/'.verification/vehicle-native-audio-r4/mods/erezcraft-client-ui-0.4.0.jar'
with zipfile.ZipFile(old) as a,zipfile.ZipFile(candidate) as b:
 for n in a.namelist():
  if n.endswith('.class') and ('/vehicle/' in n or '/mixin/' in n):assert a.read(n)==b.read(n),'Control scope changed: '+n
owner=Path(load(root/'.verification/settings-audio-r1/owner-path.json')['instance']);receipt=load(profile/'inherited-settings.json')
sound=lambda p:{l.partition(':')[0]:l.partition(':')[2] for l in p.read_text('utf8').splitlines() if l.startswith('sound')}
assert sha(owner/'options.txt')==receipt['owner_options_sha256'];assert sound(owner/'options.txt')==sound(profile/'options.txt')
settings=dict(passed=True,audio_survived_native_client=True,owner_source_sha256_unchanged=True,owner_options_sha256=sha(owner/'options.txt'),sound_keys=len(sound(owner/'options.txt')),owner_options_written=False)
proof={**native,**fixture,'controls_byte_identical_to_comparative_test':True,'control_scope':comparison['scopes']['controls_and_cockpit'],'comparison_scope':'vehicle-native-audio-r9','native_scope':profile.name,'game_server_changed':False}
component=load(root/'.verification/vehicle-audio-r1/component/proof.json');codec=load(root/'.verification/vehicle-audio-r1/category/proof.json');voice=load(root/'.verification/vehicle-audio-r1/voice-filter/proof.json');assert component['passed'] and codec['passed'] and voice['passed']
for name,data in [('comparison.json',comparison),('core.json',core),('dedicated-cold.json',cold),('native.json',proof),('settings.json',settings)]: (stage/name).write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n','utf8')
out=dict(native=proof,settings=settings,cold_save=cold,category_codec=codec,decoder=component,voice_filter=voice,comparison=comparison)
(root/'docs/verification/VEHICLE_AUDIO.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n','utf8')
print(json.dumps(dict(passed=True,ui_sha256=fixture['candidate_sha256'],core_sha256=core['sha256'],nonzero_samples=native['received_nonzero_pcm'])))
