"""Bind real-server continuity, bounded-buffer checks and cold acceptance to frozen bytes."""
from pathlib import Path
import subprocess,json,zipfile,hashlib
root=Path(__file__).resolve().parents[2];stage=root/'.verification/radio-continuity-release';probe=root/'.verification/radio-continuity-r1'
load=lambda p:json.loads(p.read_text('utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
core=load(stage/'core.json');cold=load(stage/'dedicated-cold.json');relay=load(probe/'relay.json')
assert cold['passed'] and cold['sha256']==core['sha256'] and relay['passed']
stations=[load(probe/('relay-station'+str(n)+'.json')) for n in [1,2]]
for s in stations:assert s['seconds']>=120 and s['connections']==1 and s['steadyUnderflows']==s['underflows']==0 and s['nonzeroFrames']>s['frames']*.9 and s['maximumBufferedBytes']<=264600
r=subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/java.exe'),'-cp',str(probe/'probe-candidate.jar')+';'+str(probe/'jlayer-1.0.1.jar'),'pro.erez.interstice.vehicle.RadioBufferCheck'],capture_output=True,text=True,check=True)
component=json.loads(r.stdout);assert component['passed'];(stage/'component.json').write_text(json.dumps(component,indent=2)+'\n','utf8')
with zipfile.ZipFile(core['jar']) as candidate,zipfile.ZipFile(root/'.verification/fleet-radio-release/interstice-0.7.0-preview.143-fleet-radio.jar') as base,zipfile.ZipFile(probe/'probe-candidate.jar') as measured:
 assert set(candidate.namelist())==set(base.namelist())
 changed=[n for n in base.namelist() if base.read(n)!=candidate.read(n)]
 assert set(changed)=={'META-INF/neoforge.mods.toml','pro/erez/interstice/vehicle/RadioBuffer.class','pro/erez/interstice/vehicle/VehicleRadio.class'}
 assert measured.read('pro/erez/interstice/vehicle/RadioBuffer.class')==candidate.read('pro/erez/interstice/vehicle/RadioBuffer.class')
owner=Path(load(root/'.verification/settings-audio-r1/owner-path.json')['instance'])
baseline=json.loads((probe/'diagnostic.txt').read_text('utf8').splitlines()[0])
proof=dict(passed=True,core=core,original_main_server_20s=baseline,actual_main_container_120s=stations,component=component,cold=cold,relay=relay,changed_entries=changed,owner_options_written=False,owner_options_sha256_at_acceptance=sha(owner/'options.txt'),ui_and_svc_channels_encoder_and_packets_byte_identical=True,native_client_repeated=False,scope='Real server upstream continuity and frozen decoder; unchanged SVC transport retains alpha39 native acceptance. Human listening on production remains the final subjective check.')
(stage/'acceptance.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print('FROZEN_CONTINUITY_ACCEPTED')
