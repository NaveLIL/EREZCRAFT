"""Actual game + SQL + EREZ ID transfers, reply loss and two cold game restarts.

Only an owned disposable server and a three-model PostgreSQL fixture are writable.
The dedicated identity key travels in memory; no Discord posts or real wallets.
"""
from pathlib import Path
import hashlib,importlib.util,json,os,secrets,socket,subprocess,time,uuid,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';E=S/'economy-e2e1';E.mkdir(exist_ok=True)
W=Path('D:/repos/bublik-worktrees/minecraft-social-economy');PY='C:/Users/Dimon/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe'
spec=importlib.util.spec_from_file_location('relay',R/'tools/vehicle-audio/relay.py');relay=importlib.util.module_from_spec(spec);spec.loader.exec_module(relay)
owner=json.loads(relay.remote("from pathlib import Path\nimport json\nc=json.loads(Path('/opt/erezcraft/auth/private/auth.json').read_text());print(json.dumps({'uuid':c['membership']['ownerIds'][0]}))"))['uuid'];owner=str(uuid.UUID(owner))
spec=importlib.util.spec_from_file_location('b',R/'tools/social/BublikRemote.py');b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)
identityToken=json.loads(b.remote("from pathlib import Path\nimport json\nprint(json.dumps({'token':Path('/opt/bublik-n/secrets/erez-id-identity-token').read_text().strip()}))"))['token']
password=secrets.token_urlsafe(32);core=json.loads((S/'compact-candidate.json').read_text(encoding='utf8'));pins=json.loads((S/'candidate.json').read_text(encoding='utf8'))
classes=E/'classes';classes.mkdir(exist_ok=True);cp=core['jar'].replace('\\','/')+';'+(S/'runtime.args').read_text(encoding='utf8').split('-cp "',1)[1].split('"',1)[0]+';'+(S/'erez-social-0.1.0.jar').as_posix()
args=E/'compile.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(R/'tools/social/EconomyE2ECheck.java').as_posix()+'"\n',encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=E/'erez-social-e2e.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_social_e2e"\nversion="1"\ndisplayName="Owned financial end-to-end fixture"\n')
for file,name in [(jar,'erez-social-e2e.jar'),(Path(core['jar']),'core155.jar'),(S/'erez-social-0.1.0.jar','social.jar')]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(file),'minecraft:/tmp/social-e2e-'+name],check=True,timeout=45)
name='erezcraft-social-economy-e2e1';data='/opt/minecraft/erezcraft/staging/social-economy-e2e1/data';pg='erez-social-postgres-20261102-pg2'
header="from pathlib import Path\nimport json,subprocess,os,shutil,time,hashlib\nname="+repr(name)+"\ndata=Path("+repr(data)+")\npg="+repr(pg)+"\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
def remote(code,timeout=55):
 p=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,text=True,encoding='utf8',capture_output=True,timeout=timeout)
 if p.returncode:raise RuntimeError(p.stderr[-1500:])
 return json.loads(p.stdout)
