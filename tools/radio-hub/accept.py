"""Bind the new UI to actual native clients and direct TLS playback receipts."""
from pathlib import Path
import json,zipfile,hashlib
root=Path(__file__).resolve().parents[2];data=root/'.verification/direct-radio-r1';stage=root/'.verification/direct-radio-release';stage.mkdir(exist_ok=True)
load=lambda p:json.loads(p.read_text('utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
e=root/'.verification/vehicle-native-svc-direct-r1';s=root/'.verification/vehicle-native-skat-direct-r1'
native=load(e/'vehicle-validation.json');skat=load(s/'vehicle-validation.json');candidate=root/'build/libs/erezcraft-client-ui-0.5.0.jar';digest=sha(candidate)
assert native['passed'] and skat['passed'] and native['dh_loaded'] and skat['dh_loaded']
assert native['maximum_home_station_decoders']==0 and skat['home_decoders']==0
for p in [e,s]:assert load(p/'vehicle-fixture.json')['candidate_sha256']==digest and sha(p/'mods'/candidate.name)==digest
for key in ['direct_static_cabin_audio','direct_vps_stream_started','outside_locational_audio_without_duplicate_cabin','personal_volume_scales_only_radio','strict_24m_range_and_fetch_shutdown','both_shared_presets','resource_reload_recovers_engine_and_keeps_radio','station_off_releases_sources']:assert native[key],key
assert skat['direct_radio_during_drive'] and skat['skat_shared_preset1_nonzero']>48000 and skat['skat_shared_preset2_nonzero']>48000
wire=[load(data/('direct-station'+str(n)+'.json')) for n in [1,2]]
for w in wire:assert w['seconds']>=120 and w['underflows']==w['lateFrames']==0 and w['connections']==1 and w['nonzeroSamples']>48000
assert wire[0]['paired'] and wire[0]['pairedUnderflows']==wire[0]['pairedLate']==wire[0]['pairedSequenceSkew']==0
listeners=load(data/'load-listeners.json');resources=load(data/'load-vps.json');assert listeners['passed'] and len(listeners['listeners'])==10 and resources['health']['clients']>=10
assert len(resources['health']['stations'])==2 and all(x['input_connections']==1 and x['input_underflows']==x['late_frames']==0 for x in resources['health']['stations'])
voice=load(root/'.verification/vehicle-audio-r1/voice-filter-direct/proof.json');assert voice['passed']
allowed={'erezcraft-ui.mixins.json','META-INF/neoforge.mods.toml','assets/erezcraft_ui/lang/en_us.json','assets/erezcraft_ui/lang/ru_ru.json','pro/erez/clientui/mixin/SkatRadioObserverMixin.class'}
with zipfile.ZipFile(root/'.verification/radio-continuity-release/client/mods/erezcraft-client-ui-0.4.1.jar') as old,zipfile.ZipFile(candidate) as new:
 changed=[n for n in new.namelist() if n not in old.namelist() or old.read(n)!=new.read(n)]
 assert not set(old.namelist())-set(new.namelist())
 for n in changed:assert n in allowed or n.startswith('pro/erez/clientui/audio/DirectRadio') or n in {'pro/erez/clientui/audio/VehicleAudio.class','pro/erez/clientui/audio/VoiceRadioClient.class','pro/erez/clientui/audio/RadioScreen.class'},n
owner=Path(load(root/'.verification/settings-audio-r1/owner-path.json')['instance'])
sound=lambda p:{l.partition(':')[0]:l.partition(':')[2] for l in p.read_text('utf8').splitlines() if l.startswith('sound')}
for p in [e,s]:assert sound(p/'options.txt')==sound(owner/'options.txt')
proof=dict(passed=True,candidate=str(candidate),candidate_sha256=digest,native=native,skat=skat,wire=wire,listener_load=listeners,vps_resources=resources,voice_filter=voice,changed_entries=changed,core_unchanged=True,owner_profile_written=False,owner_sound_preferences_preserved=True,home_server_restarted=False,scope='Two full integrated clients with DH, actual VPS audio delivery and ten radio listeners; not ten Minecraft players or final owner listening.')
(stage/'acceptance.json').write_text(json.dumps(proof,ensure_ascii=False,indent=2)+'\n','utf8');print('DIRECT_RADIO_ACCEPTED',digest)
