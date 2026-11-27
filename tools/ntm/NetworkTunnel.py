"""Loopback TCP/UDP through SSH and docker exec, without Docker bridge routing."""
from pathlib import Path
import argparse,base64,json,os,shlex,socket,struct,subprocess,threading,time
R=Path(__file__).resolve().parents[2];p=argparse.ArgumentParser();p.add_argument('name');p.add_argument('--run',required=True);a=p.parse_args();profile=R/'.verification'/a.name
assert a.name.startswith('ntm-native-') and a.run.isalnum() and (profile/'.owned-ntm-native').is_file() and (profile/'.ntm-network-address').read_text().strip()=='127.0.0.1:26749'
container='erezcraft-ntm-20261105-'+a.run
check="from pathlib import Path;import subprocess;assert Path('/opt/minecraft/erezcraft/staging/ntm-20261105-"+a.run+"/data/.owned-ntm-probe').is_file();assert subprocess.check_output(['docker','inspect','--format','{{.State.Running}}','"+container+"'],text=True).strip()=='true'"
subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=check,text=True,check=True,timeout=15)
stop=threading.Event();counts={'tcp_connections':0,'udp_sent':0,'udp_received':0};errors=[];children=[];peer=[None]
log=(profile/'owned-network-ssh-errors.txt').open('wb')
def spawn(code):
    encoded=base64.b64encode(code.encode()).decode();command='docker exec -i '+container+' python3 -u -c '+shlex.quote('import base64;exec(base64.b64decode('+repr(encoded)+'))')
    child=subprocess.Popen(['ssh.exe','-T','-o','BatchMode=yes','-o','ServerAliveInterval=15','minecraft',command],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=log,creationflags=subprocess.CREATE_NO_WINDOW);children.append(child);return child
tcp=socket.socket();tcp.bind(('127.0.0.1',26749));tcp.listen(4);tcp.settimeout(.5)
udp=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);udp.bind(('127.0.0.1',26749));udp.settimeout(.5)
tcp_code="""import socket,os,sys,threading
s=socket.create_connection(('127.0.0.1',25565),5)
def upload():
 while True:
  data=os.read(0,65536)
  if not data:break
  s.sendall(data)
 try:s.shutdown(socket.SHUT_WR)
 except OSError:pass
threading.Thread(target=upload,daemon=True).start()
while True:
 data=s.recv(65536)
 if not data:break
 sys.stdout.buffer.write(data);sys.stdout.buffer.flush()
"""
def tcp_client(client):
    child=spawn(tcp_code)
    def upload():
        try:
            while not stop.is_set():
                data=client.recv(65536)
                if not data:break
                child.stdin.write(data);child.stdin.flush()
        except (OSError,ValueError):pass
        finally:
            try:child.stdin.close()
            except OSError:pass
    threading.Thread(target=upload,daemon=True).start()
    try:
        while not stop.is_set():
            data=os.read(child.stdout.fileno(),65536)
            if not data:break
            client.sendall(data)
    finally:
        client.close()
        if child.poll() is None:child.terminate()
def accept():
    while not stop.is_set():
        try:client,_=tcp.accept()
        except socket.timeout:continue
        except OSError:break
        counts['tcp_connections']+=1;threading.Thread(target=tcp_client,args=(client,),daemon=True).start()
threading.Thread(target=accept,daemon=True).start()
udp_code="""import socket,struct,sys,threading,os
s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);s.connect(('127.0.0.1',25565))
def exact(n):
 d=b''
 while len(d)<n:
  p=sys.stdin.buffer.read(n-len(d))
  if not p:os._exit(0)
  d+=p
 return d
def upload():
 while True:
  n=struct.unpack('!I',exact(4))[0]
  if n>65507:os._exit(2)
  s.send(exact(n))
threading.Thread(target=upload,daemon=True).start()
while True:
 try:data=s.recv(65507)
 except ConnectionRefusedError:continue
 sys.stdout.buffer.write(struct.pack('!I',len(data))+data);sys.stdout.buffer.flush()
"""
relay=spawn(udp_code)
def exact(stream,n):
    data=b''
    while len(data)<n:
        part=stream.read(n-len(data))
        if not part:return None
        data+=part
    return data
def receive():
    try:
        while not stop.is_set():
            raw=exact(relay.stdout,4)
            if raw is None:break
            n=struct.unpack('!I',raw)[0];assert n<=65507;data=exact(relay.stdout,n)
            if data is None:break
            if peer[0]:udp.sendto(data,peer[0]);counts['udp_received']+=1
    except Exception as e:
        if not stop.is_set():errors.append(str(e))
threading.Thread(target=receive,daemon=True).start()
proof=dict(local='127.0.0.1:26749',remote='container-loopback:25565',container=container,tcp_and_udp=True,namespace_relay=True,public_port_opened=False)
def save():(profile/'network-tunnel.json').write_text(json.dumps(dict(proof,**counts,owned_ssh_pids=[c.pid for c in children],errors=errors),indent=2)+'\n')
try:
    time.sleep(1);assert relay.poll() is None;save();print(json.dumps(proof),flush=True);start=time.monotonic()
    while not (profile/'ntm-native-validation.json').exists() and not (profile/'.ntm-network-tunnel-stop').exists():
        assert relay.poll() is None,'Owned UDP SSH relay exited'
        if time.monotonic()-start>1100:raise TimeoutError('Owned namespace relay deadline')
        try:data,address=udp.recvfrom(65507)
        except socket.timeout:continue
        if peer[0] is not None and address!=peer[0]:raise RuntimeError('Only one owned UDP peer is allowed')
        peer[0]=address;relay.stdin.write(struct.pack('!I',len(data))+data);relay.stdin.flush();counts['udp_sent']+=1;save()
finally:
    stop.set();save();tcp.close();udp.close()
    for child in children:
        if child.poll() is None:child.terminate()
    for child in children:
        try:child.wait(timeout=10)
        except subprocess.TimeoutExpired:child.kill();child.wait()
    log.close()
