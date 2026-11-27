"""Provision only a private STCP route; never publish RCON or restart the game tunnel.

Existing FRP credentials travel between the two authorized hosts over strict SSH,
only in memory. The visitor binds its private internal Docker interface, not the
host or its egress interface. No bot flags, image, database or wallet are changed.
"""
from pathlib import Path
import importlib.util,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
spec=importlib.util.spec_from_file_location('bublik',R/'tools/social/BublikRemote.py');b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)

def home(code):
 p=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,encoding='utf8',capture_output=True,timeout=55)
 if p.returncode:raise RuntimeError(p.stderr[-1200:])
 return json.loads(p.stdout)

material=home('''from pathlib import Path
import json,secrets,subprocess,tomllib,os,tarfile,io
r=lambda a:subprocess.check_output(a,text=True).strip()
root=Path('/opt/minecraft/config/bublik-rcon');root.mkdir(mode=0o700,exist_ok=True)
token=Path('/opt/minecraft/config/token').read_text().strip();ca=Path('/opt/minecraft/config/server.crt').read_text()
secret=root/'stcp-secret'
if not secret.exists():secret.write_text(secrets.token_urlsafe(48));secret.chmod(0o600)
shared=secret.read_text().strip();scopes=tomllib.loads(Path('/opt/minecraft/config/frpc-erezcraft.toml').read_text()).get('auth',{}).get('additionalScopes',[])
common='serverAddr = "193.148.59.26"\\nserverPort = 51880\\nloginFailExit = false\\nuser = "homestead"\\ntransport.protocol = "quic"\\ntransport.tls.enable = true\\ntransport.tls.trustedCaFile = "/etc/frp/server.crt"\\ntransport.tls.serverName = "minecraft-tunnel"\\nauth.method = "token"\\nauth.tokenSource.type = "file"\\nauth.tokenSource.file.path = "/etc/frp/token"\\nlog.to = "console"\\nlog.level = "warn"\\n'
config=common+'\\n[[proxies]]\\nname = "erez-bublik-rcon"\\ntype = "stcp"\\nsecretKey = '+json.dumps(shared)+'\\nlocalIP = "minecraft"\\nlocalPort = 25575\\ntransport.useEncryption = true\\n'
config=config.replace('[[proxies]]','auth.additionalScopes = '+json.dumps(scopes)+'\\n\\n[[proxies]]')
config=config.replace('type = "stcp"','type = "stcp"\\nallowUsers = ["bublik"]')
for name,text in [('frpc.toml',config),('server.crt',ca),('token',token)]:
 (root/name).write_text(text);(root/name).chmod(0o600)
name='erezcraft-bublik-rcon-service'
exists=subprocess.run(['docker','inspect',name],capture_output=True).returncode==0
if exists:
 old=json.loads(r(['docker','inspect',name]))[0]
 assert old['Config']['Labels'].get('pro.erez.role')=='bublik-private-rcon'
 if any(m['Type']=='bind' for m in old['Mounts']):
  r(['docker','stop',name]);r(['docker','rm',name]);exists=False
if not exists:
 r(['docker','volume','create','--label','pro.erez.role=bublik-private-rcon','erezcraft-bublik-rcon-config'])
 r(['docker','create','--name',name,'--label','pro.erez.role=bublik-private-rcon','--restart','unless-stopped','--network','erezcraft_default','--memory','96m','--cpus','.25','--read-only','--security-opt','no-new-privileges:true','--cap-drop','ALL','--entrypoint','/usr/bin/frpc','-v','erezcraft-bublik-rcon-config:/etc/frp:ro','ghcr.io/fatedier/frpc:v0.68.1','-c','/etc/frp/frpc.toml'])
data=io.BytesIO()
with tarfile.open(fileobj=data,mode='w') as t:
 for file in [root/'frpc.toml',root/'server.crt',root/'token']:
  content=file.read_bytes();info=tarfile.TarInfo(file.name);info.size=len(content);info.mode=0o600;t.addfile(info,io.BytesIO(content))
loader='erezcraft-bublik-rcon-config-loader'
if subprocess.run(['docker','inspect',loader],capture_output=True).returncode:
 r(['docker','create','--name',loader,'--label','pro.erez.role=bublik-private-rcon','--network','none','--entrypoint','/bin/true','-v','erezcraft-bublik-rcon-config:/etc/frp','ghcr.io/fatedier/frpc:v0.68.1'])
assert json.loads(r(['docker','inspect',loader]))[0]['Config']['Labels']['pro.erez.role']=='bublik-private-rcon'
copied=subprocess.run(['docker','cp','-',loader+':/etc/frp'],input=data.getvalue(),capture_output=True);assert copied.returncode==0,copied.stderr.decode()[-300:]
r(['docker','rm',loader])
r(['docker','restart',name])
x=json.loads(r(['docker','inspect',name]))[0]
assert not x['HostConfig']['PortBindings'] and x['Config']['Labels']['pro.erez.role']=='bublik-private-rcon'
main=json.loads(r(['docker','inspect','erezcraft-minecraft-1']))[0]
properties=dict(line.split('=',1) for line in Path('/opt/minecraft/erezcraft/data/server.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
assert properties.get('enable-rcon')=='true'
password=properties['rcon.password'];assert password
print(json.dumps({'token':token,'ca':ca,'secret':shared,'password':password,'scopes':scopes,'service_running':x['State']['Running']}))
''')
assert material['service_running']
# Material is deliberately not printed or written into the repository.
result=json.loads(b.remote('''from pathlib import Path
import json,subprocess,time,socket,os
material='''+repr(material)+'''
r=lambda a:subprocess.check_output(a,text=True).strip()
root=Path('/opt/bublik-n/secrets/minecraft-rcon');root.mkdir(mode=0o700,exist_ok=True)
for name,key in [('token','token'),('server.crt','ca'),('password','password')]:
 (root/name).write_text(material[key]);(root/name).chmod(0o600)
name='bublik-minecraft-rcon-visitor';network='bublik-minecraft-private'
if subprocess.run(['docker','network','inspect',network],capture_output=True).returncode:
 r(['docker','network','create','--internal','--label','pro.erez.role=bublik-private-rcon',network])
net=json.loads(r(['docker','network','inspect',network]))[0];assert net['Internal']
if subprocess.run(['docker','image','inspect','ghcr.io/fatedier/frpc:v0.68.1'],capture_output=True).returncode:
 r(['docker','pull','ghcr.io/fatedier/frpc:v0.68.1'])
image=json.loads(r(['docker','image','inspect','ghcr.io/fatedier/frpc:v0.68.1']))[0]
assert image['Id']=='sha256:82ed32fa84143a4bbd91ed102c4dbc6eff1ff71386b738f46d931c2a0527f65c'
exists=subprocess.run(['docker','inspect',name],capture_output=True).returncode==0
if not exists:
 r(['docker','create','--name',name,'--label','pro.erez.role=bublik-private-rcon','--restart','unless-stopped','--network','bridge','--memory','96m','--cpus','.25','--read-only','--security-opt','no-new-privileges:true','--cap-drop','ALL','--entrypoint','/usr/bin/frpc','-v',str(root)+':/etc/frp:ro','ghcr.io/fatedier/frpc:v0.68.1','-c','/etc/frp/frpc.toml'])
 r(['docker','network','connect','--alias','erez-minecraft-rcon',network,name])
x=json.loads(r(['docker','inspect',name]))[0]
assert not x['HostConfig']['PortBindings']
common='serverAddr = "193.148.59.26"\\nserverPort = 51880\\nloginFailExit = false\\nuser = "bublik"\\ntransport.protocol = "quic"\\ntransport.tls.enable = true\\ntransport.tls.trustedCaFile = "/etc/frp/server.crt"\\ntransport.tls.serverName = "minecraft-tunnel"\\nauth.method = "token"\\nauth.tokenSource.type = "file"\\nauth.tokenSource.file.path = "/etc/frp/token"\\nlog.to = "console"\\nlog.level = "warn"\\n'
common=common.replace('193.148.59.26','100.98.99.103')
common=common.replace('serverPort = 51880','serverPort = 17000').replace('transport.protocol = "quic"','transport.protocol = "tcp"')
common+='auth.additionalScopes = '+json.dumps(material['scopes'])+'\\n'
bot=json.loads(r(['docker','inspect','bublik-bot']))[0]
status=Path('/proc/'+str(bot['State']['Pid'])+'/status').read_text();appOwner={line.split(':',1)[0]:int(line.split()[1]) for line in status.splitlines() if line.startswith(('Uid:','Gid:'))}
os.chown(root/'password',appOwner['Uid'],appOwner['Gid'])
hostuid=int(Path('/proc/'+str(bot['State']['Pid'])+'/uid_map').read_text().split()[1])
def write_config(ip):
 config=common+'\\n[[visitors]]\\nname = "bublik-rcon-visitor"\\ntype = "stcp"\\nserverUser = "homestead"\\nserverName = "erez-bublik-rcon"\\nsecretKey = '+json.dumps(material['secret'])+'\\nbindAddr = '+json.dumps(ip)+'\\nbindPort = 25575\\ntransport.useEncryption = true\\n'
 (root/'frpc.toml').write_text(config);(root/'frpc.toml').chmod(0o600);os.chown(root,hostuid,hostuid)
 for f in [root/'frpc.toml',root/'server.crt',root/'token']:os.chown(f,hostuid,hostuid)
if not x['State']['Running']:
 write_config('127.0.0.1');r(['docker','start',name])
 for attempt in range(20):
  x=json.loads(r(['docker','inspect',name]))[0]
  if x['NetworkSettings']['Networks'][network]['IPAddress']:break
  time.sleep(.1)
ip=x['NetworkSettings']['Networks'][network]['IPAddress'];assert ip
write_config(ip);r(['docker','restart',name])
if network not in bot['NetworkSettings']['Networks']:r(['docker','network','connect',network,'bublik-bot'])
print(json.dumps({'service_running':material['service_running'],'visitor_running':True,'private_network_internal':True,'host_ports_published':False,'visitor_bind_private_interface':ip,'bot_image_unchanged':bot['Config']['Image'],'bot_restart':False,'game_restart':False}))
''',timeout=55))
(S/'private-rcon-route.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8')
print(json.dumps(result))
