"""Bind SK05's narrow artifact to successful create/cold native and dedicated evidence."""
from pathlib import Path
import json,zipfile,hashlib
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-usability-release';profile=ROOT/'.verification/skat-usability-native-r2/studioSkat'
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'));sha=lambda b:hashlib.sha256(b).hexdigest()
info=load(STAGE/'input.json');native={n:load(profile/('skat-'+n+'.json')) for n in ['usability','usability-reload']}
for n,r in native.items():
    assert r['passed'] and r['process_exit_code']==0 and r['dh_loaded'] and not r['owner_profile_used'] and r['version']==info['mod_version']
    assert r['cargo_containers']==26 and r['cargo_slots']==1404 and r['structure_cells_checked']==1512
    u=r['usability'];assert u['passed']
    for k in ['vanilla_crafting_packet_result','vanilla_stonecutting_packet_result','vanilla_repair_packet_result','visible_intake_opens_original_bunker','coal_real_menu_transfer_12','deck_crate_front_face_works','cabin_control_works','hold_control_works',*[f'loading_port_{i}' for i in range(4)]]:assert u[k],k
first,cold=native.values();assert first['inventory_ids']==cold['inventory_ids'] and first['ship_uuid']==cold['ship_uuid']
assert first['usability']['legacy_refit_preserves_foreign_block'] and cold['usability']['cold_reload'] and cold['usability']['real_workshop_aisle_walk'] and cold['usability']['fuel_actual_hover_target']
dedicated=load(STAGE/'dedicated-cold.json');assert dedicated['passed'] and dedicated['jar_sha256']==info['jar_sha256']
with zipfile.ZipFile(info['jar']) as z:
    for n,h in info['class_sha256'].items():assert sha(z.read(n))==h==sha((ROOT/'build/classes/java/main'/n).read_bytes())
    assert z.read('data/interstice/skat/sk03.json')==(ROOT/'src/main/resources/data/interstice/skat/sk03.json').read_bytes()
screens=[]
for name in ['workshop','fuel-location','fuel-bunker','cargo-loading','workbench','stonecutter','grindstone']:
    path=profile/'screenshots'/('skat-sk05-'+name+'.png');assert path.is_file();screens.append(dict(name=name,path=str(path),sha256=sha(path.read_bytes())))
result={**info,'native':{n:dict(path=str(profile/('skat-'+n+'.json')),sha256=sha((profile/('skat-'+n+'.json')).read_bytes()),proof=r) for n,r in native.items()},'dedicated':dedicated,'screenshots':screens,'visual_gate_passed':True,'limits':['Controlled disposable native scene with DH, not multiplayer crew or ten-player capacity acceptance.','Published delta retains unchanged Skat physics and Eitan camera classes from alpha.33.']}
(STAGE/'native.json').write_text(json.dumps(result,indent=2)+'\n')
(ROOT/'docs/verification/SKAT_USABILITY.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(dict(passed=True,jar_sha256=info['jar_sha256'],cold_inventory_ids=26,slot_count=1404,screenshots=len(screens))))
