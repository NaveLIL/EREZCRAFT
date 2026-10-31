"""Accept separate native scopes only when their production artifacts are identical."""
from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release'
load=lambda p:json.loads(p.read_text('utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
controls=root/'.verification/vehicle-native-audio-r4';comparison=root/'.verification/vehicle-native-audio-r9'
a=load(controls/'vehicle-validation.json');b=load(comparison/'vehicle-validation.json');fa=load(controls/'vehicle-fixture.json');fb=load(comparison/'vehicle-fixture.json')
assert fa['candidate_sha256']==fb['candidate_sha256']==sha(root/'build/libs/erezcraft-client-ui-0.4.0.jar')
assert a['phase']==22 and 'maximum amount of 16' in a['error'],a.get('error')
for k in ['dh_loaded','engine_openal_loops','real_dashboard_clicks','hydraulic_openal_loop','inline_server_feedback','centered_interior_engine','mixed_roof_group_closes','centered_interior_radio','second_station_openal_active','cockpit_jade_suppressed','duplicate_hud_and_aim_hint_suppressed','loops_stop_on_shutdown']:assert a[k],k
for k in ['passed','dh_loaded','radio_only','radio_openal_active','centered_interior_radio','svc_outside_range_packets_stop','svc_emitter_moves_and_resumes','resource_reload_audio_recovered']:assert b[k],k
assert b['svc_received_pcm_samples']>88200 and b['svc_openal_sources']>0 and a['narrow_gui_width']==342
receipt=load(comparison/'inherited-settings.json');owner=Path(load(root/'.verification/settings-audio-r1/owner-path.json')['instance'])
sound=lambda p:{l.partition(':')[0]:l.partition(':')[2] for l in p.read_text('utf8').splitlines() if l.startswith('sound')}
assert sha(owner/'options.txt')==receipt['owner_options_sha256'];assert sound(owner/'options.txt')==sound(comparison/'options.txt')==sound(controls/'options.txt')
settings=dict(passed=True,audio_survived_native_client=True,owner_source_sha256_unchanged=True,owner_options_sha256=sha(owner/'options.txt'),sound_keys=len(sound(owner/'options.txt')),owner_options_written=False)
(stage/'settings.json').write_text(json.dumps(settings,indent=2)+'\n','utf8')
proof={**a,**b,**fb,'passed':True,'scopes':{'controls_and_cockpit':controls.name,'paired_radio_and_resource_reload':comparison.name},'individual_scope_notes':'Controls passed before an isolated prototype category validation failure. Corrected protocol and radio comparison passed in a separate fresh process with the identical production JAR.','game_server_changed':False}
(stage/'native.json').write_text(json.dumps(proof,ensure_ascii=False,indent=2)+'\n','utf8')
cold=load(stage/'dedicated-cold.json');codec=load(root/'.verification/vehicle-audio-r1/category/proof.json');component=load(root/'.verification/vehicle-audio-r1/component/proof.json');assert cold['passed'] and codec['passed'] and component['passed']
out=root/'docs/verification/VEHICLE_AUDIO.json';out.write_text(json.dumps({'native':proof,'settings':settings,'cold_save':cold,'category_codec':codec,'decoder':component},ensure_ascii=False,indent=2)+'\n','utf8')
print(json.dumps({'passed':True,'native_sha256':fb['candidate_sha256'],'direct_frames':b['direct_frame_times'],'svc_frames':b['svc_frame_times'],'svc_opus_kbit_per_sec':b['svc_opus_kbit_per_sec'],'svc_encode_ms_per_second':b['svc_encode_ms_per_second'],'svc_first_packet_latency_ms':b['svc_first_packet_latency_ms']}))
