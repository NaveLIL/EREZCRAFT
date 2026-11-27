"""Owned network-isolated real-host probe; never loads production worlds or settings."""
from pathlib import Path
import argparse, hashlib, json, subprocess

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / '.verification/ntm-r1'
candidate = json.loads((OUT / 'candidate.json').read_text())
p = argparse.ArgumentParser()
p.add_argument('action', choices=['start', 'status', 'cold', 'stop'])
p.add_argument('--run', default='smoke1')
p.add_argument('--runtime', action='store_true')
p.add_argument('--compat', action='store_true')
p.add_argument('--claims', action='store_true')
p.add_argument('--normal', action='store_true')
p.add_argument('--fallout', action='store_true')
p.add_argument('--large', action='store_true')
p.add_argument('--stress',choices=['paired','tsar','tsarfull'])
p.add_argument('--chunks',type=int,default=8)
p.add_argument('--v6',action='store_true')
p.add_argument('--baseline',action='store_true')
p.add_argument('--sable',action='store_true')
p.add_argument('--ray',action='store_true')
p.add_argument('--network-check',action='store_true')
p.add_argument('--cpus',type=int,default=2)
p.add_argument('--heap-gib',type=int,default=5)
p.add_argument('--initial-gib',type=int,default=1)
p.add_argument('--vehicle-core',action='store_true')
p.add_argument('--gc',choices=['zgc','zgen','g1'],default='zgc')
p.add_argument('--compact',action='store_true')
a = p.parse_args()
assert a.run.isalnum()
assert 1<=a.chunks<=64
assert 1<=a.cpus<=3 and 3<=a.heap_gib<=8 and 1<=a.initial_gib<=a.heap_gib
assert not a.baseline or (a.v6 and not a.compat)
assert not a.v6 or (a.runtime and not a.stress and a.action!='cold')
assert not a.sable or (a.runtime and a.compat and not a.stress and not a.v6 and a.action!='cold')
assert not a.ray or (a.runtime and a.compat and not a.stress and not a.v6 and not a.sable and a.action!='cold')
assert not a.network_check or (a.runtime and a.compat and not any([a.stress,a.v6,a.sable,a.ray,a.normal]) and a.action!='cold')
assert not a.claims or (a.compat and a.runtime)
assert not a.fallout or a.claims
assert not a.large or a.claims
assert not a.stress or (a.runtime and a.compat and a.normal and a.action!='cold')
fixture = OUT / ('erez-ntm-network.jar' if a.network_check else 'erez-ntm-ray.jar' if a.ray else 'erez-ntm-sable.jar' if a.sable else 'erez-ntm-v6.jar' if a.v6 else 'erez-ntm-stress.jar' if a.stress else 'erez-ntm-runtime.jar' if a.runtime else 'erez-ntm-probe.jar')
if a.action == 'start':
    files=[fixture] if a.baseline else [fixture, OUT / candidate['name']]
    if a.compat:files.append(OUT/'erez-ntm-compat-0.1.0-candidate.jar')
    if a.vehicle_core:files.append(Path(json.loads((OUT/'vehicle-core-candidate.json').read_text())['jar']))
    for f in files:
        subprocess.run(['scp.exe', '-q', '-o', 'BatchMode=yes', str(f), 'minecraft:/tmp/erez-ntm-' + f.name], check=True, timeout=90)
