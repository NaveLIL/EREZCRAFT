"""Native R8 check. Never closes an existing game or uses an owner's profile."""
from pathlib import Path
import argparse,hashlib,json,os,subprocess,time

ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--exterior-r9',action='store_true')
p.add_argument('--mod-version')
p.add_argument('--phase',choices=['create','shader','feedback'],default='create')
p.add_argument('--run-root',required=True,type=Path)
p.add_argument('--log',required=True,type=Path)
a=p.parse_args()
run=a.run_root.resolve()
assert run.parent==ROOT/'.verification' and run.name.startswith('eitan-workstation-')
assert not run.is_symlink()
profile=run/'studioEitanWorkstation'
assert not (profile/'eitan-owner-profile').exists()
if a.phase!='shader':assert not (profile/'saves').exists(),'Fresh disposable scene required'
else:
    prior=json.loads((profile/'eitan-workstation-create.json').read_text(encoding='utf-8-sig'))
    assert prior['passed'] and prior['process_exit_code']==0 and not prior['owner_profile_used']
    assert (profile/'eitan-workstation-automated-profile').is_file()
guard=r"@(Get-CimInstance Win32_Process -Filter \"Name='java.exe' OR Name='javaw.exe'\" | Where-Object {$_.CommandLine -match 'net\.neoforged\.devlaunch\.Main|cpw\.mods\.bootstraplauncher\.BootstrapLauncher|net\.minecraft\.client\.main\.Main'} | Select-Object -ExpandProperty ProcessId) -join ','"
guard=guard.replace('\\"','"')
live=subprocess.run(['powershell.exe','-NoProfile','-Command',guard],capture_output=True,text=True,check=True).stdout.strip()
assert not live,'Minecraft already open: '+live+'; no game was closed'
def hashes():
    files=list((ROOT/'src/main').rglob('*Eitan*.java'))+list((ROOT/'src/main').rglob('*eitan*/*.json'))
    files+=list((ROOT/'src/main/resources/assets/interstice/models/block/eitan_vehicle').glob('*.json'))
    files+=list((ROOT/'src/main/resources/assets/interstice/textures/block/eitan').glob('*.png'))
    files += [ROOT/'src/main/resources/data/interstice/eitan/vehicle.json',ROOT/'src/smoke/java/pro/erez/interstice/client/EitanWorkstationNative.java',ROOT/'src/smoke/java/pro/erez/interstice/client/EitanFeedbackNative.java']
    return {str(f.relative_to(ROOT)).replace('\\','/'):hashlib.sha256(f.read_bytes()).hexdigest() for f in sorted(set(files)) if f.is_file()}
before=hashes();started=time.time()
env=dict(os.environ,JAVA_HOME=str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1'))
cmd=[env['JAVA_HOME']+'/bin/java.exe','-classpath','gradle/wrapper/gradle-wrapper.jar','org.gradle.wrapper.GradleWrapperMain','--no-daemon','--console=plain','-Pmod_version='+(a.mod_version or ('0.7.0-preview.123-eitan-r9' if a.exterior_r9 else '0.7.0-preview.122-eitan-r8')),'-PeitanExteriorR9='+str(a.exterior_r9).lower(),f'-PintersticeRunRoot={run}',f'-PeitanWorkstationPhase={a.phase}',f'-PprogressionPackSource={ROOT}/.verification/vehicle-release-20261030/client121','runStudioEitanWorkstation']
a.log.parent.mkdir(parents=True,exist_ok=True)
with a.log.open('w',encoding='utf-8') as log:result=subprocess.run(cmd,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
after=hashes();proof=profile/f'eitan-workstation-{a.phase}.json'
assert proof.is_file() and proof.stat().st_mtime>=started,'No fresh native report; inspect '+str(a.log)
report=json.loads(proof.read_text(encoding='utf-8-sig'))
report.update(process_exit_code=result.returncode,runtime_source_sha256=after,source_changed_during_run=before!=after)
proof.write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
assert result.returncode==0 and report['passed'] and before==after,report.get('error') or 'Native run/source guard failed'
print('EITAN_WORKSTATION_NATIVE_PASS',a.phase,proof)
