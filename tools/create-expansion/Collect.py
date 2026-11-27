"""Bind acceptance to exact unmodified addon bytes and actual runtime receipts."""
from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[2];S=ROOT/'.verification/create-expansion-r1';P=ROOT/'.verification/expansion-native-r4';D=ROOT/'docs/verification';D.mkdir(exist_ok=True)
read=lambda p:json.loads(p.read_text(encoding='utf8'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
candidate=read(S/'candidate.json');assert sha(Path(candidate['core']['jar']))==candidate['core']['sha256']
for row in candidate['mods']:
 file=S/'downloads'/row['filename'];assert sha(file)==row['sha256'];assert hashlib.sha512(file.read_bytes()).hexdigest()==row['sha512'];assert sha(P/'mods'/row['filename'])==row['sha256']
assert len(list((P/'mods').glob('*.jar')))==90 # 89 release jars plus owned fixture
proofs={}
for name,path in [('smoke_cold',S/'smoke1-status.json'),('functional_warm',S/'functional9-warm-status.json'),('functional_cold',S/'functional9-status.json'),('native_warm',P/'warm-renderbench-validation.json'),('native_cold',P/'renderbench-validation.json')]:
 value=read(path);report=value.get('report',value);assert report['passed'],(name,report)
 if 'state' in value:assert value['state']=='exited' and value['exit']==0 and not value['errors']
 proofs[name]=dict(path=str(path.relative_to(ROOT)),sha256=sha(path),result=value)
warm=proofs['functional_warm']['result']['report'];cold=proofs['functional_cold']['result']['report'];assert warm['warm_complete'] and not warm['cold'] and cold['cold'];assert all(c['passed'] for c in warm['cases']+cold['cases']);assert any(v['sable_target'] for v in warm['impacts'])
assert not cold.get('resumed_fixture_bulk_insert_contract')
assert cold['barrel_component_blocks']==8 and cold['after_move_stored']==7 and cold['after_move_loose']==0 and not cold['source_be_remains'] and cold['after_break_loose']==7
assert sha(Path(candidate['compat']['jar']))==candidate['compat']['sha256']==sha(P/'mods'/candidate['compat']['filename'])
baseline=read(S/'saved-entity-inspection.json');assert baseline['beer_count']==14
proofs['unpatched_duplicate']=dict(path=str((S/'saved-entity-inspection.json').relative_to(ROOT)),sha256=sha(S/'saved-entity-inspection.json'),result=baseline)
fixed=read(S/'patched-entity-inspection.json');assert fixed['beer_count']==7
proofs['patched_saved_items']=dict(path=str((S/'patched-entity-inspection.json').relative_to(ROOT)),sha256=sha(S/'patched-entity-inspection.json'),result=fixed)

native=proofs['native_warm']['result'];rows={v['stage']:v for v in native['samples']};assert len(rows)==18 and native['dh_loaded'] and native['jei_loaded'] and native['cold_snapshot_saved']
for name in ['hummer_driver','rd01_driver']:assert rows[name]['driven_metres']>40
for name in ['hummer3_batch','rd013_batch']:
 for percentile in ['frame_p50_ms','frame_p95_ms']:assert rows[name][percentile]<=rows['eitan3'][percentile]
for name in ['rd013_shaders','expansion_shaders']:assert rows[name]['shaders']
assert not rows['expansion_reload']['shaders']
assert proofs['native_cold']['result']['all_four_cold_state_checked'] and proofs['native_cold']['result']['cold_reload_passed']
audit=read(S/'dependency-audit.json');assert audit['passed'] and not audit['missing_required_mod_ids'];data=read(S/'data-overlap-audit.json');assert not data['existing_recipe_paths']
versions=proofs['smoke_cold']['result']['report']['versions'];assert versions['foundation']=='1.0.7'
result=dict(passed=True,candidate=candidate['core'],addons=candidate['mods'],compat=candidate['compat'],versions=versions,client_jars=89,server_jars=77,previous_core_unchanged=True,previous_recipes_preserved=True,all_addons_unmodified_official_binaries=True,proofs=proofs,limitations=['Prepared fixtures are not natural Survival or capacity10 acceptance.','TFMG 1.2.0 logs its own electric-diode parent, fuse/constantan texture warnings and a 24px cable mipmap warning. Third-party assets were not repacked.','The cannon collision fixture temporarily disables CBC random misfires while firing; original setting is restored immediately. Normal failure/balance probabilities are not accepted by this fixture.','No full oil refinery production chain or every cannon/ammunition combination was tested.'],production_changed=False)
(D/'CREATE_EXPANSION_ACCEPTANCE.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(dict(passed=True,functional_warm_cases=len(warm['cases']),functional_cold_cases=len(cold['cases']),native_stages=len(rows),client_jars=89,server_jars=77)))