header = "from pathlib import Path\nimport json,subprocess,os,shutil,hashlib\nname=" + repr('erezcraft-ntm-20261105-' + a.run) + "\ndata=Path(" + repr('/opt/minecraft/erezcraft/staging/ntm-20261105-' + a.run + '/data') + ")\ninfo=" + repr(candidate) + "\nfixture=" + repr(fixture.name) + "\nruntime=" + repr(a.runtime) + "\nr=lambda a:subprocess.check_output(a,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
header+='compat='+repr(a.compat)+'\n'
header+='require_claims='+repr(a.claims)+'\n'
header+='normal='+repr(a.normal)+'\n'
header+='fallout='+repr(a.fallout)+'\n'
header+='large='+repr(a.large)+'\n'
header+='stress='+repr(a.stress)+'\n'
header+='chunks='+repr(a.chunks)+'\n'
header+='baseline='+repr(a.baseline)+'\n'
header+='cpu_quota='+repr(a.cpus)+'\nheap_gib='+repr(a.heap_gib)+'\ninitial_gib='+repr(a.initial_gib)+'\n'
header+='gc='+repr(a.gc)+'\n'
header+='network_check='+repr(a.network_check)+'\n'
vehicle_core=json.loads((OUT/'vehicle-core-candidate.json').read_text()) if a.vehicle_core else None
if vehicle_core:vehicle_core['filename']=Path(vehicle_core['jar']).name
header+='vehicle_core='+repr(vehicle_core)+'\n'
header+='reportfile='+repr('ntm-network.json' if a.network_check else 'ntm-ray.json' if a.ray else 'ntm-sable.json' if a.sable else 'ntm-v6.json' if a.v6 else 'ntm-stress.json' if a.stress else 'ntm-runtime.json' if a.runtime else 'ntm-smoke.json')+'\n'
if a.compat:header+='compat_sha='+repr(hashlib.sha256((OUT/'erez-ntm-compat-0.1.0-candidate.jar').read_bytes()).hexdigest())+'\n'
if a.action == 'start':
    code = '''
assert not data.exists()
assert not r(['docker','ps','--filter','name=erezcraft-ntm-20261105-','--format','{{.Names}}']),'Only one owned NTM probe may run on the real host'
available=int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')))
assert available>max(8,heap_gib+3)*1024*1024
config=json.loads(r(['docker','inspect','erezcraft-social-20261102-smoke1']))[0]
library=next(x['Source'] for x in config['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-ntm-probe').write_text('Disposable NTM compatibility scene; no player data.')
mods=data/'mods';mods.mkdir()
before={p.name:sha(p) for p in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar')}
assert len(before)==83, len(before)
for f in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar'):os.link(f,mods/f.name)
if vehicle_core:
 old_core=next(mods.glob('interstice-*.jar'));assert sha(old_core)==vehicle_core['base_sha256']
 source=Path('/tmp/erez-ntm-'+vehicle_core['filename']);assert sha(source)==vehicle_core['sha256']
 old_core.unlink();shutil.copyfile(source,mods/source.name.removeprefix('erez-ntm-'))
if not baseline:
 ntm=Path('/tmp/erez-ntm-'+info['name']);assert sha(ntm)==info['sha256']
 shutil.copyfile(ntm,mods/ntm.name.removeprefix('erez-ntm-'))
shutil.copyfile('/tmp/erez-ntm-'+fixture,mods/fixture)
if compat:
 f=Path('/tmp/erez-ntm-erez-ntm-compat-0.1.0-candidate.jar');assert sha(f)==compat_sha
 shutil.copyfile(f,mods/f.name.removeprefix('erez-ntm-'))
if require_claims:(data/'.require-ntm-claims').write_text('Actual OPAC protection assertions required')
if fallout:(data/'.require-ntm-fallout').write_text('Actual fallout assertions required')
if large:(data/'.require-ntm-large').write_text('Default radius-120 calculation required')
if runtime:
 (data/'config').mkdir()
 (data/'config/hbm-content.toml').write_text('[foreign_mods]\\nenabled=false\\n')
 (data/'config/hbm-runtime.toml').write_text('[explosions]\\nmk5_algorithm=2\\nmk5_millis_per_tick=8\\nchunks_in_flight='+str(chunks)+'\\nmax_threads=1\\n')
if stress:
 (data/'.ntm-stress-case').write_text(stress)
 (data/'.ntm-stress-chunks').write_text(str(chunks))
(data/'production-mod-hashes.json').write_text(json.dumps(before,indent=2))
(data/'eula.txt').write_text('eula=true\\n')
(data/'server.properties').write_text('level-name=ntm-owned\\nlevel-seed=20261105\\nlevel-type='+('minecraft:normal' if normal else 'minecraft:flat')+'\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
if network_check:
 with (data/'server.properties').open('a') as properties:properties.write('server-ip=0.0.0.0\\n')
network_args=['--network','bridge','-p','127.0.0.1:26750:25565/tcp','-p','127.0.0.1:26750:25565/udp'] if network_check else ['--network','none']
r(['docker','run','-d','--name',name,*network_args,'--cpus',str(cpu_quota) if runtime else '1','--memory',str(heap_gib+(2 if heap_gib>5 else 1))+'g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',config['Config']['Image'],*(['-Djava.net.preferIPv4Stack=true'] if network_check else []),'-Xms'+str(initial_gib)+'G','-Xmx'+str(heap_gib)+'G',*(['-XX:+UseG1GC','-XX:MaxGCPauseMillis=20'] if gc=='g1' else ['-XX:+UseZGC','-XX:+ZGenerational'] if gc=='zgen' else ['-XX:+UseZGC']),'-XX:ActiveProcessorCount='+str(cpu_quota if runtime else 1),'@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
if network_check:
 ports=json.loads(r(['docker','inspect',name]))[0]['HostConfig']['PortBindings'];assert ports=={k:[{'HostIp':'127.0.0.1','HostPort':'26750'}] for k in ['25565/tcp','25565/udp']},ports
print(json.dumps(dict(started=True,base_jars=len(before),test_jars=len(list(mods.glob('*.jar'))),production_changed=False,network_loopback_only=network_check)))
'''
elif a.action == 'cold':
    code = '''
assert (data/'.owned-ntm-probe').is_file()
state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]))
assert state['Status']=='exited' and state['ExitCode']==0 and not state['OOMKilled'],state
report=json.loads((data/reportfile).read_text());assert report['passed'] and not report['cold']
log=(data/'logs/latest.log').read_text(errors='replace')
errors=[l[:500] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Parsing error loading recipe','Failed to load datapacks','ModLoadingException','Adding duplicate key','Nuclear terrain work failed','Fallout terrain work failed','Bulk section edit at chunk','java.lang.OutOfMemoryError'])]
assert not errors,errors[-12:]
r(['docker','start',name]);print(json.dumps(dict(cold_started=True,warm_before_cold=report,warm_errors=errors,previous_state='exited',previous_exit=0,previous_oom=False,production_changed=False)))
'''
elif a.action == 'stop':
    code = '''
assert (data/'.owned-ntm-probe').is_file()
r(['docker','stop','--time','30',name]);print(json.dumps(dict(stopped=name,production_changed=False)))
'''
else:
    code = '''
assert (data/'.owned-ntm-probe').is_file()
state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]))
f=data/reportfile;report=json.loads(f.read_text()) if f.exists() else {}
log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else ''
errors=[l[:500] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Parsing error loading recipe','Failed to load datapacks','ModLoadingException','Adding duplicate key','Nuclear terrain work failed','Fallout terrain work failed','Bulk section edit at chunk','java.lang.OutOfMemoryError'])]
before=json.loads((data/'production-mod-hashes.json').read_text())
artifacts={p.name:sha(p) for p in (data/'mods').glob('*.jar') if p.name not in before or p.name.startswith('interstice-')}
after={p.name:sha(p) for p in Path('/opt/minecraft/erezcraft/data/mods').glob('*.jar')}
print(json.dumps(dict(state=state['Status'],exit=state['ExitCode'],oom=state['OOMKilled'],report=report,artifacts=artifacts,production_jars_unchanged=before==after,errors=errors[-12:],tail=log.splitlines()[-8:])))
'''
r = subprocess.run(['ssh.exe', '-T', '-o', 'BatchMode=yes', 'minecraft', 'python3', '-'], input=header + code, encoding='utf-8', capture_output=True, timeout=70)
assert r.returncode == 0, r.stderr[-2500:]
v = json.loads(r.stdout)
(OUT / (a.run + '-' + a.action + '.json')).write_text(json.dumps(v, indent=2) + '\n', encoding='utf-8')
if a.action=='cold':
    (OUT/(a.run+'-cold-start.json')).write_text(json.dumps(v,indent=2)+'\n',encoding='utf-8')
