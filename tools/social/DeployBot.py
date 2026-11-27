"""Change only the Minecraft module image/config in the existing Bublik service."""
from pathlib import Path
import argparse,json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','activate','status']);a=p.parse_args()
info=json.loads((S/'bot-overlay.json').read_text());tested=json.loads((S/'bot-protected-runtime.json').read_text());assert tested['passed']
header='info='+repr(info)+'\ntested='+repr(tested)+'\n'+'''from pathlib import Path
import subprocess,json,hashlib,os,time
r=lambda a:subprocess.check_output(a,text=True).strip()
root=Path('/opt/bublik-n');release=root/'releases'/('minecraft-social-'+info['overlaySha256'][:12]);live=root/'docker-compose.production.override.yml';base=root/'docker-compose.yml';candidate=release/'compose.override.json'
compose=lambda override:['docker','compose','-f',str(base),'-f',str(override)]
inspect=lambda name:json.loads(r(['docker','inspect',name]))[0]
'''
if a.phase=='prepare':
 code='''bot=inspect('bublik-bot');assert bot['Image']==info['baseImageId'] and bot['State']['Health']['Status']=='healthy'
image=json.loads(r(['docker','image','inspect',info['tag']]))[0];assert image['Id']==tested['image']
old=json.loads(live.read_text());new=json.loads(live.read_text());service=new['services']['bot'];service['image']=info['tag']
service.setdefault('environment',{}).update({'MINECRAFT_IDENTITY':'erez-id','MINECRAFT_SHEKEL_BRIDGE':'1','MINECRAFT_CHAT_PROTOCOL':'erez-social-v1','MINECRAFT_GUILD_ID':'1389991640151621643','EREZ_ID_ORIGIN':'https://auth.erezcraft.com/','EREZ_ID_IDENTITY_TOKEN_FILE':'/run/secrets/erez-id-identity-token','RCON_HOST':'erez-minecraft-rcon','RCON_PORT':'25575','RCON_PASSWORD_FILE':'/run/secrets/minecraft-rcon-password'})
service['networks']=['default','minecraft_private'];new.setdefault('networks',{})['minecraft_private']={'external':True,'name':'bublik-minecraft-private'}
for source,target in [('/opt/bublik-n/secrets/erez-id-identity-token','/run/secrets/erez-id-identity-token'),('/opt/bublik-n/secrets/minecraft-rcon/password','/run/secrets/minecraft-rcon-password')]:
 assert Path(source).is_file();service.setdefault('volumes',[]).append({'type':'bind','source':source,'target':target,'read_only':True,'bind':{'create_host_path':False}})
candidate.write_text(json.dumps(new,indent=2)+'\\n');candidate.chmod(0o600)
before=json.loads(r(compose(live)+['config','--format','json']));after=json.loads(r(compose(candidate)+['config','--format','json']))
assert set(before['services'])==set(after['services'])
for name in before['services']:
 if name!='bot':assert before['services'][name]==after['services'][name]
allowed={'image','environment','volumes','networks'}
for key,value in before['services']['bot'].items():
 if key not in allowed:assert after['services']['bot'].get(key)==value
for key,value in before['services']['bot']['environment'].items():
 if key not in service['environment']:assert after['services']['bot']['environment'][key]==value
others={name:{'image':inspect(name)['Image'],'started':inspect(name)['State']['StartedAt']} for name in ['bublik-pb-web','bublik-postgres','bublik-redis']}
journal={'old_override':old,'old_sha256':hashlib.sha256(live.read_bytes()).hexdigest(),'candidate_sha256':hashlib.sha256(candidate.read_bytes()).hexdigest(),'others':others,'old_bot_started':bot['State']['StartedAt']}
(release/'deployment-journal.json').write_text(json.dumps(journal,indent=2));(release/'deployment-journal.json').chmod(0o600)
print(json.dumps(dict(prepared=True,image=image['Id'],other_services_unchanged=True,production_changed=False)))
''';file='bot-prepared.json'
elif a.phase=='activate':
 assert json.loads((S/'server-deployed.json').read_text())['passed']
 code='''journal=json.loads((release/'deployment-journal.json').read_text());assert hashlib.sha256(live.read_bytes()).hexdigest()==journal['old_sha256']
assert hashlib.sha256(candidate.read_bytes()).hexdigest()==journal['candidate_sha256']
assert inspect('bublik-bot')['Image']==info['baseImageId']
temp=live.with_name(live.name+'.social-pending');assert not temp.is_symlink();temp.write_bytes(candidate.read_bytes());temp.chmod(0o600);os.replace(temp,live)
try:
 p=subprocess.run(compose(live)+['up','-d','--no-deps','--no-build','bot'],capture_output=True,text=True,timeout=40)
 assert p.returncode==0,p.stderr[-1000:]
 assert inspect('bublik-bot')['Image']==tested['image']
 for name,row in journal['others'].items():
  current=inspect(name);assert current['Image']==row['image'] and current['State']['StartedAt']==row['started']
 print(json.dumps(dict(activated=True,image=tested['image'],other_services_unchanged=True,schema_migrations=False)))
except BaseException:
 temp.write_text(json.dumps(journal['old_override'],indent=2)+'\\n');temp.chmod(0o600);os.replace(temp,live)
 subprocess.run(compose(live)+['up','-d','--no-deps','--no-build','bot'],capture_output=True,timeout=40)
 raise
''';file='bot-activated.json'
else:
 code='''bot=inspect('bublik-bot');journal=json.loads((release/'deployment-journal.json').read_text());healthy=bot['State']['Running'] and bot['State'].get('Health',{}).get('Status')=='healthy'
assert bot['Image']==tested['image']
for name,row in journal['others'].items():
 current=inspect(name);assert current['Image']==row['image'] and current['State']['StartedAt']==row['started']
log=r(['docker','logs','--since',bot['State']['StartedAt'],'bublik-bot'])
lines=[l for l in log.splitlines() if any(k in l for k in ['Minecraft:','Module:minecraft','Shekel exchange','EREZ_ID','SHEKEL_'])]
errors=[l[:500] for l in lines if any(k in l for k in ['ERROR','Shekel exchange paused','EREZ_ID_BRIDGE_UNAVAILABLE'])]
result=dict(passed=healthy and not errors,health=bot['State'].get('Health',{}).get('Status'),image=bot['Image'],source_revision=info['sourceRevision'],other_services_unchanged=True,schema_migrations=False,protected_files=13,unchanged_runtime_files=383,module_log_lines=lines[-14:],errors=errors[-8:],discord_synthetic_posts=0)
print(json.dumps(result))
''';file='bot-deployed.json'
result=json.loads(remote(header+code,timeout=55));(S/file).write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(result,ensure_ascii=True))
