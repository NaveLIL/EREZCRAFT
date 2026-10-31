from pathlib import Path
import subprocess,os,json,argparse,hashlib
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('phase',choices=['usability','usability-reload']);p.add_argument('--root',default='skat-usability-native-r1');a=p.parse_args()
out=ROOT/'.verification'/a.root;assert out.parent==ROOT/'.verification' and a.root.startswith('skat-usability-native-')
out.mkdir(exist_ok=True);profile=out/'studioSkat';assert not(profile/'skat-owner-profile').exists()
query="Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" | Where-Object {$_.CommandLine -match 'net\\.neoforged\\.devlaunch\\.Main|cpw\\.mods\\.bootstraplauncher\\.BootstrapLauncher|net\\.minecraft\\.client\\.main\\.Main'} | Select-Object -ExpandProperty ProcessId"
assert not subprocess.check_output(['powershell.exe','-NoProfile','-Command',query],text=True).strip(),'Existing Minecraft is open'
if a.phase=='usability':assert not(profile/'saves').exists()
else:
    proof=profile/'skat-usability.json';data=json.loads(proof.read_text(encoding='utf-8-sig'));assert data['passed'] and data['process_exit_code']==0
    (profile/'skat-create.json').write_text(json.dumps(data,indent=2)+'\n')
    subprocess.run([os.sys.executable,str(ROOT/'tools/ReadSkatSavedPose.py'),'--profile',str(profile)],check=True)
env=os.environ.copy();env['JAVA_HOME']=str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1')
cmd=[str(Path(env['JAVA_HOME'])/'bin/java.exe'),'-classpath','gradle/wrapper/gradle-wrapper.jar','org.gradle.wrapper.GradleWrapperMain','--offline','--no-daemon','--console=plain','-Pmod_version=0.7.0-preview.137-skat-usability','-PintersticeRunRoot='+str(out),'-PprogressionPackSource='+str(ROOT/'.verification/vehicle-render-final/client135'),'-PskatPhase='+a.phase,'runStudioSkat']
with(out/(a.phase+'-process.log')).open('w',encoding='utf8') as log:code=subprocess.call(cmd,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
proof=profile/('skat-'+a.phase+'.json');data=json.loads(proof.read_text(encoding='utf-8-sig'));data['process_exit_code']=code;proof.write_text(json.dumps(data,indent=2)+'\n')
assert code==0 and data['passed'],data.get('error','See log')
print(json.dumps(dict(passed=True,proof=str(proof),usability=data['usability'])))
