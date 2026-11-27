"""Build only an owned candidate tree; no launcher state, user settings or worlds are edited."""
from pathlib import Path
import hashlib,json,os,shutil
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';base=R/'.verification/create-expansion-release/client';dest=S/'client';pins=json.loads((S/'candidate.json').read_text(encoding='utf8'))
marker=S/'.owned-social-client'
if dest.exists():assert marker.is_file()
else:dest.mkdir();marker.write_text('Disposable social candidate assembled from the exact alpha45 managed tree. No owner worlds or credentials.\n',encoding='utf8')
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert len(list((base/'mods').glob('*.jar')))==89
before={p.relative_to(base).as_posix():sha(p) for p in base.rglob('*') if p.is_file()}
def copy(src,to,immutable=False):
 to.parent.mkdir(parents=True,exist_ok=True)
 if to.exists() and sha(src)==sha(to):return
 if immutable and not to.exists():os.link(src,to)
 else:shutil.copyfile(src,to)
compact=json.loads((S/'compact-candidate.json').read_text(encoding='utf8'))
assert compact['all_assets_data_preserved'] and compact['all_server_vehicle_and_ship_classes_preserved']
assert json.loads((R/'.verification/social-native-r3/social-native-validation.json').read_text(encoding='utf8'))['passed']
old_core=next(rel for rel in before if rel.startswith('mods/interstice-'))
for rel in before:
 if rel!=old_core:copy(base/rel,dest/rel,(base/rel).suffix in ['.jar','.zip'])
obsolete=dest/old_core
if obsolete.exists():
 assert sha(obsolete)==before[old_core] and obsolete.resolve().is_relative_to(dest.resolve())
 obsolete.unlink()
core=Path(compact['jar']);assert sha(core)==compact['sha256']
copy(core,dest/'mods'/('interstice-'+compact['version']+'.jar'),True)
for row in pins['mods']:
 src=S/'downloads'/row['filename'];assert sha(src)==row['sha256'];copy(src,dest/'mods'/row['installed_filename'],True)
copy(S/'erez-social-0.1.0.jar',dest/'mods/erez-social-0.1.0.jar')
for src in (R/'integrations/social/config').rglob('*'):
 if src.is_file():copy(src,dest/'config'/src.relative_to(R/'integrations/social/config'))
pack=dest/'config/erezcraft-pack.json';marker_data=json.loads(pack.read_text(encoding='utf8'));marker_data.update(deliveryRelease=46,packVersion='0.1.0-alpha.46');pack.write_text(json.dumps(marker_data,indent=2)+'\n',encoding='utf8')
social=dest/'config/erez-social.json';config=json.loads(social.read_text(encoding='utf8'));config.update(packVersion='0.1.0-alpha.46');social.write_text(json.dumps(config,indent=2)+'\n',encoding='utf8')
assert before=={p.relative_to(base).as_posix():sha(p) for p in base.rglob('*') if p.is_file()}
assert len(list((dest/'mods').glob('*.jar')))==95
proof={'prepared':True,'runtime_verified':False,'base_sequence':45,'client_jars':95,'files':{p.relative_to(dest).as_posix():sha(p) for p in dest.rglob('*') if p.is_file()},'owner_worlds_or_credentials_copied':False,'base_unchanged':True}
(S/'client-candidate.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps({'client_jars':95,'managed_files':len(proof['files']),'base_unchanged':True,'worlds_copied':False}))
