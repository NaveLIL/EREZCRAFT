"""Deploy the optional, tested server-only EREZ ID lookup without replacing any identity data."""
from pathlib import Path
import base64,hashlib,importlib.util,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';A=Path('D:/repos/erezcraft/apps/auth-gateway')
spec=importlib.util.spec_from_file_location('relay',R/'tools/vehicle-audio/relay.py');relay=importlib.util.module_from_spec(spec);spec.loader.exec_module(relay)
baseline=json.loads((S/'identity-live-baseline.json').read_text(encoding='utf8'))
sources={n:base64.b64encode((A/n).read_bytes()).decode() for n in ['membership.mjs','server.mjs']}
result=json.loads(relay.remote('''from pathlib import Path
import base64,hashlib,json,os,secrets,stat,subprocess,time,urllib.request,urllib.error
baseline='''+repr(baseline)+'''
sources='''+repr(sources)+'''
root=Path('/opt/erezcraft/auth');app=root/'app';private=root/'private';configFile=private/'auth.json'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert all(sha(app/n)==digest for n,digest in baseline['hashes'].items()),'Live gateway changed; reconcile first'
old={n:(app/n).read_bytes() for n in sources};oldConfig=configFile.read_bytes();config=json.loads(oldConfig)
assert config.get('membership') and config['membership']['ownerIds']
tokenFile=private/'minecraft-identity-token'
if not tokenFile.exists():
 tokenFile.write_text(secrets.token_urlsafe(48));tokenFile.chmod(0o600)
gateway=json.loads(subprocess.check_output(['docker','inspect','erezcraft-auth-gateway-1'],text=True))[0]
processStatus=Path('/proc/'+str(gateway['State']['Pid'])+'/status').read_text()
owner={line.split(':',1)[0]:int(line.split()[1]) for line in processStatus.splitlines() if line.startswith(('Uid:','Gid:'))}
os.chown(tokenFile,owner['Uid'],owner['Gid'])
token=tokenFile.read_text().strip();assert 43<=len(token)<=128
expected='/etc/erezcraft/minecraft-identity-token';assert not config.get('identityTokenFile') or config['identityTokenFile']==expected
config['identityTokenFile']=expected
store=Path('/opt/erezcraft/auth/data/membership')/Path(config['membership']['storeFile']).name
storeHash=sha(store)
def atomic(target,data):
 metadata=target.stat();pending=target.with_name(target.name+'.social-pending');assert not pending.exists()
 with pending.open('xb') as f:f.write(data);f.flush();os.fsync(f.fileno())
 pending.chmod(stat.S_IMODE(metadata.st_mode));os.chown(pending,metadata.st_uid,metadata.st_gid);os.replace(pending,target)
def request(path,bearer=None,origin=None):
 headers={}
 if bearer:headers['Authorization']='Bearer '+bearer
 if origin:headers['Origin']=origin
 try:
  with urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:18880'+path,headers=headers),timeout=3) as r:return r.status,json.loads(r.read(4096))
 except urllib.error.HTTPError as e:return e.code,json.loads(e.read(4096))
changed=False
try:
 for name,data in sources.items():atomic(app/name,base64.b64decode(data))
 atomic(configFile,(json.dumps(config,indent=2)+'\\n').encode());changed=True
 subprocess.run(['docker','restart','--time','10','erezcraft-auth-gateway-1'],check=True,capture_output=True,timeout=25)
 path='/internal/minecraft/identity/00000000000000000000000000000001'
 for attempt in range(15):
  try:
   status,body=request(path)
   if status==401:break
  except Exception:pass
  time.sleep(1)
 assert status==401,'Missing private credential must be rejected'
 assert request(path,'x'*64)[0]==401
 assert request(path,token,'https://auth.erezcraft.com')[0]==403
 status,body=request(path,token);assert status==404 and body=={'error':'not_linked'}
 owner=config['membership']['ownerIds'][0].replace('-','').lower();status,body=request('/internal/minecraft/identity/'+owner,token)
 assert status==200 and body.get('uuid')==owner and set(body)=={'uuid','discordId'} and body['discordId'].isdigit(),'Canonical owner binding must resolve without OAuth data'
 assert sha(store)==storeHash,'Encrypted account data was unexpectedly changed'
 assert all(sha(app/n)==digest for n,digest in baseline['hashes'].items() if n not in sources)
 print(json.dumps({'deployed':True,'files_changed':list(sources),'missing_token':401,'wrong_token':401,'browser_origin':403,'unbound':404,'canonical_binding_verified':True,'oauth_fields_exposed':False,'membership_store_unchanged':True,'other_app_files_unchanged':True,'private_token_file':str(tokenFile),'token':token,'backups_created':False}))
except BaseException:
 if changed:
  for name,data in old.items():atomic(app/name,data)
  atomic(configFile,oldConfig);subprocess.run(['docker','restart','--time','10','erezcraft-auth-gateway-1'],check=True,capture_output=True,timeout=25)
 raise
'''))
# Deliver only the dedicated lookup key to the already authorized bot host.
token=result.pop('token')
spec=importlib.util.spec_from_file_location('bublik',R/'tools/social/BublikRemote.py');b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)
copied=json.loads(b.remote('''from pathlib import Path
import os,json,subprocess
bot=json.loads(subprocess.check_output(['docker','inspect','bublik-bot'],text=True))[0]
status=Path('/proc/'+str(bot['State']['Pid'])+'/status').read_text();owner={line.split(':',1)[0]:int(line.split()[1]) for line in status.splitlines() if line.startswith(('Uid:','Gid:'))}
file=Path('/opt/bublik-n/secrets/erez-id-identity-token')
file.write_text('''+repr(token)+''');file.chmod(0o600);os.chown(file,owner['Uid'],owner['Gid'])
print(json.dumps({'delivered':True,'file':str(file),'worlds_or_wallets_changed':False}))
'''))
result['bot_key_delivered']=copied['delivered'];(S/'identity-deployed.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
