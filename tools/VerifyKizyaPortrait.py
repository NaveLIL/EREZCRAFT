from pathlib import Path
import subprocess,os,json,argparse
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('--root',default='kizya-pk03-portrait-r1');a=p.parse_args();out=ROOT/'.verification'/a.root
assert out.parent==ROOT/'.verification' and a.root.startswith('kizya-pk03-portrait-') and not out.exists()
q="Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" | Where-Object {$_.CommandLine -match 'net\\.neoforged\\.devlaunch\\.Main|cpw\\.mods\\.bootstraplauncher\\.BootstrapLauncher|net\\.minecraft\\.client\\.main\\.Main'} | Select-Object -ExpandProperty ProcessId"
assert not subprocess.check_output(['powershell.exe','-NoProfile','-Command',q],text=True).strip(),'Existing Minecraft is open'
out.mkdir();env=os.environ.copy();env['JAVA_HOME']=str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1')
cmd=[str(Path(env['JAVA_HOME'])/'bin/java.exe'),'-classpath','gradle/wrapper/gradle-wrapper.jar','org.gradle.wrapper.GradleWrapperMain','--offline','--no-daemon','--console=plain','-PavatarTrial=true','-Pmod_version=0.7.0-preview.137-skat-usability','-PintersticeRunRoot='+str(out),'-PprogressionPackSource='+str(ROOT/'.verification/skat-usability-release/client137'),'runStudioKizya']
with(out/'process.log').open('w',encoding='utf8') as log:code=subprocess.call(cmd,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
proof=out/'studioKizya/kizya-portrait.json';d=json.loads(proof.read_text(encoding='utf8'));d['process_exit_code']=code;proof.write_text(json.dumps(d,indent=2)+'\n');assert code==0 and d['passed'],d.get('reason')
print(json.dumps(dict(passed=True,path=str(proof),screenshots=len(d['screenshots']))))
