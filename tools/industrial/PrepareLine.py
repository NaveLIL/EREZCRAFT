from pathlib import Path
import argparse,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/industrial-line-r1';STAGE.mkdir(exist_ok=True)
p=argparse.ArgumentParser();p.add_argument('--candidate',choices=['mesh','shader','final'],default='mesh');a=p.parse_args()
candidate=json.loads((ROOT/f'.verification/renderbench-r1/{a.candidate}-candidate.json').read_text());(STAGE/'candidate.json').write_text(json.dumps(candidate,indent=2)+'\n')
cp=Path(candidate['jar']).as_posix()+';'+re.search(r'-cp "([^"]+)"',(ROOT/'.verification/rd01-native-r2/javac.args').read_text()).group(1)
classes=STAGE/'classes';classes.mkdir(exist_ok=True);args=STAGE/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(Path(__file__).parent/'IndustrialLineCheck.java').as_posix()+'"\n')
subprocess.run([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(STAGE/'erez-industrial-line-check.jar','w') as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_industrial_line_check"\nversion="1"\ndisplayName="Owned connected Create line"\n')
t=(Path(__file__).parent/'Probe.py').read_text(encoding='utf-8')
for old,new in [('industrial-bootstrap-r1','industrial-line-r1'),('industrial-bootstrap-20261101','industrial-line-20261102'),('erez-industrial-core','erez-industrial-line-core'),('erez-industrial-check','erez-industrial-line-check'),('owned-industrial-bootstrap','owned-industrial-line'),('Disposable industrial fixture','Disposable connected industrial fixture'),('interstice-industrial-candidate','interstice-industrial-line-candidate'),('industrial-owned','industrial-line-owned'),('industrial-check.json','industrial-line.json')]:
 assert old in t,old;t=t.replace(old,new)
(Path(__file__).parent/'LineProbe.py').write_text(t,encoding='utf-8');print('CONNECTED_LINE_FIXTURE_READY')
