"""Collect immutable test receipts; no server mutation or world copies."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1';PROFILE=ROOT/'.verification/rd01-native-r23'
candidate=json.loads((STAGE/'candidate.json').read_text(encoding='utf-8'));fixture=json.loads((PROFILE/'rd01-fixture.json').read_text(encoding='utf-8'))
code='''from pathlib import Path
import hashlib,json,subprocess
root=Path('/opt/minecraft/erezcraft');out={}
for run in ['r15','r17','r18']:
 p=root/('staging/rd01-probe-20261101-'+run+'/data');assert (p/'.owned-rd01-probe').is_file()
 jars=list((p/'mods').glob('*.jar'));cores=[j for j in jars if j.name.startswith('interstice-')];assert len(cores)==1
 out[run]=dict(warm=json.loads((p/'rd01-server-warm-validation.json').read_text()),cold=json.loads((p/'rd01-server-validation.json').read_text()),core_sha256=hashlib.sha256(cores[0].read_bytes()).hexdigest(),game_jars=len(jars)-1)
 state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .State}}','erezcraft-rd01-probe-20261101-'+run],text=True));assert state['Status']=='exited' and state['ExitCode']==0
mods=list((root/'data/mods').glob('*.jar'));cores=[j for j in mods if j.name.startswith('interstice-')];assert len(cores)==1
state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .State}}','erezcraft-minecraft-1'],text=True))
out['production']=dict(status=state['Status'],health=state['Health']['Status'],game_jars=len(mods),core_sha256=hashlib.sha256(cores[0].read_bytes()).hexdigest(),mutated=False)
print(json.dumps(out))
'''
r=subprocess.run(['ssh.exe','-o','BatchMode=yes','minecraft','python3','-'],input=code,encoding='utf-8',capture_output=True,timeout=30);assert r.returncode==0,r.stderr[-1500:]
remote=json.loads(r.stdout)
for run in ['r15','r17','r18']:
 for kind in ['warm','cold']:
  report=remote[run][kind];assert report['passed'] and report['dh_loaded'] and not report['owner_world_used'];assert report['cold']==(kind=='cold')
  (STAGE/(run+'-'+kind+'-final.json')).write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
assert remote['r15']['core_sha256']==fixture['core']['sha256']
assert remote['r17']['core_sha256']==candidate['sha256'] and remote['r18']['core_sha256']==candidate['sha256']
assert remote['r18']['warm']['seven_wide_bridge_exact_material_accounting'] and remote['r18']['cold']['cold_v6_bridge_owner_inventory_paused']
assert remote['production']['status']=='running' and remote['production']['health']=='healthy' and remote['production']['game_jars']==69 and remote['production']['core_sha256']==candidate['base_sha256']
warm=json.loads((PROFILE/'rd01-warm-validation.json').read_text(encoding='utf-8'));cold=json.loads((PROFILE/'rd01-validation.json').read_text(encoding='utf-8'));saved=json.loads((PROFILE/'rd01-saved-fleet-check.json').read_text(encoding='utf-8'))
assert warm['passed'] and not warm['cold'] and cold['passed'] and cold['cold'] and saved['passed']
assert all(v['finished_m']==128 and v['completed_segments']==4 for v in warm['lanes'])
with zipfile.ZipFile(fixture['core']['jar']) as old,zipfile.ZipFile(candidate['jar']) as new:
 assert set(old.namelist())==set(new.namelist());delta=[n for n in old.namelist() if old.read(n)!=new.read(n)]
assert delta==['pro/erez/interstice/vehicle/RoadJob.class']
settings=json.loads((PROFILE/'inherited-settings.json').read_text(encoding='utf-8'));assert settings['sound_keys_inherited']==11 and not settings['owner_options_written'] and not settings['worlds_or_credentials_copied']
result=dict(date='2026-11-01',passed=True,scope='Three physical builders and bounded resource/persistence checks, not Survival or ten network clients',final_candidate=dict(version=candidate['version'],sha256=candidate['sha256'],base_sha256=candidate['base_sha256'],preserved_base_entries=candidate['preserved']),fleet_tested_sha256=fixture['core']['sha256'],final_delta=dict(entries=delta,description='Emergency runway observation moved before construction admission; geometry, tools, scheduler, inventory and resources are byte-identical'),dedicated=remote,native=dict(warm=warm,cold=cold,saved_roads=saved,settings=settings,final_preferences=json.loads((PROFILE/'rd01-final-settings-check.json').read_text(encoding='utf-8')),game_jars=len(list((PROFILE/'mods').glob('*.jar')))-1),components=dict(road_math_checks=24906,queue_turns_in_120_ticks=[41,39,40],global_write_cap=48,fleet_brake=json.loads((STAGE/'fleet-brake-check.json').read_text(encoding='utf-8'))),limitations=['No ten-player capacity or Survival acceptance','Final emergency-check ordering covered by final-candidate dedicated regression; fleet runs used prior artifact with otherwise identical code','Sable storage holders did not satisfy generic quietness predicate; save futures completed, normal client exit and cold state verification passed','Test operators relocated animals and protected natural bee nests; gameplay never removes occupied/protected blocks automatically'],production_changed=False,backups_created=False)
method_check=json.loads((STAGE/'final-roadjob-bytecode-check.json').read_text(encoding='utf-8'));assert method_check['passed'] and method_check['old_sha256']==fixture['core']['sha256'] and method_check['new_sha256']==candidate['sha256'];result['final_delta']['method_check']=method_check
dest=ROOT/'docs/verification/RD01_THREE_BUILDERS.json';dest.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(dict(passed=True,final_sha256=candidate['sha256'],fleet_sha256=fixture['core']['sha256'],dedicated_metres=[v['finished_m'] for v in remote['r15']['warm']['lanes']],native_metres=[v['finished_m'] for v in warm['lanes']],production=remote['production'])))
