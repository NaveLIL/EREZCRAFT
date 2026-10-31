"""Promote the approved client menu branding after native and compatibility acceptance. Existing releases remain immutable."""
from pathlib import Path
import argparse,base64,hashlib,json,os,subprocess,time,urllib.request,uuid
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey

root=Path('D:/repos/erezcraft')
public=root/'.local/files-release/public'
p=argparse.ArgumentParser();p.add_argument('--continuity',action='store_true');p.add_argument('--direct',action='store_true');a=p.parse_args();assert not (a.direct and a.continuity)
stage=Path('D:/repos/Minecraft/EREZCRAFT/.verification')/('direct-radio-release' if a.direct else 'radio-continuity-release' if a.continuity else 'fleet-radio-release')
proof=json.loads((stage/'publication.json').read_text(encoding='utf8'))
key=Ed25519PublicKey.from_public_bytes(base64.b64decode(json.loads((root/'config/launcher.downloads.json').read_text(encoding='utf8'))['publicKey']))
def digest(b):return hashlib.sha256(b).hexdigest()
def decode(raw):
    envelope=json.loads(raw);payload=base64.b64decode(envelope['payload']);key.verify(base64.b64decode(envelope['signature']),payload);return json.loads(payload)
def get(url):return urllib.request.urlopen(url,timeout=30).read()
old=get('https://files.erezcraft.com/catalog.json');assert decode(old)['sequence']==proof['sourceSequence'] and digest(old)==proof['oldCatalogSha256']
catalog=(public/'catalog.json').read_bytes();assert digest(catalog)==proof['newCatalogSha256'] and decode(catalog)['sequence']==proof['sequence']
assert (proof['sourceSequence'],proof['sequence'])==((40,41) if a.direct else (39,40) if a.continuity else (38,39))
relative='releases/archipelago/'+proof['releaseId']+'/manifest.json'
manifest=(public/relative).read_bytes();m=decode(manifest);assert m['sequence']==proof['sequence'] and len(m['files'])==91
server=next(s for s in decode(catalog)['servers'] if s['id']=='archipelago');assert server['manifestSha256']==digest(manifest)
if a.direct:
    acceptance=json.loads((stage/'acceptance.json').read_text(encoding='utf8'))
    assert acceptance['passed'] and acceptance['native']['passed'] and acceptance['skat']['passed'] and acceptance['core_unchanged']
elif a.continuity:
    acceptance=json.loads((stage/'acceptance.json').read_text(encoding='utf8'))
    assert acceptance['passed'] and acceptance['cold']['passed'] and acceptance['ui_and_svc_channels_encoder_and_packets_byte_identical']
else:
    native=json.loads((stage/'native.json').read_text(encoding='utf8'))
    assert native['passed'] and native['shared_static_cabin_audio'] and native['resource_reload_recovers_engine_and_keeps_radio']

files={relative:manifest,'catalog.json':catalog}
for row in proof['changed']:
    if not row['url'].startswith('https://files.erezcraft.com/blobs/'):continue
    blob=(public/'blobs'/row['sha256']).read_bytes();assert digest(blob)==row['sha256'];files['blobs/'+row['sha256']]=blob
assert len(files)==(4 if a.continuity or a.direct else 5) and sum(map(len,files.values()))<64*1024**2
transport=['-i','C:/Users/Dimon/.ssh/erez_vps_193_148_59_26_ed25519','-o','IdentitiesOnly=yes','-o','UserKnownHostsFile=C:/Users/Dimon/.ssh/known_hosts_erez_vps','-o','HostKeyAlias=193.148.59.26','-o','StrictHostKeyChecking=yes','-o','BatchMode=yes','-o','ConnectTimeout=8']
host='root@193.148.59.26';incoming='/var/www/erezcraft/incoming/fleet-radio-'+str(uuid.uuid4())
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
assert shutil.disk_usage(root).free>2*1024**3+sum(len(base64.b64decode(row['data'])) for row in ROWS.values()),'Preserve the VPS disk reserve after upload'
rows=ROWS
current=hashlib.sha256((root/'catalog.json').read_bytes()).hexdigest()
if current==rows['catalog.json']['sha256']:
 for name,row in rows.items():assert hashlib.sha256((root/name).read_bytes()).hexdigest()==row['sha256']
 print('Exact menu release already promoted and verified');sys.exit(0)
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
print('Verified first-party blobs and immutable manifest promoted; signed catalog switched last')
'''
code=code.replace('INCOMING',repr(incoming)).replace('OLDHASH',repr(digest(old))).replace('ROWS',repr(hashes))
ssh(code)
assert get('https://files.erezcraft.com/catalog.json')==catalog
assert get('https://files.erezcraft.com/'+relative)==manifest
for row in proof['changed']:assert digest(get(row['url']))==row['sha256']
receipt={**proof,'public_https_verified':True,'signatures_verified':True,'uploaded_files':len(files),'uploaded_bytes':sum(map(len,files.values())),'game_server_restarted':False,'world_regenerated':False,'player_worlds_replaced':False}
(stage/'published.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8')
print('PUBLIC_RADIO_SEQUENCE'+str(proof['sequence'])+'_VERIFIED')
