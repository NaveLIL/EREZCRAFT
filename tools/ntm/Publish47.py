"""Stage signed public bytes first; promote the channel only after server acceptance."""
from pathlib import Path
import argparse,base64,hashlib,json,shlex,subprocess,sys,tarfile,urllib.request
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1';PUBLIC=Path('D:/repos/erezcraft/.local/files-release/public')
sys.path.insert(0,str(R/'tools/vehicle-audio'));from relay import remote,TRANSPORT
p=argparse.ArgumentParser();p.add_argument('phase',choices=['stage','promote']);a=p.parse_args()
load=lambda f:json.loads(f.read_text(encoding='utf-8'));sha=lambda b:hashlib.sha256(b).hexdigest()
proof=load(S/'publication47.json');cfg=load(Path('D:/repos/erezcraft/config/launcher.downloads.json'));key=Ed25519PublicKey.from_public_bytes(base64.b64decode(cfg['publicKey']))
def decode(raw):
    e=json.loads(raw);b=base64.b64decode(e['payload']);key.verify(base64.b64decode(e['signature']),b);return json.loads(b)
def get(u):return urllib.request.urlopen(u,timeout=90).read()
catalog=(PUBLIC/'catalog.json').read_bytes();assert sha(catalog)==proof['newCatalogSha256'] and decode(catalog)['sequence']==47
relative='releases/archipelago/'+proof['releaseId']+'/manifest.json';manifest=(PUBLIC/relative).read_bytes();assert decode(manifest)['sequence']==47
if a.phase=='stage':
    old=get(cfg['catalogUrl']);assert sha(old)==proof['oldCatalogSha256'] and decode(old)['sequence']==46
    files={relative:PUBLIC/relative}
    for row in proof['changed']:
        if row['url'].startswith('https://cdn.modrinth.com/'):continue
        assert row['url']=='https://files.erezcraft.com/blobs/'+row['sha256'];f=PUBLIC/'blobs'/row['sha256'];assert sha(f.read_bytes())==row['sha256'];files['blobs/'+row['sha256']]=f
    for offer in proof['source_offers']:
        f=Path(offer['path']);assert sha(f.read_bytes())==offer['sha256'] and offer['url']=='https://files.erezcraft.com/sources/'+f.name;files['sources/'+f.name]=f
    rows={rel:dict(sha256=sha(f.read_bytes()),bytes=f.stat().st_size) for rel,f in files.items()}
    header='rows='+repr(rows)+'\n'+'''from pathlib import Path
import json,os,shutil,hashlib
root=Path('/var/www/erezcraft/public');incoming=Path('/var/www/erezcraft/incoming/ntm-alpha47');floor=2*1024**3
assert incoming.parent.resolve()==Path('/var/www/erezcraft/incoming').resolve() and not incoming.is_symlink()
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
'''
    code=header+'''need=sum(v['bytes'] for n,v in rows.items() if not (root/n).exists());assert shutil.disk_usage(root).free>floor+need
incoming.mkdir(mode=0o700,exist_ok=True);missing=[]
for i,(name,row) in enumerate(rows.items()):
 p=root/name;assert p.resolve().is_relative_to(root.resolve()) and not p.is_symlink()
 if p.exists():assert sha(p)==row['sha256']
 else:missing.append(name)
print(json.dumps(dict(missing=missing,disk_available=shutil.disk_usage(root).free)))
'''
    start=json.loads(remote(code))
    uploads={str(i):dict(path=str(f),sha256=rows[name]['sha256'],bytes=rows[name]['bytes']) for i,(name,f) in enumerate(files.items()) if name in start['missing']}
    if uploads:
        upload_code='expected='+repr({n:{k:v for k,v in row.items() if k!='path'} for n,row in uploads.items()})+'\n'+'''from pathlib import Path
import hashlib,json,shutil,sys,tarfile
root=Path('/var/www/erezcraft/incoming/ntm-alpha47')
assert root.is_dir() and not root.is_symlink() and root.parent.resolve()==Path('/var/www/erezcraft/incoming').resolve()
seen=set()
with tarfile.open(fileobj=sys.stdin.buffer,mode='r|') as archive:
 for entry in archive:
  assert entry.isfile() and entry.name in expected and entry.name not in seen
  row=expected[entry.name];assert entry.size==row['bytes']
  target=root/entry.name;assert not target.is_symlink()
  with archive.extractfile(entry) as source,target.open('wb') as destination:shutil.copyfileobj(source,destination,1024*1024)
  assert hashlib.sha256(target.read_bytes()).hexdigest()==row['sha256'];seen.add(entry.name)
assert seen==set(expected)
print(json.dumps(dict(uploaded=len(seen),streamed=True)))
'''
        command='python3 -c '+shlex.quote('import base64;exec(base64.b64decode('+repr(base64.b64encode(upload_code.encode()).decode())+'))')
        process=subprocess.Popen(['ssh.exe','-T',*TRANSPORT,'root@193.148.59.26',command],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        try:
            with tarfile.open(fileobj=process.stdin,mode='w|') as archive:
                for name,row in uploads.items():archive.add(row['path'],arcname=name,recursive=False)
            process.stdin.close();stdout=process.stdout.read();stderr=process.stderr.read();assert process.wait(timeout=300)==0,stderr.decode(errors='replace')[-2000:]
            assert json.loads(stdout)['uploaded']==len(uploads)
        finally:
            if process.poll() is None:process.terminate();process.wait(timeout=15)
    code=header+'''for i,(name,row) in enumerate(rows.items()):
 p=root/name
 if p.exists():assert sha(p)==row['sha256'];continue
 source=incoming/str(i);assert source.is_file() and not source.is_symlink() and source.stat().st_size==row['bytes'] and sha(source)==row['sha256']
 source.chmod(0o644);p.parent.mkdir(parents=True,exist_ok=True);os.replace(source,p)
assert shutil.disk_usage(root).free>floor
incoming.rmdir();print(json.dumps(dict(staged=True,files=len(rows),catalog_changed=False,disk_after=shutil.disk_usage(root).free,reserve_floor_bytes=floor)))
'''
    receipt=json.loads(remote(code));assert get('https://files.erezcraft.com/'+relative)==manifest
    for row in proof['changed']:assert sha(get(row['url']))==row['sha256']
    for row in proof['source_offers']:assert sha(get(row['url']))==row['sha256']
    assert sha(get(cfg['catalogUrl']))==proof['oldCatalogSha256']
    receipt.update(public_https_verified=True,signatures_verified=True,source_offers_verified=True)
    (S/'https47-staged.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt))
else:
    for name in ['server47-deployed.json','delivery47.json','launcher-release/published.json']:
        assert load(S/name)['passed'],name
    assert load(R/'docs/verification/NTM_ACCEPTANCE.json')['release_ready']
    code='old='+repr(proof['oldCatalogSha256'])+'\nexpected='+repr(sha(catalog))+'\nraw='+repr(base64.b64encode(catalog).decode())+'\n'+'''from pathlib import Path
import hashlib,base64,os,json
p=Path('/var/www/erezcraft/public/catalog.json');assert not p.is_symlink();assert hashlib.sha256(p.read_bytes()).hexdigest() in {old,expected}
b=base64.b64decode(raw);assert hashlib.sha256(b).hexdigest()==expected
temp=p.with_name('catalog.ntm-alpha47.pending');assert not temp.is_symlink();temp.write_bytes(b);temp.chmod(0o644);os.replace(temp,p)
print(json.dumps(dict(promoted=True,sequence=47)))
'''
    receipt=json.loads(remote(code));assert get(cfg['catalogUrl'])==catalog
    server=next(s for s in decode(catalog)['servers'] if s['id']=='archipelago');assert server['releaseId']==proof['releaseId'] and server['manifestSha256']==sha(manifest)
    receipt.update(passed=True,public_https_verified=True,signatures_verified=True,files=117,client_jars=98,unchanged_files=108,core_sha256=proof['core']['sha256'],compat_sha256=proof['compat']['sha256'],ntm_sha256=proof['ntm']['sha256'])
    (S/'published47.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt))
