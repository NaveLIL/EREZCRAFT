from pathlib import Path
import json,sys,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
js="""const fs=require('fs');const{Rcon}=require('rcon-client');(async()=>{let c;const result={connected:false};try{c=new Rcon({host:'erez-minecraft-rcon',port:25575,password:fs.readFileSync('/run/secrets/minecraft-rcon-password','utf8').trim(),timeout:2500});c.on('error',e=>result.socketError=e.code||'socket_error');await c.connect();result.connected=true;result.tps=(await c.send('neoforge tps')).includes('TPS');}catch(e){result.error=e.code||e.message;}finally{if(c){await c.end().catch(()=>{});c.socket?.destroy();}console.log('EREZ_RCON_ROUTE='+JSON.stringify(result));}})();"""
fin=json.loads(remote('js='+repr(js)+'\n'+'''import json,subprocess
r=lambda a:subprocess.check_output(a,text=True).strip()
x=json.loads(r(['docker','inspect','bublik-minecraft-rcon-visitor']))[0]
p=subprocess.run(['docker','exec','bublik-bot','node','-e',js],capture_output=True,text=True,timeout=10)
line=next((l for l in p.stdout.splitlines() if l.startswith('EREZ_RCON_ROUTE=')),None)
print(json.dumps(dict(visitor_state=x['State']['Status'],networks={n:v['IPAddress'] for n,v in x['NetworkSettings']['Networks'].items()},visitor_logs=r(['docker','logs','--tail','12','bublik-minecraft-rcon-visitor'])[-2000:],probe=json.loads(line.split('=',1)[1]) if line else {'error':p.stderr[-500:]})))
''',timeout=30))
code='''import subprocess,json
r=lambda a:subprocess.check_output(a,text=True).strip()
x=json.loads(r(['docker','inspect','erezcraft-bublik-rcon-service']))[0]
print(json.dumps(dict(service=x['State']['Status'],service_logs=r(['docker','logs','--tail','12','erezcraft-bublik-rcon-service'])[-2000:],minecraft=json.loads(r(['docker','inspect','--format','{{json .State}}','erezcraft-minecraft-1']))['Health']['Status'])))
'''
p=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,text=True,encoding='utf8',capture_output=True,timeout=20)
home=json.loads(p.stdout) if p.returncode==0 else {'reachable':False,'error':p.stderr[-500:]}
result={'finnish':fin,'home':home};(S/'bot-rcon-route-now.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result))
