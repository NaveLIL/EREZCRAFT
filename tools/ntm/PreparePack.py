"""Assemble an unsigned local candidate from the signed alpha46 files. Never publish it."""
from pathlib import Path
import argparse,base64,hashlib,json,os,shutil
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey

ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--name',default='client-candidate');p.add_argument('--vehicle-core',action='store_true');a=p.parse_args()
assert a.name.startswith('client-candidate') and a.name.replace('-','').isalnum()
profile=OUT/a.name;assert not profile.exists()
manifest=Path('D:/repos/erezcraft/.local/files-release/public/releases/archipelago/techmagic-0-1-0-alpha-46-social-economy/manifest.json').read_bytes()
envelope=json.loads(manifest);payload=base64.b64decode(envelope['payload']);base=json.loads(payload)
config=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text(encoding='utf-8'))
Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey'])).verify(base64.b64decode(envelope['signature']),payload)
assert base['sequence']==46 and len(base['files'])==111
source=ROOT/'.verification/social-economy-r1/client'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
profile.mkdir();(profile/'.owned-ntm-candidate').write_text('Unsigned local pack; no world, credentials, or personal settings.\n')
files={}
for row in base['files']:
    rel=row['path'];assert not rel.startswith(('saves/','world/')) and Path(rel).name!='options.txt'
    src=source/rel;assert src.stat().st_size==row['size'] and sha(src)==row['sha256'],rel
    dest=profile/rel;dest.parent.mkdir(parents=True,exist_ok=True)
    if src.suffix in ['.jar','.zip']:os.link(src,dest)
    else:shutil.copyfile(src,dest)
    files[rel]=row['sha256']
ntm=json.loads((OUT/'candidate.json').read_text());compat=json.loads((OUT/'compat-candidate.json').read_text());cw=json.loads((OUT/'colorwheel-candidate.json').read_text());cwf=next(f for f in cw['files'] if f['primary'])
core=None
if a.vehicle_core:
    core=json.loads((OUT/'vehicle-core-candidate.json').read_text());replacement=Path(core['jar']);assert sha(replacement)==core['sha256']
    old=next((profile/'mods').glob('interstice-*.jar'));assert sha(old)==core['base_sha256'];del files['mods/'+old.name];old.unlink()
    shutil.copyfile(replacement,profile/'mods'/replacement.name);files['mods/'+replacement.name]=core['sha256']
for file,digest in [(OUT/ntm['name'],ntm['sha256']),(Path(compat['jar']),compat['sha256']),(OUT/cwf['filename'],None)]:
    if digest:assert sha(file)==digest
    else:assert hashlib.sha512(file.read_bytes()).hexdigest()==cwf['hashes']['sha512']
    dest=profile/'mods'/file.name;shutil.copyfile(file,dest);files['mods/'+file.name]=sha(dest)
presets={'hbm-content.toml':'[foreign_mods]\nenabled=false\n','hbm-runtime.toml':'[explosions]\nmk5_algorithm=2\nmk5_millis_per_tick=8\nchunks_in_flight=8\nmax_threads=1\n'}
for name,data in presets.items():
    dest=profile/'config'/name;dest.write_text(data,encoding='utf-8');files['config/'+name]=sha(dest)
assert len(files)==116 and len(list((profile/'mods').glob('*.jar')))==98
receipt={'status':'unsigned local candidate; not installed or published','root':str(profile),'base_sequence':46,'base_files_preserved':110 if core else 111,'files':files,'client_jars':98,'owner_settings_written':False,'worlds_copied':False,'runtime_client_verified':False,'compat_sha256':compat['sha256'],'vehicle_core':core}
(OUT/(a.name.replace('client-','pack-')+'.json')).write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in receipt.items() if k!='files'}))
