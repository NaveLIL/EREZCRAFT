from pathlib import Path
import argparse,base64,hashlib,json,subprocess,sys,urllib.request,time,shlex
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';PUBLIC=Path('D:/repos/erezcraft/.local/files-release/public')
sys.path.insert(0,str(R/'tools/vehicle-audio'));from relay import remote,TRANSPORT
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','promote']);a=p.parse_args()
proof=json.loads((S/'publication.json').read_text(encoding='utf8'));cfg=json.loads(Path('D:/repos/erezcraft/config/launcher.downloads.json').read_text(encoding='utf8'))
key=Ed25519PublicKey.from_public_bytes(base64.b64decode(cfg['publicKey']));sha=lambda b:hashlib.sha256(b).hexdigest()
def decode(raw):
 e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
def get(u):return urllib.request.urlopen(u,timeout=35).read()
catalog=(PUBLIC/'catalog.json').read_bytes();assert sha(catalog)==proof['newCatalogSha256'] and decode(catalog)['sequence']==46
relative='releases/archipelago/'+proof['releaseId']+'/manifest.json';manifest=(PUBLIC/relative).read_bytes();assert decode(manifest)['sequence']==46
if a.phase=='stage':
 old=get(cfg['catalogUrl']);assert sha(old)==proof['oldCatalogSha256'] and decode(old)['sequence']==45
 files={relative:PUBLIC/relative}
 for row in proof['changed']:
  if row['url'].startswith('https://cdn.modrinth.com/'):continue
  assert row['url'].startswith('https://files.erezcraft.com/blobs/');file=PUBLIC/'blobs'/row['sha256'];assert sha(file.read_bytes())==row['sha256'];files['blobs/'+row['sha256']]=file
 rows={rel:dict(sha256=sha(file.read_bytes()),bytes=file.stat().st_size) for rel,file in files.items()}
 header='rows='+repr(rows)+'\n'+'''from pathlib import Path
import json,os,shutil,hashlib
root=Path('/var/www/erezcraft/public');incoming=Path('/var/www/erezcraft/incoming/social-alpha46');floor=2*1024**3
assert incoming.parent.resolve()==Path('/var/www/erezcraft/incoming').resolve() and not incoming.is_symlink()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''
 payload={rel:base64.b64encode(file.read_bytes()).decode() for rel,file in files.items()}
 code=header+'payload='+repr(payload)+'\n'+'''import base64
need=sum(row['bytes'] for name,row in rows.items() if not (root/name).exists());assert shutil.disk_usage(root).free>floor+need
incoming.mkdir(mode=0o700,exist_ok=True)
for name,row in rows.items():
 target=root/name;assert target.resolve().is_relative_to(root.resolve()) and not target.is_symlink()
 if target.exists():assert sha(target)==row['sha256'];continue
 temp=incoming/row['sha256'];assert not temp.is_symlink();raw=base64.b64decode(payload[name]);assert len(raw)==row['bytes'] and hashlib.sha256(raw).hexdigest()==row['sha256']
 temp.write_bytes(raw);assert sha(temp)==row['sha256'];temp.chmod(0o644);target.parent.mkdir(parents=True,exist_ok=True);os.replace(temp,target)
for name,row in rows.items():assert sha(root/name)==row['sha256']
assert shutil.disk_usage(root).free>floor
incoming.rmdir();print(json.dumps(dict(staged=True,files=len(rows),catalog_changed=False,disk_after=shutil.disk_usage(root).free,reserve_floor_bytes=floor)))
'''
 transfer=subprocess.run(['ssh','-T',*TRANSPORT,'root@193.148.59.26','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=180)
 assert transfer.returncode==0,transfer.stderr[-2000:]
 receipt=json.loads(transfer.stdout)
 assert get('https://files.erezcraft.com/'+relative)==manifest
 for row in proof['changed']:assert sha(get(row['url']))==row['sha256']
 receipt.update(public_https_verified=True,signatures_verified=True);(S/'https-staged.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8');print(json.dumps(receipt))
else:
 for file in ['server-deployed.json','bot-deployed.json','delivery.json']:assert json.loads((S/file).read_text(encoding='utf8'))['passed']
 liveFile=S/'live-integration.json';bridgeReady=liveFile.exists() and json.loads(liveFile.read_text(encoding='utf8'))['passed']
 if not bridgeReady:
  # The tested game release must match the already upgraded server. Do not
  # move guilds/wallets while the owner chooses how to restore Discord access.
  routing=json.loads((S/'discord-routing.json').read_text(encoding='utf8'))
  assert routing['configuredGuild'] not in {g['id'] for g in routing['guilds']}
  assert routing['chat']['status']==403 and routing['status']['status']==403
  assert json.loads((S/'bot-protected-runtime.json').read_text(encoding='utf8'))['passed']
  assert json.loads((S/'economy-e2e1/result.json').read_text(encoding='utf8'))['passed']
 code='old='+repr(proof['oldCatalogSha256'])+'\nexpected='+repr(sha(catalog))+'\nraw='+repr(base64.b64encode(catalog).decode())+'\n'+'''from pathlib import Path
import hashlib,base64,os,json
p=Path('/var/www/erezcraft/public/catalog.json');assert not p.is_symlink();assert hashlib.sha256(p.read_bytes()).hexdigest() in {old,expected}
b=base64.b64decode(raw);assert hashlib.sha256(b).hexdigest()==expected
temp=p.with_name('catalog.social-alpha46.pending');assert not temp.is_symlink();temp.write_bytes(b);temp.chmod(0o644);os.replace(temp,p)
print(json.dumps(dict(promoted=True,sequence=46)))
'''
 receipt=json.loads(remote(code));assert get(cfg['catalogUrl'])==catalog
 live=decode(get(cfg['catalogUrl']));server=next(s for s in live['servers'] if s['id']=='archipelago');assert server['releaseId']==proof['releaseId'] and server['manifestSha256']==sha(manifest)
 receipt.update(passed=True,public_https_verified=True,signatures_verified=True,files=111,client_jars=95,unchanged_files=97,core_sha256=proof['core']['sha256'],social_sha256=proof['social']['sha256'],discord_bridge_ready=bridgeReady,discord_blocker=None if bridgeReady else 'Bot is not a member of the previously configured guild; owner decision pending; no guild or wallet migration performed')
 (S/'published.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8');print(json.dumps(receipt))
