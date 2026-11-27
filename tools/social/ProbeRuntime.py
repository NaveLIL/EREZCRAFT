from pathlib import Path
import argparse,hashlib,json,subprocess,tarfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';pins=json.loads((S/'candidate.json').read_text(encoding='utf8'))
p=argparse.ArgumentParser();p.add_argument('action',choices=['start','status','cold','retry']);p.add_argument('--run',default='runtime1');a=p.parse_args();assert a.run.isalnum()
own=S/'erez-social-0.1.0.jar';check=S/'erez-social-check.jar';sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
archive=S/'runtime-config.tar'
if a.action in ['start','retry']:
 with tarfile.open(archive,'w') as t:
  for f in (R/'integrations/social/config').rglob('*'):
   if f.is_file():t.add(f,arcname=f.relative_to(R/'integrations/social/config').as_posix())
 for f in [own,check,archive]:subprocess.run(['scp.exe','-q','-o','BatchMode=yes',str(f),'minecraft:/tmp/erez-social-'+f.name],check=True,timeout=45)
header="from pathlib import Path\nimport json,subprocess,os,shutil,hashlib,tarfile\nname="+repr('erezcraft-social-20261102-'+a.run)+"\ndata=Path("+repr('/opt/minecraft/erezcraft/staging/social-20261102-'+a.run+'/data')+")\npins="+repr(pins)+"\nowned_sha="+repr(sha(own))+"\ncheck_sha="+repr(sha(check))+"\nr=lambda args:subprocess.check_output(args,text=True).strip()\nsha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()\n"
if a.action=='start':code='''
assert not data.exists()
assert int(next(l.split()[1] for l in Path('/proc/meminfo').read_text().splitlines() if l.startswith('MemAvailable:')))>6*1024*1024
previous=json.loads(r(['docker','inspect','erezcraft-social-20261102-smoke1']))[0]
library=next(x['Source'] for x in previous['Mounts'] if x['Destination']=='/data/libraries')
data.mkdir(parents=True);(data/'.owned-social-runtime').write_text('Disposable social integration acceptance. No player worlds or credentials.');mods=data/'mods';mods.mkdir()
base=Path('/opt/minecraft/erezcraft/data/mods');assert len(list(base.glob('*.jar')))==77
assert sha(next(base.glob('interstice-*.jar')))=='381453727046c8af86d4dcc2eb14156ff05143376012c8d378408ed23d9dc6de'
for f in base.glob('*.jar'):os.link(f,mods/f.name)
for row in pins['mods']:
 f=Path('/tmp/erez-social-'+row['filename']);assert sha(f)==row['sha256'];shutil.copyfile(f,mods/row['installed_filename'])
for filename,digest in [('erez-social-0.1.0.jar',owned_sha),('erez-social-check.jar',check_sha)]:
 f=Path('/tmp/erez-social-'+filename);assert sha(f)==digest;shutil.copyfile(f,mods/filename)
assert len(list(mods.glob('*.jar')))==84
config=data/'config';config.mkdir()
with tarfile.open('/tmp/erez-social-runtime-config.tar') as t:t.extractall(config,filter='data')
(config/'erez-social.json').write_text(json.dumps({'economyBridge':True,'chatBridge':True,'packVersion':'social-fixture'}))
(data/'eula.txt').write_text('eula=true\\n');(data/'server.properties').write_text('level-name=social-owned\\nlevel-seed=20261102\\nlevel-type=minecraft:flat\\ngenerate-structures=false\\nonline-mode=false\\nenforce-secure-profile=false\\nwhite-list=false\\nspawn-protection=0\\nview-distance=3\\nsimulation-distance=3\\nmax-tick-time=60000\\nenable-rcon=false\\n')
r(['docker','run','-d','--name',name,'--network','none','--cpus','1','--memory','4g','--entrypoint','java','-w','/data','-v',str(data)+':/data','-v',library+':/data/libraries:ro',previous['Config']['Image'],'-Xms1G','-Xmx3G','-XX:+UseZGC','-XX:ActiveProcessorCount=1','@libraries/net/neoforged/neoforge/21.1.252/unix_args.txt','nogui'])
print(json.dumps({'started':True,'runtime_jars':84,'published_jars':83,'production_changed':False}))
'''
elif a.action=='retry':code='''
assert (data/'.owned-social-runtime').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
assert not (data/'social-runtime-cold.json').exists()
f=data/'social-runtime.json';assert not f.exists() or not json.loads(f.read_text()).get('passed')
assert sha(data/'mods/erez-social-0.1.0.jar')==owned_sha
with tarfile.open('/tmp/erez-social-runtime-config.tar') as t:t.extractall(data/'config',filter='data')
(data/'config/erez-social.json').write_text(json.dumps({'economyBridge':True,'chatBridge':True,'packVersion':'social-fixture'}))
shutil.copyfile('/tmp/erez-social-erez-social-check.jar',data/'mods/erez-social-check.jar')
r(['docker','start',name]);print(json.dumps({'retried_after_failed_acceptance':True,'production_changed':False}))
'''
elif a.action=='cold':code='''
assert (data/'.owned-social-runtime').is_file() and r(['docker','inspect','--format','{{.State.Status}}',name])=='exited'
report=json.loads((data/'social-runtime.json').read_text());assert report['passed'] and not report['cold']
(data/'social-runtime-warm.json').write_text(json.dumps(report));r(['docker','start',name]);print(json.dumps({'cold_started':True,'production_changed':False}))
'''
else:code='''
assert (data/'.owned-social-runtime').is_file();state=json.loads(r(['docker','inspect','--format','{{json .State}}',name]));f=data/'social-runtime.json';report=json.loads(f.read_text()) if f.exists() else {}
log=(data/'logs/latest.log').read_text(errors='replace') if (data/'logs/latest.log').exists() else ''
errors=[l[:500] for l in log.splitlines() if any(t in l for t in ['Mixin apply failed','InjectionError','NoSuchMethodError','Exception in server tick loop','Failed to load registries','Failed to load datapacks','ModLoadingException','Caused by:','InvalidMixin'])]
print(json.dumps({'state':state['Status'],'exit':state['ExitCode'],'report':report,'errors':errors[-16:],'tail':log.splitlines()[-12:]}))
'''
result=subprocess.run(['ssh.exe','-T','-o','BatchMode=yes','minecraft','python3','-'],input=header+code,text=True,encoding='utf8',capture_output=True,timeout=55)
assert result.returncode==0,result.stderr[-2000:]
v=json.loads(result.stdout);(S/(a.run+'-'+a.action+'.json')).write_text(json.dumps(v,indent=2)+'\n',encoding='utf8');print(json.dumps(v))
