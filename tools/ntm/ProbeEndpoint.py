"""Read-only Minecraft status over the owned test socket and a diagnostic SSH tunnel."""
from pathlib import Path
import argparse,json,socket,struct,subprocess,time
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='network2');a=p.parse_args();assert a.run.isalnum()
source="""import socket,struct,json
def v(n):return bytes([n]) if n<128 else bytes([(n&127)|128])+v(n>>7)
def ping(port):
 p=v(0)+v(767)+v(9)+b'127.0.0.1'+struct.pack('!H',port)+v(1)
 s=socket.create_connection(('127.0.0.1',port),5);s.settimeout(5);s.sendall(v(len(p))+p+b'\\x01\\x00');d=s.recv(32768);s.close();return len(d)
"""
inspection="""from pathlib import Path
import subprocess
data=Path('/opt/minecraft/erezcraft/staging/ntm-20261105-network2/data');assert (data/'.owned-ntm-probe').is_file()
props=dict(l.split('=',1) for l in (data/'server.properties').read_text().splitlines() if '=' in l and not l.startswith('#'))
out={'properties':{k:props.get(k) for k in ['server-port','server-ip','enable-status','online-mode']},'listen_log':[l for l in (data/'logs/latest.log').read_text(errors='replace').splitlines() if any(t in l for t in ['Starting Minecraft server on','bind to port','Sable UDP','UDP server'])]}
container=json.loads(subprocess.check_output(['docker','inspect','erezcraft-ntm-20261105-network2'],text=True))[0];out['container_ip']=container['NetworkSettings']['Networks']['bridge']['IPAddress']
def direct(host,port):
 p=v(0)+v(767)+v(9)+b'127.0.0.1'+struct.pack('!H',port)+v(1)
 s=socket.create_connection((host,port),5);s.settimeout(5);s.sendall(v(len(p))+p+b'\\x01\\x00');d=s.recv(32768);s.close();return len(d)
try:out['docker_ip_status_bytes']=direct(out['container_ip'],25565)
except Exception as e:out['docker_ip_status_error']=str(e)
out['container_listeners']=subprocess.check_output(['docker','exec','erezcraft-ntm-20261105-network2','sh','-c','cat /proc/net/tcp /proc/net/tcp6'],text=True)
inside=subprocess.run(['docker','exec','erezcraft-ntm-20261105-network2','python3','-c',inside_source],text=True,capture_output=True,timeout=12);out['inside_status_code']=inside.returncode;out['inside_status_output']=inside.stdout.strip();out['inside_status_error']=inside.stderr[-500:]
try:out['remote_status_bytes']=ping(26750)
except Exception as e:out['remote_status_error']=str(e)
print(json.dumps(out))
"""
inspection=inspection.replace('network2',a.run)
inside=source+"print(json.dumps({'container_loopback_status_bytes':ping(25565)}))"
remote=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=source+'inside_source='+repr(inside)+'\n'+inspection,text=True,capture_output=True,timeout=30)
assert remote.returncode==0,remote.stderr[-1000:]
report=json.loads(remote.stdout)
log=S/'owned-forward-diagnostic.txt'
with log.open('w') as stderr:
 child=subprocess.Popen(['ssh.exe','-v','-N','-T','-o','BatchMode=yes','-o','ExitOnForwardFailure=yes','-L','127.0.0.1:26748:127.0.0.1:26750','minecraft'],stderr=stderr,stdout=subprocess.DEVNULL,creationflags=subprocess.CREATE_NO_WINDOW)
 try:
  time.sleep(1);namespace={};exec(source,namespace)
  try:report['tunnel_status_bytes']=namespace['ping'](26748)
  except Exception as e:report['tunnel_error']=str(e)
 finally:
  if child.poll() is None:child.terminate();child.wait(timeout=10)
report['ssh_forward_errors']=[l for l in log.read_text(errors='replace').splitlines() if any(s in l.lower() for s in ['open failed','prohibited','refused','failed:','forwarding failed'])]
(S/'owned-endpoint-diagnostic.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
