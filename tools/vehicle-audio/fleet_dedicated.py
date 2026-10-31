"""Cold persistence of both radio controller types on the stopped owned probe."""
from pathlib import Path
import subprocess,json,argparse
root=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('phase',choices=['prepare','create','write','accept']);p.add_argument('--skip-restart',action='store_true');p.add_argument('--continuity',action='store_true');a=p.parse_args()
stage=root/('.verification/radio-continuity-release' if a.continuity else '.verification/fleet-radio-release');info=json.loads((stage/'core.json').read_text('utf8'))
common=r'''from pathlib import Path
import subprocess,json,hashlib,re,shutil
data=Path('/opt/minecraft/erezcraft/staging/vehicle-motion-probe-20261031/probe/data');mods=data/'mods';name='erezcraft-vehicle-motion-check-20261031'
sha=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
r=lambda a:re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(a,text=True)).strip()
cmd=lambda s:r(['docker','exec',name,'rcon-cli',s])
assert (data/'.owned-eitan-r14').is_file()
'''
def run(code,label):
 p=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=common+'info='+repr(info)+'\n'+code,text=True,capture_output=True,encoding='utf8',timeout=60);assert p.returncode==0,p.stderr
 d=json.loads(p.stdout);(stage/label).write_text(json.dumps(d,indent=2)+'\n','utf8');print(json.dumps(d))
def prepare():
 subprocess.run(['scp','-q','-o','BatchMode=yes',info['jar'],'minecraft:/tmp/erez-fleet-radio-143.jar'],check=True,timeout=60)
 run('''assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
old=list(mods.glob('interstice-*.jar'));assert len(old)==1 and sha(old[0]) in {info['base_sha256'],'7490fc54099e548cd1fe9e8e79e2fd148038dfedd50cb4e843451679e3cc660c','bd1b76a3bd1c7fc0d99b8e165e749733a5588e5b8aec320992c921305a0a46d1'};source=Path('/tmp/erez-fleet-radio-143.jar');assert sha(source)==info['sha256']
shutil.copyfile(source,mods/('interstice-'+info['version']+'.jar'));old[0].unlink();assert len(list(mods.glob('*.jar')))==67;r(['docker','start',name]);print(json.dumps(dict(started=True,production_changed=False)))
''','probe-start.json')
def create():
 run('''assert json.loads(r(['docker','inspect','--format','{{json .State}}',name]))['Health']['Status']=='healthy'
assert not (data/'.fleet-radio-cold.json').exists();rows=json.loads(cmd('erezvehicle admin list'));assert not any(v['type']=='skat' for v in rows)
cmd('execute in minecraft:overworld run forceload add 48 -16 80 16');cmd('execute in minecraft:overworld run erezvehicle admin spawn skat 64 140 0')
print(json.dumps(dict(skat_create_requested=True,production_changed=False)))
''','probe-create.json')
def write():
 run('''rows=json.loads(cmd('erezvehicle admin list'));skats=[v for v in rows if v['type']=='skat'];assert len(skats)==1;h=skats[0];e=next(v for v in rows if v['type']=='eitan');p=h['anchor'].replace(',','');prefix='execute in '+h['dimension']+' run '
assert cmd(prefix+'data get block '+p+' RadioStation').endswith('0')
cmd(prefix+'data merge block '+p+' {RadioStation:2}');assert cmd(prefix+'data get block '+p+' RadioStation').endswith('2')
assert cmd('execute in '+e['dimension']+' run data get block '+e['anchor'].replace(',','')+' RadioStation').endswith('2')
(data/'.fleet-radio-cold.json').write_text(json.dumps(dict(skat=h,eitan=e)));cmd('save-all flush');r(['docker','stop','-t','40',name])
if not SKIP_RESTART:r(['docker','start',name])
print(json.dumps(dict(saved_both_presets=2,probe_stopped=SKIP_RESTART,production_changed=False)))
'''.replace('SKIP_RESTART',repr(a.skip_restart)),'probe-saved.json')
def accept():
 run('''assert json.loads(r(['docker','inspect','--format','{{json .State}}',name]))['Health']['Status']=='healthy'
text=(data/'logs/latest.log').read_text(errors='replace');assert 'Distant Horizons' in text and info['version'] in text
assert not any(s in text for s in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop'])
old=json.loads((data/'.fleet-radio-cold.json').read_text());rows=json.loads(cmd('erezvehicle admin list'))
for kind,v in old.items():
 current=next(x for x in rows if x['body']==v['body']);assert all(current.get(k)==v.get(k) for k in ['body','owner','anchor','fuel'])
 assert cmd('execute in '+v['dimension']+' run data get block '+v['anchor'].replace(',','')+' RadioStation').endswith('2')
stats=json.loads(cmd('erezradio'));assert stats['stations']==0 and stats['emitters']==0
r(['docker','stop','-t','40',name]);print(json.dumps(dict(passed=True,sha256=info['sha256'],dh_loaded=True,skat_and_eitan_station_cold=2,identity_owner_fuel_anchor_preserved=True,no_listeners_no_streams=True,probe_stopped=True,production_changed=False)))
''','dedicated-cold.json')
globals()[a.phase]()
