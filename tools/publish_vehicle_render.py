"""Promote the client-only render delta after native and compatibility acceptance. Existing releases remain immutable."""
from pathlib import Path
import base64,hashlib,json,os,subprocess,time,urllib.request,uuid
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey

root=Path('D:/repos/erezcraft')
public=root/'.local/files-release/public'
stage=Path('D:/repos/Minecraft/EREZCRAFT/.verification/vehicle-render-final')
proof=json.loads((stage/'publication.json').read_text())
key=Ed25519PublicKey.from_public_bytes(base64.b64decode(json.loads((root/'config/launcher.downloads.json').read_text())['publicKey']))
def digest(b):return hashlib.sha256(b).hexdigest()
def decode(raw):
    envelope=json.loads(raw);payload=base64.b64decode(envelope['payload']);key.verify(base64.b64decode(envelope['signature']),payload);return json.loads(payload)
def get(url):return urllib.request.urlopen(url,timeout=30).read()
old=get('https://files.erezcraft.com/catalog.json');assert decode(old)['sequence']==proof['sourceSequence'] and digest(old)==proof['oldCatalogSha256']
catalog=(public/'catalog.json').read_bytes();assert digest(catalog)==proof['newCatalogSha256'] and decode(catalog)['sequence']==proof['sequence']
assert proof['sourceSequence']==32 and proof['sequence']==33
relative='releases/archipelago/'+proof['releaseId']+'/manifest.json'
manifest=(public/relative).read_bytes();m=decode(manifest);assert m['sequence']==proof['sequence'] and len(m['files'])==89
server=next(s for s in decode(catalog)['servers'] if s['id']=='archipelago');assert server['manifestSha256']==digest(manifest)
deployed=json.loads((stage/'server-compatible.json').read_text())
assert deployed['passed'] and deployed['server_classes_unchanged'] and deployed['server_jar_sha256']==json.loads((stage/'input.json').read_text())['base_jar_sha256']
files={relative:manifest,'catalog.json':catalog}
for row in proof['changed']:
    if not row['url'].startswith('https://files.erezcraft.com/blobs/'):continue
    blob=(public/'blobs'/row['sha256']).read_bytes();assert digest(blob)==row['sha256'];files['blobs/'+row['sha256']]=blob
assert len(files)==4 and sum(map(len,files.values()))<40*1024**2
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']
host='root@193.148.59.26';incoming='/var/www/erezcraft/incoming/vehicle-render-'+str(uuid.uuid4())
def ssh(code):
    result=transfer(['ssh','-T',*transport,host,'python3','-'],input=code.encode(),timeout=60)
    print(result.stdout.decode().strip())
def transfer(command,**options):
    for attempt in range(3):
        try:
            result=subprocess.run(command,capture_output=True,**options)
            if result.returncode==0:return result
            message=result.stderr.decode(errors='replace')[-1000:]
        except subprocess.TimeoutExpired:message='Owned file transfer timed out'
        if attempt==2:raise RuntimeError(message)
        print('Retrying owned transfer after transient connection failure:',message.strip(),flush=True);time.sleep(1)
hashes={}
for index,(relative_path,content) in enumerate(files.items()):
    hashes[relative_path]={'incoming':str(index),'sha256':digest(content),'data':base64.b64encode(content).decode('ascii')}
code='''from pathlib import Path
import base64,hashlib,os,shutil,sys
incoming=Path(INCOMING);root=Path('/var/www/erezcraft/public')
assert incoming.parent==Path('/var/www/erezcraft/incoming') and not incoming.is_symlink()
assert shutil.disk_usage(root).free>2*1024**3,'Preserve the VPS disk reserve'
rows=ROWS
current=hashlib.sha256((root/'catalog.json').read_bytes()).hexdigest()
if current==rows['catalog.json']['sha256']:
 for name,row in rows.items():assert hashlib.sha256((root/name).read_bytes()).hexdigest()==row['sha256']
 print('Exact Eitan release already promoted and verified');sys.exit(0)
assert current==OLDHASH,'Channel moved'
incoming.mkdir(mode=0o700)
for row in rows.values():
 data=base64.b64decode(row['data']);assert hashlib.sha256(data).hexdigest()==row['sha256']
 (incoming/row['incoming']).write_bytes(data)
for name,row in rows.items():
 p=incoming/row['incoming'];assert not p.is_symlink() and hashlib.sha256(p.read_bytes()).hexdigest()==row['sha256']
for name,row in rows.items():
 if name=='catalog.json':continue
 p=incoming/row['incoming'];target=root/name;assert target.is_relative_to(root) and not target.is_symlink()
 target.parent.mkdir(parents=True,exist_ok=True)
 if target.exists():assert hashlib.sha256(target.read_bytes()).hexdigest()==row['sha256'],'Immutable file differs'
 else:os.chmod(p,0o644);os.replace(p,target)
p=incoming/rows['catalog.json']['incoming'];os.chmod(p,0o644);os.replace(p,root/'catalog.json')
for row in rows.values():
 p=incoming/row['incoming']
 if p.exists():p.unlink()
incoming.rmdir()
print('Two verified blobs and immutable manifest promoted; signed catalog switched last')
'''
code=code.replace('INCOMING',repr(incoming)).replace('OLDHASH',repr(digest(old))).replace('ROWS',repr(hashes))
ssh(code)
assert get('https://files.erezcraft.com/catalog.json')==catalog
assert get('https://files.erezcraft.com/'+relative)==manifest
for row in proof['changed']:assert digest(get(row['url']))==row['sha256']
receipt={**proof,'public_https_verified':True,'signatures_verified':True,'uploaded_files':4,'uploaded_bytes':sum(map(len,files.values())),'game_server_restarted':False,'world_regenerated':False,'player_worlds_replaced':False}
(stage/'published.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
print('PUBLIC_VEHICLE_RENDER_SEQUENCE33_VERIFIED')
