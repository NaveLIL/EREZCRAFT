"""Read Minecraft status from inside an owned disposable container namespace."""
from pathlib import Path
import argparse,json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1';p=argparse.ArgumentParser();p.add_argument('run');a=p.parse_args();assert a.run.isalnum()
inside=r'''import socket,struct,json
def v(n):return bytes([n]) if n<128 else bytes([(n&127)|128])+v(n>>7)
out={}
for host in ['127.0.0.1','::1']:
 try:
  s=socket.create_connection((host,25565),2);s.settimeout(2);p=v(0)+v(767)+v(9)+b'127.0.0.1'+struct.pack('!H',25565)+v(1);s.sendall(v(len(p))+p+b'\x01\x00');d=s.recv(32768);s.close();out[host]={'bytes':len(d),'prefix':d[:100].decode(errors='replace')}
 except Exception as e:out[host]={'error':str(e)}
print(json.dumps(out))
'''
code='run='+repr(a.run)+'\ninside='+repr(inside)+'\n'+'''from pathlib import Path
import json,subprocess,time
data=Path('/opt/minecraft/erezcraft/staging/ntm-20261105-'+run+'/data');assert (data/'.owned-ntm-probe').is_file()
name='erezcraft-ntm-20261105-'+run
for attempt in range(32):
 log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else ''
 if 'Done (' in log:break
 time.sleep(5)
r=subprocess.run(['docker','exec',name,'python3','-c',inside],capture_output=True,text=True,timeout=15)
assert r.returncode==0,r.stderr
print(r.stdout)
'''
r=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=code,text=True,capture_output=True,timeout=190);assert r.returncode==0,r.stderr[-1500:]
d=json.loads(r.stdout);(S/(a.run+'-inside-status.json')).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
