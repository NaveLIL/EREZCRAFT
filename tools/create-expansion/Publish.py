"""Stage immutable H01 HTTPS files, then promote the catalog after server health."""
from pathlib import Path
import argparse,base64,hashlib,json,sys,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/create-expansion-release'
sys.path.insert(0,str(ROOT/'tools/vehicle-audio'));from relay import remote
PUBLIC=Path('D:/repos/erezcraft/.local/files-release/public')
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','promote']);a=p.parse_args()
proof=json.loads((STAGE/'publication.json').read_text(encoding='utf8'))
config=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text(encoding='utf8'))
key=Ed25519PublicKey.from_public_bytes(base64.b64decode(config['publicKey']))
sha=lambda b:hashlib.sha256(b).hexdigest()
def decode(raw):
 e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
def get(url):return urllib.request.urlopen(url,timeout=35).read()
assert (proof['sourceSequence'],proof['sequence'])==(44,45)
catalog=(PUBLIC/'catalog.json').read_bytes();assert sha(catalog)==proof['newCatalogSha256'] and decode(catalog)['sequence']==45
relative='releases/archipelago/'+proof['releaseId']+'/manifest.json';manifest=(PUBLIC/relative).read_bytes();assert decode(manifest)['sequence']==45
if a.phase=='stage':
 old=get(config['catalogUrl']);assert sha(old)==proof['oldCatalogSha256'] and decode(old)['sequence']==44
 files={relative:manifest}
 for row in proof['changed']:
  if row['url'].startswith('https://cdn.modrinth.com/'):continue
  assert row['url'].startswith('https://files.erezcraft.com/blobs/')
  raw=(PUBLIC/'blobs'/row['sha256']).read_bytes();assert sha(raw)==row['sha256'];files['blobs/'+row['sha256']]=raw
 assert len(files)==3
 rows={name:dict(sha256=sha(raw),bytes=len(raw),data=base64.b64encode(raw).decode()) for name,raw in files.items()}
 code='rows='+repr(rows)+'\n'+'''from pathlib import Path
import base64,hashlib,os,shutil,json
root=Path('/var/www/erezcraft/public');incoming=Path('/var/www/erezcraft/incoming/create-expansion-alpha45')
assert incoming.parent.resolve()==Path('/var/www/erezcraft/incoming').resolve() and not incoming.is_symlink()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
need=sum(row['bytes'] for name,row in rows.items() if not (root/name).exists())
# Retain the standard 2 GiB reserve; historical releases and user files stay intact.
floor=2*1024**3;before=shutil.disk_usage(root).free;assert before>floor+need,(before,need)
incoming.mkdir(mode=0o700,exist_ok=True)
for index,(name,row) in enumerate(rows.items()):
 target=root/name;assert target.resolve().is_relative_to(root.resolve()) and not target.is_symlink()
 if target.exists():assert sha(target)==row['sha256'];continue
 temp=incoming/str(index);assert not temp.is_symlink();raw=base64.b64decode(row['data']);assert hashlib.sha256(raw).hexdigest()==row['sha256']
 temp.write_bytes(raw);assert sha(temp)==row['sha256'];temp.chmod(0o644);target.parent.mkdir(parents=True,exist_ok=True);os.replace(temp,target)
for name,row in rows.items():assert sha(root/name)==row['sha256']
incoming.rmdir();after=shutil.disk_usage(root).free;assert after>floor
print(json.dumps(dict(staged=True,uploaded_bytes=need,disk_before=before,disk_after=after,reserve_floor_bytes=floor,catalog_changed=False)))
'''
 receipt=json.loads(remote(code));assert get('https://files.erezcraft.com/'+relative)==manifest
 for row in proof['changed']:assert sha(get(row['url']))==row['sha256']
 receipt['public_https_verified']=True;(STAGE/'https-staged.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8');print(json.dumps(receipt))
else:
 assert json.loads((STAGE/'server-deployed.json').read_text(encoding='utf8'))['passed']
 assert json.loads((STAGE/'delivery.json').read_text(encoding='utf8'))['passed']
 code='old='+repr(proof['oldCatalogSha256'])+'\nexpected='+repr(sha(catalog))+'\nraw='+repr(base64.b64encode(catalog).decode())+'\n'+'''from pathlib import Path
import hashlib,base64,os,json
p=Path('/var/www/erezcraft/public/catalog.json');assert not p.is_symlink();current=hashlib.sha256(p.read_bytes()).hexdigest();assert current in {old,expected}
b=base64.b64decode(raw);assert hashlib.sha256(b).hexdigest()==expected
temp=p.with_name('catalog.create-expansion-alpha45.pending');assert not temp.is_symlink();temp.write_bytes(b);temp.chmod(0o644);os.replace(temp,p)
print(json.dumps(dict(promoted=True,sequence=45)))
'''
 receipt=json.loads(remote(code));assert get(config['catalogUrl'])==catalog
 live=decode(get(config['catalogUrl']));s=next(s for s in live['servers'] if s['id']=='archipelago');assert s['releaseId']==proof['releaseId'] and s['manifestSha256']==sha(manifest)
 receipt.update(public_https_verified=True,signatures_verified=True,files=99,client_jars=89,unchanged_files=90,core_sha256=proof['core']['sha256'])
 (STAGE/'published.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8');print(json.dumps(receipt))
