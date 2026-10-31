"""Prepare a tiny decoder-only probe from the exact public core; no Minecraft JVM."""
from pathlib import Path
import subprocess,json,zipfile,hashlib,argparse
p=argparse.ArgumentParser();p.add_argument('--candidate',action='store_true');a=p.parse_args()
root=Path(__file__).resolve().parents[2];out=root/'.verification/radio-continuity-r1';out.mkdir(exist_ok=True)
core=root/'.verification/fleet-radio-release/interstice-0.7.0-preview.143-fleet-radio.jar';assert hashlib.sha256(core.read_bytes()).hexdigest()=='78c809c6e87d642799ef4accaa2887395b57ab6694d07fd1fad8085fccc5f799'
with zipfile.ZipFile(core) as z:
 (out/'jlayer-1.0.1.jar').write_bytes(z.read('META-INF/jarjar/jlayer-1.0.1.jar'))
label='candidate' if a.candidate else 'original'
classes=out/(label+'-classes');classes.mkdir(exist_ok=True);args=out/(label+'-javac.args');sources=[Path(__file__).with_name('RadioContinuityCheck.java')]
if a.candidate:sources.extend([root/'src/main/java/pro/erez/interstice/vehicle/RadioBuffer.java',Path(__file__).with_name('RadioBufferCheck.java')])
args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+core.as_posix()+';'+(out/'jlayer-1.0.1.jar').as_posix()+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+f.as_posix()+'"' for f in sources)+'\n','utf8')
subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(out/('probe-'+label+'.jar'),'w') as z,zipfile.ZipFile(core) as source:
 for n in source.namelist():
  if not a.candidate and n.startswith('pro/erez/interstice/vehicle/RadioBuffer') and n.endswith('.class'):z.writestr(n,source.read(n))
 for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
if a.candidate:(out/'candidate-source.sha256').write_text(hashlib.sha256((root/'src/main/java/pro/erez/interstice/vehicle/RadioBuffer.java').read_bytes()).hexdigest(),'ascii')
print('DECODER_ONLY_'+label.upper()+'_PROBE_READY')
