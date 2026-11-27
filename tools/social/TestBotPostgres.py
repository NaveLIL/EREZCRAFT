"""Real financial concurrency tests on an isolated PostgreSQL, never production data."""
from pathlib import Path
import hashlib,json,os,re,subprocess,tarfile
R=Path(__file__).resolve().parents[2];W=Path('D:/repos/bublik-worktrees/minecraft-social-economy');S=R/'.verification/social-economy-r1/finance-postgres';S.mkdir(parents=True,exist_ok=True)
schema=(W/'prisma/schema.prisma').read_text(encoding='utf8')
models='\n\n'.join(re.search(r'model '+name+r' \{.*?^\}',schema,re.M|re.S).group(0) for name in ['OperationClaim','EconomyProfile','EconomyTransaction'])
(S/'schema.prisma').write_text('datasource db {\n provider = "postgresql"\n url = env("DATABASE_URL")\n}\n'+models+'\n',encoding='utf8')
env={**os.environ,'PRISMA_GENERATE_SKIP_AUTOINSTALL':'1','DATABASE_URL':'postgresql://fixture:fixture@127.0.0.1:1/social_fixture'}
sql=subprocess.check_output(['C:/Program Files/nodejs/node.exe',str(W/'node_modules/prisma/build/index.js'),'migrate','diff','--from-empty','--to-schema-datamodel',str(S/'schema.prisma'),'--script'],cwd=W,env=env,encoding='utf8')
(S/'schema.sql').write_text(sql,encoding='utf8')
files=['src/modules/minecraft/services/shekel-ledger.ts','tests/minecraft/shekel-postgres.test.ts']
compile_script="const fs=require('node:fs'),path=require('node:path'),ts=require("+json.dumps(str(W/'node_modules/typescript'))+");const root="+json.dumps(str(W))+",dest="+json.dumps(str(S/'payload'))+";for(const p of "+json.dumps(files)+"){const target=path.join(dest,p.replace(/\\.ts$/,'.js'));fs.mkdirSync(path.dirname(target),{recursive:true});fs.writeFileSync(target,ts.transpileModule(fs.readFileSync(path.join(root,p),'utf8'),{compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS,esModuleInterop:true}}).outputText)}"
subprocess.run(['C:/Program Files/nodejs/node.exe','-e',compile_script],check=True)
subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(S/'schema.sql'),'minecraft:/tmp/erez-social-finance-schema.sql'],check=True,timeout=50)
digest=hashlib.sha256((S/'schema.sql').read_bytes()).hexdigest()
code='''from pathlib import Path
import json,subprocess,hashlib,time,shutil,socket
root=Path('/opt/minecraft/erezcraft/staging/social-finance-20261102-pg2')
resume=root.exists()
if resume:assert (root/'.owned-social-finance').is_file()
assert int(next(l.split()[1] for l in open('/proc/meminfo') if l.startswith('MemAvailable:')))>4*1024*1024
assert shutil.disk_usage(root.parent).free>4*1024**3
schema=Path('/tmp/erez-social-finance-schema.sql');assert hashlib.sha256(schema.read_bytes()).hexdigest()==DIGEST
root.mkdir(parents=True,exist_ok=True);(root/'.owned-social-finance').write_text('Only synthetic shekel transactions. No production data or credentials.')
shutil.copyfile(schema,root/'schema.sql')
def run(args,**kw):return subprocess.run(args,text=True,capture_output=True,check=True,timeout=120,**kw)
pg='erez-social-postgres-20261102-pg2'
old=Path('/opt/minecraft/erezcraft/staging/social-finance-20261102-pg1')
if (old/'.owned-social-finance').is_file():run(['docker','stop','erez-social-postgres-20261102'])
with socket.socket() as s:s.bind(('127.0.0.1',15461))
if resume:
 info=json.loads(run(['docker','inspect',pg]).stdout)[0]
 assert info['State']['Status']=='exited' and info['Config']['Image']=='postgres:16-alpine' and info['HostConfig']['NetworkMode']=='host'
 run(['docker','start',pg])
else:run(['docker','run','-d','--name',pg,'--network','host','--memory','256m','--cpus','0.5','--tmpfs','/var/lib/postgresql/data:rw,size=192m','-e','POSTGRES_USER=fixture','-e','POSTGRES_PASSWORD=owned_fixture_only','-e','POSTGRES_DB=social_fixture','-v',str(root/'schema.sql')+':/docker-entrypoint-initdb.d/001.sql:ro','postgres:16-alpine','postgres','-c','listen_addresses=127.0.0.1','-p','15461'])
ready=False
for i in range(15):
 p=subprocess.run(['docker','exec',pg,'pg_isready','-h','127.0.0.1','-p','15461','-U','fixture','-d','social_fixture'],capture_output=True,text=True)
 if p.returncode==0:ready=True;break
 time.sleep(1)
assert ready
with socket.create_connection(('127.0.0.1',15461),timeout=3) as probe:
 probe.sendall(bytes.fromhex('0000000804d2162f'));assert probe.recv(1) in [b'S',b'N']
result={'started':True,'production_changed':False,'root':str(root),'postgres':pg,'public_ports':False,'memory_limit_mb':256}
(root/'start.json').write_text(json.dumps(result));print(json.dumps(result))
'''.replace('DIGEST',repr(digest))
p=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,encoding='utf8',capture_output=True,timeout=180)
assert p.returncode==0,p.stderr[-2000:]
(S/'start.json').write_text(p.stdout,encoding='utf8');print(p.stdout)
tunnel=subprocess.Popen(['ssh.exe','-T','-N','-o','BatchMode=yes','-o','ExitOnForwardFailure=yes','-L','127.0.0.1:15461:127.0.0.1:15461','minecraft'],stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE)
try:
 import socket,time
 connected=False
 for attempt in range(20):
  if tunnel.poll() is not None:raise RuntimeError(tunnel.stderr.read().decode()[-1000:])
  try:
   with socket.create_connection(('127.0.0.1',15461),timeout=1) as probe:
    probe.sendall(bytes.fromhex('0000000804d2162f'));assert probe.recv(1) in [b'S',b'N'];connected=True;break
  except OSError:time.sleep(0.2)
 assert connected,'Owned PostgreSQL tunnel unavailable'
 testenv={**os.environ,'EREZ_SHEKEL_OWNED_POSTGRES':'social-fixture-20261102','DATABASE_URL':'postgresql://fixture:owned_fixture_only@127.0.0.1:15461/social_fixture?connection_limit=12'}
 result=subprocess.run(['C:/Program Files/nodejs/node.exe',str(W/'node_modules/tsx/dist/cli.mjs'),'--test','tests/minecraft/shekel-postgres.test.ts'],cwd=W,env=testenv,text=True,encoding='utf8',capture_output=True,timeout=100)
 (S/'tests.log').write_text(result.stdout+result.stderr,encoding='utf8')
 proof={'passed':result.returncode==0,'postgres':'16-alpine','isolation':'new synthetic schema, private SSH loopback','production_changed':False}
 (S/'result.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8')
 print(json.dumps({**proof,'tail':(result.stdout+result.stderr).splitlines()[-25:]}))
finally:
 tunnel.terminate();tunnel.wait(timeout=8)
 transport=tunnel.stderr.read().decode(errors='replace');(S/'tunnel.log').write_text(transport,encoding='utf8')
 if transport.strip():print(json.dumps({'tunnel':transport[-1500:]}))
 stop="import subprocess\nsubprocess.run(['docker','stop','erez-social-postgres-20261102-pg2'],check=True,capture_output=True)"
 subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=stop,text=True,capture_output=True,timeout=30)
raise SystemExit(result.returncode)
