"""Cold-load only the existing disposable vehicle probe with the exact rudder delta."""
from pathlib import Path
import subprocess,json,argparse
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-rudder-release';INFO=json.loads((STAGE/'input.json').read_text())
def run(code,label):
 common="from pathlib import Path\nimport subprocess,json,hashlib,os,shutil\nroot=Path('/opt/minecraft/erezcraft');data=root/'staging/vehicle-motion-probe-20261031/probe/data';mods=data/'mods';name='erezcraft-vehicle-motion-check-20261031'\nsha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()\nr=lambda a:subprocess.check_output(a,text=True).strip()\n"
 q=subprocess.run(['ssh','-o','BatchMode=yes','minecraft','python3','-'],input=common+'info='+repr(INFO)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=55)
 if q.returncode:raise RuntimeError(q.stderr)
 d=json.loads(q.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
def prepare():
 subprocess.run(['scp','-q','-o','BatchMode=yes',INFO['jar'],'minecraft:/tmp/erez-skat-rudder-132.jar'],check=True,timeout=60)
 run("""assert (data/'.owned-eitan-r14').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
old=mods/'interstice-0.7.0-preview.131-vehicle-motion.jar';assert sha(old)==info['base_jar_sha256']
source=Path('/tmp/erez-skat-rudder-132.jar');assert sha(source)==info['jar_sha256'];shutil.copyfile(source,mods/'interstice-0.7.0-preview.132-skat-rudder.jar');old.unlink()
assert len(list(mods.glob('*.jar')))==67
r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
""",'probe-start.json')
def status():
 run("""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));text=(data/'logs/latest.log').read_text(errors='replace');passed=state['Running'] and state['Health']['Status']=='healthy' and 'Done (' in text and 'Distant Horizons' in text and info['mod_version'] in text and not any(s in text for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
if passed:
 body=r(['docker','exec',name,'rcon-cli','erezvehicle admin list']);assert '51433b14-2253-407b-a104-7414697b4e83' in body
 r(['docker','stop','-t','40',name])
print(json.dumps(dict(passed=passed,mod_version=info['mod_version'],jar_sha256=info['jar_sha256'],dh_loaded='Distant Horizons' in text,body_uuid_preserved=passed,probe_stopped=passed,scope='Cold reload of an unoccupied owned probe Eitan; native Skat driving accepted separately.')))
""",'dedicated-cold.json')
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','status']);a=p.parse_args();globals()[a.phase]()