if v.get('report') and v.get('state')=='exited':
    suffix='cold' if v['report'].get('cold') else 'warm'
    (OUT / (a.run + '-' + suffix + '.json')).write_text(json.dumps(v, indent=2) + '\n', encoding='utf-8')
if v.get('warm_before_cold'):
    warm_path=OUT/(a.run+'-warm.json')
    if warm_path.exists():
        previous=json.loads(warm_path.read_text(encoding='utf-8'));assert previous['report']==v['warm_before_cold'] and previous['state']=='exited'
    else:warm_path.write_text(json.dumps({'state':'exited','exit':v['previous_exit'],'oom':v['previous_oom'],'report':v['warm_before_cold'],'errors':v['warm_errors'],'source':'cold-start validation'},indent=2)+'\n',encoding='utf-8')
if a.compact and a.action=='status':
    d=v.get('report',{});progress=d.get('fallout_progress',[])
    print(json.dumps(dict(run=a.run,state=v.get('state'),exit=v.get('exit'),oom=v.get('oom'),passed=d.get('passed'),elapsed=d.get('elapsed_seconds'),nukes=d.get('nukes_alive'),fallout=d.get('fallout_alive'),dose=d.get('peak_observed_nuclear_dose'),progress=progress[-1:] if progress else [],errors=v.get('errors'),test_error=d.get('error'),production_unchanged=v.get('production_jars_unchanged'))))
else:print(json.dumps(v))
