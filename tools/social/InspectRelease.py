from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];sys.path.insert(0,str(R/'tools/vehicle-audio'));from relay import remote as web
sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote as bot
print('WEB '+web('''import subprocess,json,shutil
r=lambda a:subprocess.check_output(a,text=True).strip()
used={x['Image'] for x in json.loads(r(['docker','inspect',*r(['docker','ps','-aq']).split()]))}
rows=[]
for tag in ['ghcr.io/navelil/erez-platform:15bac9fa3ca28be7b03a9b3313222247bb1a2c20','ghcr.io/navelil/erez-platform:692e60ad848180dfdb0addaa7a5624c9f1e54d70']:
 x=json.loads(r(['docker','image','inspect',tag]))[0];row=dict(id=x['Id'],used=x['Id'] in used,tags=x['RepoTags'],digests=x.get('RepoDigests',[]))
 if not row['used'] and row['digests']:
  p=subprocess.run(['docker','manifest','inspect',row['digests'][0]],capture_output=True,text=True,timeout=25)
  if p.returncode==0:
   m=json.loads(p.stdout);row['registry_config_digest']=m.get('config',{}).get('digest');row['recoverable_exact_image']=row['registry_config_digest']==x['Id']
 rows.append(row)
print(json.dumps(dict(free=shutil.disk_usage('/var/www/erezcraft').free,images=rows)))
'''))
print('BOT '+bot('''import subprocess,json,pathlib
r=lambda a:subprocess.check_output(a,text=True).strip()
x=json.loads(r(['docker','inspect','bublik-bot']))[0]
compose=json.loads(r(['docker','compose','-f','/opt/bublik-n/docker-compose.yml','-f','/opt/bublik-n/docker-compose.production.override.yml','config','--format','json']))
service=compose['services']['bot'] if 'bot' in compose['services'] else next(v for v in compose['services'].values() if v.get('container_name')=='bublik-bot')
print(json.dumps(dict(image=x['Image'],tag=x['Config']['Image'],health=x['State'].get('Health',{}).get('Status'),availableMemory=[l for l in pathlib.Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable')],services=list(compose['services']),botService={k:v for k,v in service.items() if k not in ['environment','env_file']},override=pathlib.Path('/opt/bublik-n/docker-compose.production.override.yml').read_text(),ownRunning=r(['docker','ps','--format','{{.Names}}']))))
'''))
