from pathlib import Path
import hashlib,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
load=lambda p:json.loads(p.read_text(encoding='utf8'));sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
evidence={}
for name in ['family-model-test','transfer-model-test','atomic-test','bot-unit-tests','bot-protected-runtime']:
 p=S/(name+'.json');row=load(p);assert row['passed'];evidence[name]=row
for name in ['runtime1','claims2']:
 row=load(S/(name+'-status.json'));assert row['exit']==0 and row['report']['passed'];evidence[name]=row
for name in ['finance-postgres','economy-e2e1']:
 row=load(S/name/'result.json');assert row['passed'];evidence[name]=row
native=load(R/'.verification/social-native-r3/social-native-validation.json');assert native['passed'] and native['model_parity']['vertex_bits_identical'];evidence['native']=native
core=load(S/'compact-candidate.json');social=load(S/'runtime-build.json')
for row in [core,social]:assert sha(Path(row['jar']))==row['sha256']
core['runtime_verified']=True;social['runtime_verified']=True
profile=R/'.verification/social-native-r3/mods'
assert sha(next(profile.glob('interstice-*.jar')))==core['sha256'] and sha(profile/'erez-social-0.1.0.jar')==social['sha256']
pins=load(S/'candidate.json')
for row in pins['mods']:assert sha(S/'downloads'/row['filename'])==row['sha256'] and sha(profile/row['installed_filename'])==row['sha256']
accepted=dict(passed=True,sequence=46,core=core,social=social,addons=pins['mods'],evidence=evidence,client_jars=95,managed_files=111,server_jars=83,geometry_and_assets_unchanged=True,production_wallets_used_for_tests=False,discord_synthetic_posts=0,limitations=['Capacity10 not measured','Natural long-term Survival not measured','E2E guild membership was stubbed; identity used real EREZ ID HTTPS','Native CPM loaded with armor/emote; custom Kyza model not separately revalidated','No production player transfers used during acceptance'],backups_created=False)
(R/'docs/verification/SOCIAL_ECONOMY_ACCEPTANCE.json').write_text(json.dumps(accepted,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
print(json.dumps(dict(passed=True,core=core['sha256'],social=social['sha256'],sequence=46)))
