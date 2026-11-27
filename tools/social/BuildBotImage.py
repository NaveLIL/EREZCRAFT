"""Build a tiny protected overlay on the exact live Bublik image; no bot start."""
from pathlib import Path
import base64,hashlib,io,json,sys,tarfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
proof=json.loads((S/'bot-overlay.json').read_text(encoding='utf8'));context=S/'bot-image-context'
for rel,digest in proof['files'].items():assert hashlib.sha256((context/rel).read_bytes()).hexdigest()==digest
archive=io.BytesIO()
with tarfile.open(fileobj=archive,mode='w:gz') as tar:
 for rel in ['Dockerfile',*proof['files']]:tar.add(context/rel,arcname=rel,recursive=False)
result=json.loads(remote('info='+repr(proof)+'\nblob='+repr(base64.b64encode(archive.getvalue()).decode())+'\n'+'''from pathlib import Path
import subprocess,json,tarfile,base64,io,hashlib,os
r=lambda a:subprocess.check_output(a,text=True).strip()
live=json.loads(r(['docker','inspect','bublik-bot']))[0]
assert live['Image']==info['baseImageId'] and live['State']['Health']['Status']=='healthy'
assert json.loads(r(['docker','image','inspect',info['baseImage']]))[0]['Id']==info['baseImageId']
root=Path('/opt/bublik-n/releases/minecraft-social-'+info['overlaySha256'][:12]);root.mkdir(mode=0o750,parents=True,exist_ok=True)
with tarfile.open(fileobj=io.BytesIO(base64.b64decode(blob)),mode='r:gz') as tar:
 for member in tar.getmembers():
  assert member.isfile() and member.name in ['Dockerfile',*info['files']]
  target=root/member.name;assert target.resolve().is_relative_to(root.resolve()) and not target.is_symlink()
  target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(tar.extractfile(member).read())
for rel,digest in info['files'].items():assert hashlib.sha256((root/rel).read_bytes()).hexdigest()==digest
if subprocess.run(['docker','image','inspect',info['tag']],capture_output=True).returncode:
 log=root/'build.log';pidfile=root/'build.pid'
 running=pidfile.exists() and Path('/proc/'+pidfile.read_text().strip()+'/cmdline').exists()
 if not running:
  with log.open('w') as out:
   p=subprocess.Popen(['docker','build','--network=none','--pull=false','--tag',info['tag'],str(root)],stdin=subprocess.DEVNULL,stdout=out,stderr=out,start_new_session=True)
   pidfile.write_text(str(p.pid))
 print(json.dumps(dict(built=False,building=True,log=log.read_text()[-1300:] if log.exists() else '')));raise SystemExit(0)
image=json.loads(r(['docker','image','inspect',info['tag']]))[0];base=json.loads(r(['docker','image','inspect',info['baseImageId']]))[0]
assert image['RootFS']['Layers'][:len(base['RootFS']['Layers'])]==base['RootFS']['Layers']
assert image['Config']['User']==base['Config']['User']=='node'
assert image['Config']['Env']==base['Config']['Env'] and image['Config'].get('Entrypoint')==base['Config'].get('Entrypoint') and image['Config'].get('Cmd')==base['Config'].get('Cmd')
assert image['Config']['Labels']['org.opencontainers.image.revision']==info['sourceRevision']
bot=json.loads(r(['docker','inspect','bublik-bot']))[0];status=Path('/proc/'+str(bot['State']['Pid'])+'/status').read_text();ids={line.split(':',1)[0]:int(line.split()[1]) for line in status.splitlines() if line.startswith(('Uid:','Gid:'))}
os.chown('/opt/bublik-n/secrets/minecraft-rcon/password',ids['Uid'],ids['Gid'])
print(json.dumps(dict(built=True,image=image['Id'],tag=info['tag'],protected_files=len(info['files']),base_layers_preserved=True,bot_restarted=False,schema_migrations=False,source_revision=info['sourceRevision'])))
''',timeout=55))
(S/'bot-image.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
