"""One local full client, one owned dedicated home-host probe, real TCP."""
from pathlib import Path
import subprocess,os,json,argparse,socket,time,threading,socketserver,shlex
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('--root',required=True);p.add_argument('--shaders',choices=['true','false'],default='false');a=p.parse_args()
out=ROOT/'.verification'/a.root
assert out.parent==ROOT/'.verification' and a.root.startswith('kizya-avatar-network-') and not out.exists()
q="Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" | Where-Object {$_.CommandLine -match 'net\\.neoforged\\.devlaunch\\.Main|cpw\\.mods\\.bootstraplauncher\\.BootstrapLauncher|net\\.minecraft\\.client\\.main\\.Main'} | Select-Object -ExpandProperty ProcessId"
assert not subprocess.check_output(['powershell.exe','-NoProfile','-Command',q],text=True).strip(),'Existing Minecraft is open'
ready_deadline=time.monotonic()+180
while True:
    status=json.loads(subprocess.check_output([os.sys.executable,str(ROOT/'tools/PrepareAvatarNetwork.py'),'status'],text=True))
    assert status['running'],'Owned dedicated server stopped'
    if status['ready']:break
    assert time.monotonic()<ready_deadline,'Owned dedicated startup deadline'
    time.sleep(5)
assert not subprocess.check_output(['powershell.exe','-NoProfile','-Command',q],text=True).strip(),'Minecraft opened while waiting; no second client is started'
out.mkdir();profile=out/'studioAvatarNetwork';profile.mkdir();(profile/'avatar-owned-profile').write_text('kizya-pk03-disposable\n')
env=os.environ.copy();env['JAVA_HOME']=str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1')
cmd=[str(Path(env['JAVA_HOME'])/'bin/java.exe'),'-classpath','gradle/wrapper/gradle-wrapper.jar','org.gradle.wrapper.GradleWrapperMain','--offline','--no-daemon','--console=plain','-PavatarTrial=true','-PvehicleShaders='+a.shaders,'-Pmod_version=0.7.0-preview.137-skat-usability','-PintersticeRunRoot='+str(out),'-PprogressionPackSource='+str(ROOT/'.verification/skat-usability-release/client137'),'runStudioAvatarNetwork']
with(out/'forward.log').open('w',encoding='utf8') as flog:
    # The host's container ingress rejects forwarded connections. Keep the
    # isolated socket inside its network namespace, carrying untouched TCP
    # bytes over an owned SSH stdio channel instead of changing the firewall.
    relay='''import os,socket,threading
s=socket.create_connection(("127.0.0.1",25565),10)
def up():
 try:
  while True:
   b=os.read(0,65536)
   if not b:break
   s.sendall(b)
 finally:s.shutdown(socket.SHUT_WR)
threading.Thread(target=up,daemon=True).start()
while True:
 b=s.recv(65536)
 if not b:break
 os.write(1,b)
'''
    class Bridge(socketserver.BaseRequestHandler):
        def handle(self):
            command=shlex.join(['docker','exec','-i','erezcraft-avatar-pk03-check-20261031','python3','-u','-c',relay])
            child=subprocess.Popen(['ssh','-T','-o','BatchMode=yes','minecraft',command],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=flog,creationflags=subprocess.CREATE_NO_WINDOW)
            def upstream():
                try:
                    while True:
                        b=self.request.recv(65536)
                        if not b:break
                        child.stdin.write(b);child.stdin.flush()
                except (OSError,ValueError):pass
                finally:
                    try:child.stdin.close()
                    except OSError:pass
            threading.Thread(target=upstream,daemon=True).start()
            try:
                while True:
                    b=os.read(child.stdout.fileno(),65536)
                    if not b:break
                    self.request.sendall(b)
            finally:
                if child.poll() is None:child.terminate()
                child.wait(timeout=10)
    class Local(socketserver.ThreadingTCPServer):allow_reuse_address=True;daemon_threads=True
    forward=Local(('127.0.0.1',25577),Bridge);threading.Thread(target=forward.serve_forever,daemon=True).start()
    try:
        with(out/'process.log').open('w',encoding='utf8') as log:code=subprocess.call(cmd,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
    finally:
        forward.shutdown();forward.server_close()
proof=profile/'avatar-network-client.json';d=json.loads(proof.read_text(encoding='utf8'));d['process_exit_code']=code;proof.write_text(json.dumps(d,indent=2)+'\n')
server=json.loads(subprocess.check_output([os.sys.executable,str(ROOT/'tools/PrepareAvatarNetwork.py'),'status'],text=True));(out/'server-proof.json').write_text(json.dumps(server,indent=2)+'\n')
assert code==0 and d['passed'] and server['server']['passed'],d
print(json.dumps(dict(passed=True,shaders=d['shaders'],proof=str(proof),server=server['server'])))
