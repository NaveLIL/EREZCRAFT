from pathlib import Path
import json,sys
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';sys.path.insert(0,str(R/'tools/social'));from BublikRemote import remote
js="""(async()=>{const rows=[];for(const id of ['1390368736485310472','1423940335049904201','1500478132573048975']){const response=await fetch('https://discord.com/api/v10/guilds/'+id+'/channels',{headers:{Authorization:'Bot '+process.env.DISCORD_TOKEN},signal:AbortSignal.timeout(7000)});const data=await response.json();const selected=response.ok?data.filter(c=>/minecraft|майн|сервер|erezcraft|статус|чат-на/i.test(c.name)):[];const parents=new Set(selected.filter(c=>c.type===4).map(c=>c.id));const channels=response.ok?data.filter(c=>selected.includes(c)||parents.has(c.parent_id)).map(c=>({id:c.id,name:c.name,type:c.type,parent:c.parent_id})):[];rows.push({guild:id,status:response.status,channels});}console.log('EREZ_ROUTE='+JSON.stringify({rows}));})().catch(e=>{console.error(e.message);process.exit(1)});"""
text=remote('js='+repr(js)+'\n'+'''import subprocess
p=subprocess.run(['docker','exec','bublik-bot','node','-e',js],text=True,capture_output=True,timeout=35)
assert p.returncode==0,(p.stdout+p.stderr)[-1000:]
print(next(l.split('=',1)[1] for l in p.stdout.splitlines() if l.startswith('EREZ_ROUTE=')))
''',timeout=50)
(S/'discord-current-routing.json').write_text(text,encoding='utf8');print(text)
