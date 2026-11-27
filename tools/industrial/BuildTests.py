from pathlib import Path
import json,os,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-bootstrap-r1'
candidate=json.loads((STAGE/'candidate.json').read_text());args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text('utf8')
cp=candidate['jar']+';'+re.search(r'-cp "([^"]+)"',args).group(1)
classes=STAGE/'test-classes';classes.mkdir(exist_ok=True)
sources=list(Path(__file__).parent.glob('*Check.java'))
argfile=STAGE/'test-javac.args';argfile.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources)+'\n',encoding='utf8')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(argfile)],check=True)
with zipfile.ZipFile(STAGE/'erez-industrial-check.jar','w') as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_industrial_check"\nversion="1"\ndisplayName="Owned industrial acceptance"\n')
text=(ROOT/'tools/vehicle-contacts/Probe.py').read_text(encoding='utf8')
for old,new in [('vehicle-contacts-r1','industrial-bootstrap-r1'),('vehicle-contact-20261101','industrial-bootstrap-20261101'),('erez-contact-core','erez-industrial-core'),('erez-contact-check','erez-industrial-check'),('erez-vehicle-contact-check','erez-industrial-check'),('owned-vehicle-contacts','owned-industrial-bootstrap'),('Disposable contact fixture','Disposable industrial fixture'),('interstice-contact-candidate','interstice-industrial-candidate'),('contact-owned','industrial-owned'),('vehicle-contacts.json','industrial-check.json'),('available>8*1024*1024','available>5*1024*1024'),("'--cpus','2','--memory','6g'","'--cpus','1','--memory','4g'"),("'-Xmx5G'","'-Xmx3G'"),("'-XX:ActiveProcessorCount=2'","'-XX:ActiveProcessorCount=1'")]:
 assert old in text,old;text=text.replace(old,new)
text=text.replace("choices=['start','status']","choices=['start','status','cold']")
text=text.replace("if a.action=='start':code=", "if a.action=='start':code=")
anchor="else:code='''\nassert (data/"
assert anchor in text
text=text.replace(anchor,"elif a.action=='cold':code='''\nassert (data/'.owned-industrial-bootstrap').is_file();assert r(['docker','inspect','--format','{{.State.Status}}',name])=='exited';report=json.loads((data/'industrial-check.json').read_text());assert report['passed'];r(['docker','start',name]);print(json.dumps(dict(cold_started=True,production_changed=False)))\n'''\nelse:code='''\nassert (data/")
(Path(__file__).parent/'Probe.py').write_text(text,encoding='utf8')
print('INDUSTRIAL_HARNESS_READY')
