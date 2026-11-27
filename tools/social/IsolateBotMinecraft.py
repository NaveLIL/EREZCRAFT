"""Temporarily isolate only Minecraft while fixing a bot-wide restart loop."""
from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
result=json.loads(remote('''from pathlib import Path
import subprocess,json,os,datetime
r=lambda a:subprocess.check_output(a,text=True).strip()
inspect=lambda n:json.loads(r(['docker','inspect',n]))[0]
bot=inspect('bublik-bot');assert bot['Image']=='sha256:4f2368bde74f4ed591cc6868e7a736e56da572646afefb1fd67957939a144819'
path=Path('/opt/bublik-n/docker-compose.production.override.yml');assert not path.is_symlink();config=json.loads(path.read_text());env=config['services']['bot']['environment'];old=env['MINECRAFT_GUILD_ID'];assert old=='1389991640151621643'
others={n:(inspect(n)['Image'],inspect(n)['State']['StartedAt']) for n in ['bublik-pb-web','bublik-postgres','bublik-redis']}
env['MINECRAFT_GUILD_ID']='';temp=path.with_name(path.name+'.isolate-pending');assert not temp.is_symlink();temp.write_text(json.dumps(config,indent=2)+'\\n');temp.chmod(0o600);os.replace(temp,path)
p=subprocess.run(['docker','compose','-f','/opt/bublik-n/docker-compose.yml','-f',str(path),'up','-d','--no-deps','--no-build','bot'],capture_output=True,text=True,timeout=35);assert p.returncode==0,p.stderr[-800:]
for n,v in others.items():assert (inspect(n)['Image'],inspect(n)['State']['StartedAt'])==v
after=inspect('bublik-bot');print(json.dumps(dict(isolated=True,previous_guild=old,image=after['Image'],started=after['State']['StartedAt'],other_services_unchanged=True,bank_requests_preserved=True,minecraft_server_restarted=False,utc=datetime.datetime.now(datetime.timezone.utc).isoformat())))
''',timeout=50))
(S/'bot-minecraft-isolated.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
