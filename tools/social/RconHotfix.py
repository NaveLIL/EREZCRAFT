"""Build, verify and deploy one protected RCON lifecycle file on the live bot."""
from pathlib import Path
import argparse,base64,hashlib,json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/bublik-rcon-reset-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
p=argparse.ArgumentParser();p.add_argument('phase',choices=['build','probe','activate','status']);a=p.parse_args()
info=json.loads((S/'candidate.json').read_text());sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert json.loads((S/'checks.json').read_text())['passed'] and sha(S/'context'/info['path'])==info['sha256']
header='info='+repr(info)+'\n'+'''from pathlib import Path
import subprocess,json,hashlib,os,time,shutil,datetime
r=lambda a:subprocess.check_output(a,text=True).strip()
inspect=lambda n:json.loads(r(['docker','inspect',n]))[0]
root=Path('/opt/bublik-n/releases')/('rcon-reset-'+info['sha256'][:12]);assert not root.is_symlink()
'''
if a.phase=='build':
 rows={name:base64.b64encode((S/name if name=='rcon-reset.cjs' else S/'context'/name).read_bytes()).decode() for name in ['Dockerfile',info['path'],'rcon-reset.cjs']}
 code='rows='+repr(rows)+'\n'+'''import base64
assert inspect('bublik-bot')['Image']==info['baseImageId']
assert json.loads(r(['docker','image','inspect',info['baseImage']]))[0]['Id']==info['baseImageId']
assert shutil.disk_usage('/opt/bublik-n').free>128*1024**2
root.mkdir(parents=True,mode=0o750,exist_ok=True)
for name,encoded in rows.items():
 target=root/name;assert target.resolve().is_relative_to(root.resolve()) and not target.is_symlink();target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(base64.b64decode(encoded));target.chmod(0o644)
assert hashlib.sha256((root/info['path']).read_bytes()).hexdigest()==info['sha256']
if subprocess.run(['docker','image','inspect',info['tag']],capture_output=True).returncode:
 pid=root/'build.pid';log=root/'build.log';running=False
 if pid.exists():
  proc=Path('/proc/'+pid.read_text().strip()+'/cmdline');running=proc.exists() and info['tag'].encode() in proc.read_bytes()
  if not running:raise RuntimeError('Owned image build failed: '+log.read_text()[-1600:])
 if not running:
  with log.open('w') as out:
   job=subprocess.Popen(['docker','build','--network=none','--pull=false','-t',info['tag'],str(root)],stdin=subprocess.DEVNULL,stdout=out,stderr=out,start_new_session=True);pid.write_text(str(job.pid))
 print(json.dumps(dict(built=False,building=True,log=log.read_text()[-800:] if log.exists() else '')));raise SystemExit(0)
image=json.loads(r(['docker','image','inspect',info['tag']]))[0];base=json.loads(r(['docker','image','inspect',info['baseImageId']]))[0]
assert image['RootFS']['Layers'][:len(base['RootFS']['Layers'])]==base['RootFS']['Layers']
for key in ['Env','Entrypoint','Cmd','Healthcheck','User']:assert image['Config'].get(key)==base['Config'].get(key),key
assert image['Config']['Labels']['org.opencontainers.image.revision']==info['sourceRevision']
assert image['Config']['Labels']['io.erez.minecraft.overlay-sha256']==info['overlaySha256']
print(json.dumps(dict(built=True,image=image['Id'],tag=info['tag'],base_layers_preserved=True,source_revision=info['sourceRevision'],disk_free=shutil.disk_usage(root).free)))
''';file='image.json'
elif a.phase=='probe':
 assert json.loads((S/'image.json').read_text())['built']
 inventory="const fs=require('fs'),c=require('crypto'),o={};function scan(p){for(const e of fs.readdirSync(p,{withFileTypes:true})){const f=p+'/'+e.name;if(e.isDirectory())scan(f);else if(e.isFile())o[f.slice(5)]=c.createHash('sha256').update(fs.readFileSync(f)).digest('hex');}}scan('/app/dist');console.log(JSON.stringify(o));"
 code='inventory='+repr(inventory)+'\n'+'''assert inspect('bublik-bot')['Image']==info['baseImageId']
original=json.loads(r(['docker','exec','bublik-bot','node','-e',inventory]))
common=['docker','run','--rm','--no-healthcheck','--network','none','--memory','256m','--cpus','.5','--entrypoint','node','-e','NODE_OPTIONS=--max-old-space-size=128','-e','DISCORD_TOKEN=owned-fixture-token','-e','DISCORD_CLIENT_ID=000000000000000000','-e','DATABASE_URL=postgresql://fixture:fixture@127.0.0.1:1/fixture','-e','REDIS_URL=redis://127.0.0.1:1','-v',str(root/'rcon-reset.cjs')+':/probe/rcon-reset.cjs:ro']
assert hashlib.sha256((root/'rcon-reset.cjs').read_bytes()).hexdigest()==info['fixtureSha256']
current=json.loads(r([*common,info['tag'],'-e',inventory]));assert set(current)==set(original)
changed=[n for n in original if current[n]!=original[n]];assert changed==[info['path']] and current[info['path']]==info['sha256']
baseline=subprocess.run([*common,info['baseImageId'],'/probe/rcon-reset.cjs','before-auth'],capture_output=True,text=True,timeout=12)
assert baseline.returncode!=0 and 'ECONNRESET' in baseline.stderr,'Baseline must reproduce the actual crash'
results=[]
for scenario in ['before-auth','during-command','idle']:
 test=subprocess.run([*common,info['tag'],'/probe/rcon-reset.cjs',scenario],capture_output=True,text=True,timeout=12)
 assert test.returncode==0 and 'RCON_RESET_FIXTURE_OK '+scenario in test.stdout,(test.stdout+test.stderr)[-1700:]
 results.append(dict(scenario=scenario,passed=True))
image=json.loads(r(['docker','image','inspect',info['tag']]))[0]
print(json.dumps(dict(passed=True,image=image['Id'],protected_runtime=True,old_image_reset_crash_reproduced=True,linux_cases=results,changed_runtime_files=changed,unchanged_runtime_files=len(original)-1,discord_login=False,production_db_writes=False,source_revision=info['sourceRevision'])))
''';file='protected-check.json'
elif a.phase=='activate':
 tested=json.loads((S/'protected-check.json').read_text());assert tested['passed']
 code='tested='+repr(tested)+'\n'+'''bot=inspect('bublik-bot');assert bot['Image']==info['baseImageId'] and bot['State']['Health']['Status']=='healthy'
path=Path('/opt/bublik-n/docker-compose.production.override.yml');config=json.loads(path.read_text());assert config['services']['bot']['environment']['MINECRAFT_GUILD_ID']==''
old=path.read_bytes();others={n:(inspect(n)['Image'],inspect(n)['State']['StartedAt']) for n in ['bublik-pb-web','bublik-postgres','bublik-redis']}
config['services']['bot']['image']=info['tag'];config['services']['bot']['environment']['MINECRAFT_GUILD_ID']='1389991640151621643'
temp=path.with_name(path.name+'.rcon-fix-pending');assert not temp.is_symlink();temp.write_text(json.dumps(config,indent=2)+'\\n');temp.chmod(0o600);os.replace(temp,path)
command=['docker','compose','-f','/opt/bublik-n/docker-compose.yml','-f',str(path),'up','-d','--no-deps','--no-build','bot']
try:
 p=subprocess.run(command,capture_output=True,text=True,timeout=35);assert p.returncode==0,p.stderr[-900:]
 assert inspect('bublik-bot')['Image']==tested['image']
 for n,v in others.items():assert (inspect(n)['Image'],inspect(n)['State']['StartedAt'])==v
 after=inspect('bublik-bot');print(json.dumps(dict(activated=True,image=after['Image'],started=after['State']['StartedAt'],guild_restored=True,other_services_unchanged=True,minecraft_server_restarted=False,schema_changes=False)))
except BaseException:
 temp.write_bytes(old);temp.chmod(0o600);os.replace(temp,path);subprocess.run(command,capture_output=True,timeout=35);raise
''';file='activated.json'
else:
 tested=json.loads((S/'protected-check.json').read_text())
 code='tested='+repr(tested)+'\n'+'''bot=inspect('bublik-bot');assert bot['Image']==tested['image']
started=bot['State']['StartedAt'];p=subprocess.run(['docker','logs','--since',started,'bublik-bot'],capture_output=True,text=True);logs=p.stdout+p.stderr
fatal=[l[:300] for l in logs.splitlines() if 'Uncaught Exception' in l or 'uncaughtException' in l or 'FATAL ERROR' in l]
check=subprocess.run(['docker','exec','bublik-bot','node','-e',"const fs=require('fs'),h=require('/app/dist/core/HealthMarker.js');const raw=fs.readFileSync(h.resolveHealthMarkerPath());console.log(JSON.stringify({valid:h.validateHealthMarker(raw),checks:JSON.parse(raw).checks}));"],capture_output=True,text=True,timeout=8)
marker=json.loads(check.stdout) if check.returncode==0 else {'valid':False,'checks':{}}
ready=bot['State']['Running'] and bot['State'].get('Health',{}).get('Status')=='healthy' and bot['RestartCount']==0 and not fatal and marker['valid']
now=datetime.datetime.now(datetime.timezone.utc);uptime=int((now-datetime.datetime.fromisoformat(started.replace('Z','+00:00'))).total_seconds())
print(json.dumps(dict(passed=ready,health=bot['State'].get('Health',{}).get('Status'),restart_count=bot['RestartCount'],started=started,checked_at=now.isoformat(),uptime_seconds=uptime,image=bot['Image'],fatal_errors=fatal[-4:],expected_rcon_failures=logs.count('circuit breaker'),live_health_marker=marker,guild_enabled=True,source_revision=info['sourceRevision'])))
''';file='status.json'
result=json.loads(remote(header+code,timeout=55));(S/file).write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8');print(json.dumps(result,ensure_ascii=True))
