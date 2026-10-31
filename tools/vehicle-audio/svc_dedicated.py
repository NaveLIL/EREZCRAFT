"""Only the existing owned, stopped remote probe. No production mutations."""
from pathlib import Path
import argparse,subprocess,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-release';info=json.loads((stage/'svc-core.json').read_text('utf8'))
common=r"""from pathlib import Path
import subprocess,json,hashlib,os,shutil,re
data=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');mods=data/'mods';name='erezcraft-vehicle-motion-check-20261031'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
r=lambda a:re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(a,text=True)).strip()
assert (data/'.owned-eitan-r14').is_file()
"""
def run(code,label):
 q=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+'info='+repr(info)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=60)
 assert q.returncode==0,q.stderr
 d=json.loads(q.stdout);(stage/label).write_text(json.dumps(d,indent=2)+'\n','utf8');print(json.dumps(d))
def prepare():
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/tmp/erez-vehicle-radio-140.jar'],check=True,timeout=60)
 run("""assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0]) in {info['base_sha256'],'0ca378ebdb47b9fe0fae8e6b957dae7ddf7bfa9519e93ee289490d3003e693eb'}
source=Path('/tmp/erez-vehicle-radio-140.jar');assert sha(source)==info['sha256'];shutil.copyfile(source,mods/('interstice-'+info['version']+'.jar'));old[0].unlink()
assert len(list(mods.glob('*.jar')))==67
r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
""",'svc-probe-start.json')
def write():
 run("""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));assert state['Running'] and state['Health']['Status']=='healthy'
text=(data/'logs/latest.log').read_text(errors='replace');assert 'Distant Horizons' in text and info['version'] in text and 'Done (' in text
vehicles=json.loads(r(['docker','exec',name,'rcon-cli','erezvehicle admin list']));c=next(v for v in vehicles if v['body']=='51433b14-2253-407b-a104-7414697b4e83');pos=c['anchor'].replace(',','');dimension=c['dimension']
def cmd(s):return r(['docker','exec',name,'rcon-cli',f'execute in {dimension} run '+s])
old=cmd(f'data get block {pos} RadioStation');assert old.endswith('2'),old
out=cmd(f'data merge block {pos} {{RadioStation:2,Engine:0b}}');check=cmd(f'data get block {pos} RadioStation');assert check.endswith('2'),check
(data/'.vehicle-audio-cold.json').write_text(json.dumps(c))
r(['docker','exec',name,'rcon-cli','save-all flush']);r(['docker','stop','-t','40',name]);r(['docker','start',name]);print(json.dumps(dict(saved_station=2,previous_radio_preserved=2,restarted_owned_probe=True,production_changed=False)))
""",'svc-probe-saved.json')
def accept():
 run("""state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));assert state['Running'] and state['Health']['Status']=='healthy'
text=(data/'logs/latest.log').read_text(errors='replace');assert 'Distant Horizons' in text and info['version'] in text and 'Done (' in text
assert not any(s in text for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
c=json.loads((data/'.vehicle-audio-cold.json').read_text());pos=c['anchor'].replace(',','');dimension=c['dimension'];cmd=lambda s:r(['docker','exec',name,'rcon-cli',f'execute in {dimension} run '+s])
radio=cmd(f'data get block {pos} RadioStation');assert radio.endswith('2'),radio
vehicles=json.loads(r(['docker','exec',name,'rcon-cli','erezvehicle admin list']));v=next(v for v in vehicles if v['body']==c['body']);assert v['owner']==c['owner'] and v['fuel']==c['fuel'] and v['anchor']==c['anchor']
stats=json.loads(r(['docker','exec',name,'rcon-cli','erezradio']));assert stats['stations']==0 and stats['emitters']==0
r(['docker','stop','-t','40',name]);print(json.dumps(dict(passed=True,sha256=info['sha256'],dh_loaded=True,cold_station=2,body_owner_fuel_anchor_preserved=True,probe_stopped=True,production_changed=False)))
""",'svc-dedicated-cold.json')
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','write','accept']);a=p.parse_args();globals()[a.phase]()