start='pins='+repr(pins)+'\nowner='+repr(owner)+'\npassword='+repr(password)+'\ncore='+repr(core)+'\n'+'''
assert not data.exists()
assert int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')))>6*1024*1024
old=json.loads(r(['docker','inspect','erezcraft-social-20261102-runtime1']))[0]
library=next(m['Source'] for m in old['Mounts'] if m['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-social-e2e').write_text('Only synthetic game and SQL money. No player worlds, logins or real wallets.');mods=data/'mods';mods.mkdir()
base=Path('/opt/minecraft/erezcraft/data/mods');assert len(list(base.glob('*.jar')))==77
for f in base.glob('*.jar'):
 if f.name.startswith('interstice-'):continue
 os.link(f,mods/f.name)
for row in pins['mods']:
 f=Path('/tmp/erez-social-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['installed_filename'])
assert sha(Path('/tmp/social-e2e-core155.jar'))==core['sha256']
for source,target in [('core155.jar','interstice-'+core['version']+'.jar'),('social.jar','erez-social-0.1.0.jar'),('erez-social-e2e.jar','erez-social-e2e.jar')]:shutil.copyfile('/tmp/social-e2e-'+source,mods/target)
assert len(list(mods.glob('*.jar')))==84
shutil.copytree(Path('/opt/minecraft/erezcraft/staging/social-20261102-runtime1/data/config'),data/'config')
(data/'config/erez-social.json').write_text(json.dumps({'economyBridge':True,'chatBridge':False,'packVersion':'owned-e2e'}))
(data/'e2e-player.json').write_text(json.dumps({'uuid':owner}));(data/'eula.txt').write_text('eula=true\\n')
(data/'server.properties').write_text('level-name=economy-owned\\nlevel-seed=20261102\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=true\\nrcon.port=25575\\nrcon.password='+password+'\\n')
network='erez-social-e2e-private'
if subprocess.run(['docker','network','inspect',network],capture_output=True).returncode:r(['docker','network','create','--internal',network])
r(['docker','run','-d','--name',name,'--label','pro.erez.role=social-economy-e2e','--network',network,'--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',old['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
info=json.loads(r(['docker','inspect',name]))[0];assert not info['HostConfig']['PortBindings']
pginfo=json.loads(r(['docker','inspect',pg]))[0];assert pginfo['State']['Status']=='exited' and pginfo['Config']['Image']=='postgres:16-alpine' and pginfo['HostConfig']['NetworkMode']=='host'
r(['docker','start',pg]);print(json.dumps({'started':True,'ip':info['NetworkSettings']['Networks'][network]['IPAddress'],'public_ports':False,'production_changed':False}))
'''
tunnel=None
try:
 initial=remote(start);print(json.dumps(initial),flush=True)
 for port in [15461,15475]:
  with socket.socket() as probe:probe.bind(('127.0.0.1',port))
 tunnel=subprocess.Popen(['ssh.exe','-T','-N','-o','BatchMode=yes','-o','ExitOnForwardFailure=yes','-L','127.0.0.1:15461:127.0.0.1:15461','-L','127.0.0.1:15475:'+initial['ip']+':25575','minecraft'],stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE)
 results=[]
 for index,phase in enumerate(['commit','resume','finish']):
  if index:remote("assert (data/'.owned-social-e2e').is_file();(data/'social-e2e-ready.json').unlink(missing_ok=True);r(['docker','start',name]);print(json.dumps({'cold_started':True}))")
  ready=False
  for attempt in range(60):
   state=remote("x=json.loads(r(['docker','inspect',name]))[0];print(json.dumps({'state':x['State']['Status'],'ready':(data/'social-e2e-ready.json').exists()}))")
   if state['state']=='exited':raise RuntimeError('Owned economy server exited before readiness')
   if state['ready']:ready=True;break
   if attempt%6==0:print(json.dumps({'phase':phase,'waiting_for_owned_server':True}),flush=True)
   time.sleep(4)
  assert ready and tunnel.poll() is None
  env={**os.environ,'DISCORD_TOKEN':'owned-test-token','DISCORD_CLIENT_ID':'000000000000000000','DATABASE_URL':'postgresql://fixture:owned_fixture_only@127.0.0.1:15461/social_fixture?connection_limit=8','REDIS_URL':'redis://127.0.0.1:1','NO_COLOR':'1','EREZ_OWNED_E2E':'social-e2e-20261102','EREZ_E2E_UUID':owner,'EREZ_E2E_RCON':password,'EREZ_E2E_IDENTITY_TOKEN':identityToken,'EREZ_E2E_RESULT':str(E/(phase+'.json')),'EREZ_E2E_STOP':'1'}
  test=subprocess.run(['C:/Program Files/nodejs/node.exe',str(W/'node_modules/tsx/dist/cli.mjs'),str(R/'tools/social/EconomyE2E.ts'),phase],cwd=W,env=env,text=True,encoding='utf8',capture_output=True,timeout=75)
  (E/(phase+'.log')).write_text(test.stdout+test.stderr,encoding='utf8')
  assert test.returncode==0,(test.stdout+test.stderr)[-1600:]
  proof=json.loads((E/(phase+'.json')).read_text());assert proof['passed'];results.append(proof);print(json.dumps(proof),flush=True)
  for attempt in range(30):
   state=remote("print(json.dumps({'state':r(['docker','inspect','--format','{{.State.Status}}',name])}))")
   if state['state']=='exited':break
   time.sleep(1)
  assert state['state']=='exited','Owned server did not finish its clean save'
 result={'passed':True,'phases':results,'cold_restarts':2,'actual_game_sql_https':True,'production_wallets_changed':False,'discord_test_messages_sent':0,'backups_created':False}
 (E/'result.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result),flush=True)
finally:
 if tunnel is not None:tunnel.terminate();tunnel.wait(timeout=10)
 remote("""assert (data/'.owned-social-e2e').is_file()
x=json.loads(r(['docker','inspect',name]))[0];assert x['Config']['Labels']['pro.erez.role']=='social-economy-e2e'
if x['State']['Status']=='running':r(['docker','stop','--time','30',name])
r(['docker','stop',pg]);print(json.dumps({'own_fixtures_stopped':True,'production_changed':False}))""")
