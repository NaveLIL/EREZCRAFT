"""Cold load in the explicitly owned stopped remote probe, never production."""
from pathlib import Path
import subprocess,json,argparse
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-usability-release';INFO=json.loads((STAGE/'input.json').read_text())
def run(code,label):
    common="from pathlib import Path\nimport subprocess,json,hashlib,os,shutil\nroot=Path('/opt/minecraft/erezcraft');data=root/'staging/vehicle-motion-probe-20261031/probe/data';mods=data/'mods';name='erezcraft-vehicle-motion-check-20261031'\nsha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()\nr=lambda a:subprocess.check_output(a,text=True).strip()\n"
    q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+'info='+repr(INFO)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=55)
    assert q.returncode==0,q.stderr;d=json.loads(q.stdout);(STAGE/label).write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(d))
def prepare():
    subprocess.run(['scp','-q','-o','BatchMode=yes',INFO['jar'],'minecraft:/tmp/erez-skat-usability-137.jar'],check=True,timeout=60)
    run("""assert (data/'.owned-eitan-r14').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0]) in {info['server_base_sha256'],'5f467f619848beef5c872e6d3a3667f93b04e6b248fcae8469ce618a8cf42f01'}
source=Path('/tmp/erez-skat-usability-137.jar');assert sha(source)==info['jar_sha256'];shutil.copyfile(source,mods/source.name.replace('erez-skat-usability-137','interstice-'+info['mod_version']));old[0].unlink()
assert len(list(mods.glob('*.jar')))==67
r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
""",'probe-start.json')
def status():
    run("""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));text=(data/'logs/latest.log').read_text(errors='replace');passed=state['Running'] and state['Health']['Status']=='healthy' and 'Done (' in text and 'Distant Horizons' in text and info['mod_version'] in text and not any(s in text for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
if passed:
 body=r(['docker','exec',name,'rcon-cli','erezvehicle admin list']);assert '51433b14-2253-407b-a104-7414697b4e83' in body
 r(['docker','stop','-t','40',name])
print(json.dumps(dict(passed=passed,mod_version=info['mod_version'],jar_sha256=info['jar_sha256'],dh_loaded='Distant Horizons' in text,body_uuid_preserved=passed,probe_stopped=passed,scope='Owned cold Eitan body and common registry; Skat inventories tested separately by native client.')))
""",'dedicated-cold.json')
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','status']);a=p.parse_args();globals()[a.phase]()
