"""Read-only verification from the live bot namespace; no Discord posts or game mutations."""
from pathlib import Path
import importlib.util,json
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
spec=importlib.util.spec_from_file_location('b',R/'tools/social/BublikRemote.py');b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)
js="""const {Rcon}=require('rcon-client');let raw='';process.stdin.on('data',x=>raw+=x);process.stdin.on('end',async()=>{let r;try{const v=JSON.parse(raw);r=await Rcon.connect({host:'erez-minecraft-rcon',port:25575,password:v.password,timeout:8000});const list=await r.send('list');const tps=await r.send('neoforge tps');console.log(JSON.stringify({connected:true,list_received:/players online/.test(list),tps_received:tps.includes('TPS'),tps}));}catch(e){console.log(JSON.stringify({connected:false,error:e.code||e.message}));process.exitCode=1;}finally{if(r)await r.end();}});"""
text=b.remote('''from pathlib import Path
import subprocess,json
secret=Path('/opt/bublik-n/secrets/minecraft-rcon/password').read_text().strip()
r=subprocess.run(['docker','exec','-i','bublik-bot','node','-e','''+repr(js)+'''],input=json.dumps({'password':secret}),capture_output=True,text=True,timeout=25)
result=json.loads(r.stdout) if r.stdout.strip() else {'connected':False,'process_exit':r.returncode,'error':r.stderr[-1200:]};result['bot_restarted']=False;result['game_restarted']=False;result['public_rcon_opened']=False
print(json.dumps(result))
''')
result=json.loads(text);(S/'private-rcon-check.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8');print(json.dumps(result));assert result['connected'] and result['list_received'] and result['tps_received']
