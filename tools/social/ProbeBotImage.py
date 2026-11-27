"""Exercise the exact protected image without Discord login or production SQL writes."""
from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
proof=json.loads((S/'bot-overlay.json').read_text(encoding='utf8'))
inventory="const fs=require('fs'),c=require('crypto'),o={};function scan(p){for(const e of fs.readdirSync(p,{withFileTypes:true})){const f=p+'/'+e.name;if(e.isDirectory())scan(f);else if(e.isFile())o[f.slice(5)]=c.createHash('sha256').update(fs.readFileSync(f)).digest('hex');}}scan('/app/dist');console.log(JSON.stringify(o));"
js="""const fs=require('fs'),c=require('crypto'),o={};function scan(p){for(const e of fs.readdirSync(p,{withFileTypes:true})){const f=p+'/'+e.name;if(e.isDirectory())scan(f);else if(e.isFile())o[f.slice(5)]=c.createHash('sha256').update(fs.readFileSync(f)).digest('hex');}}scan('/app/dist');
(async()=>{const paths=JSON.parse(process.env.EREZ_PROBE_FILES);for(const p of paths)require('/app/'+p);const r=require('/app/dist/modules/minecraft/services/rcon-service.js');if(r.validateRconCommand('stop').ok)throw Error('unsafe command accepted');r.startRconService();try{const tps=await r.executeRconCommand('neoforge tps');if(!tps.success||!tps.response?.includes('TPS'))throw Error('RCON probe');const {ErezIdentityClient}=require('/app/dist/modules/minecraft/services/erez-identity.js');const id=await ErezIdentityClient.configured();if(!id||await id.resolve('11111111-1111-4111-8111-111111111111')!==null)throw Error('Identity negative result');console.log('EREZ_PROBE_RESULT='+JSON.stringify({passed:true,inventory:o,protectedRuntimeImports:true,actualRcon:true,actualHttpsIdentity:true,secretReadAsNode:true,unsafeCommandDenied:true,discordLogin:false,productionSqlWrites:false}));}finally{await r.stopRconService();}})().then(()=>process.exit(0)).catch(e=>{console.error('EREZ_PROBE_FAILED '+e.message);process.exit(1);});"""
result=json.loads(remote('info='+repr(proof)+'\ninventory='+repr(inventory)+'\njs='+repr(js)+'\n'+'''from pathlib import Path
import json,subprocess
r=lambda a:subprocess.check_output(a,text=True).strip()
image=json.loads(r(['docker','image','inspect',info['tag']]))[0];assert image['Config']['Labels']['org.opencontainers.image.revision']==info['sourceRevision']
base=json.loads(r(['docker','inspect','bublik-bot']))[0];assert base['Image']==info['baseImageId']
original=json.loads(r(['docker','exec','bublik-bot','node','-e',inventory]))
name='bublik-minecraft-social-probe'
assert subprocess.run(['docker','inspect',name],capture_output=True).returncode!=0
env={'DISCORD_TOKEN':'owned-probe-token','DISCORD_CLIENT_ID':'000000000000000000','DATABASE_URL':'postgresql://fixture:fixture@127.0.0.1:1/fixture','REDIS_URL':'redis://127.0.0.1:1','RCON_HOST':'erez-minecraft-rcon','RCON_PORT':'25575','RCON_PASSWORD':'deliberately-wrong-fallback','RCON_PASSWORD_FILE':'/run/secrets/minecraft-rcon-password','EREZ_ID_ORIGIN':'https://auth.erezcraft.com/','EREZ_ID_IDENTITY_TOKEN_FILE':'/run/secrets/erez-id-identity-token','EREZ_PROBE_FILES':json.dumps(list(info['files'])),'NODE_OPTIONS':'--max-old-space-size=160','NO_COLOR':'1'}
args=['docker','create','--name',name,'--label','pro.erez.role=social-protected-probe','--network','bublik-n_default','--memory','256m','--cpus','.5','--entrypoint','node','-v','/opt/bublik-n/secrets/minecraft-rcon/password:/run/secrets/minecraft-rcon-password:ro','-v','/opt/bublik-n/secrets/erez-id-identity-token:/run/secrets/erez-id-identity-token:ro']
for k,v in env.items():args+=['-e',k+'='+v]
args += [info['tag'],'-e',js]
r(args);r(['docker','network','connect','bublik-minecraft-private',name])
try:
 p=subprocess.run(['docker','start','-a',name],capture_output=True,text=True,timeout=35)
 lines=p.stdout.splitlines();line=next((l for l in lines if l.startswith('EREZ_PROBE_RESULT=')),None)
 assert p.returncode==0 and line,(p.stdout+p.stderr)[-2200:]
 result=json.loads(line.split('=',1)[1]);current=result.pop('inventory')
 changed={n for n in original if current[n]!=original[n]};added=set(info['files'])-set(original)
 assert set(current)==set(original)|added
 assert changed<=set(info['files'])
 for n,h in info['files'].items():assert current[n]==h
 result.update(image=image['Id'],tag=info['tag'],protected_files=len(info['files']),unchanged_runtime_files=sum(1 for n in original if n not in info['files']),source_revision=info['sourceRevision'],other_modules_unchanged=True)
 print(json.dumps(result))
finally:
 x=json.loads(r(['docker','inspect',name]))[0];assert x['Config']['Labels']['pro.erez.role']=='social-protected-probe'
 if x['State']['Running']:r(['docker','stop','--time','5',name])
 r(['docker','rm',name])
''',timeout=55))
(S/'bot-protected-runtime.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
