"""Standalone radio service uses unchanged JLayer and SVC/opus4j artifacts."""
from pathlib import Path
import subprocess,zipfile,json,hashlib,argparse
p=argparse.ArgumentParser();p.add_argument('--revision',type=int,default=2);a=p.parse_args();assert a.revision in [1,2]
root=Path(__file__).resolve().parents[2];out=root/'.verification/direct-radio-r1';out.mkdir(exist_ok=True)
source=out/'src/pro/erez/interstice/vehicle';source.mkdir(parents=True,exist_ok=True)
s=(root/'src/main/java/pro/erez/interstice/vehicle/RadioBuffer.java').read_text('utf8')
s=s.replace('https://files.erezcraft.com/radio/galgalatz.mp3','https://glzwizzlv.bynetcdn.com/glglz_mp3').replace('https://files.erezcraft.com/radio/galei-tzahal.mp3','https://glzwizzlv.bynetcdn.com/glz_mp3').replace('getHost().equals("files.erezcraft.com")','getHost().equals("glzwizzlv.bynetcdn.com")')
(source/'RadioBuffer.java').write_text(s,'utf8');(source/'RadioHub.java').write_bytes(Path(__file__).with_name('RadioHub.java').read_bytes())
svc=root/'.verification/vehicle-ui-release/client/mods/voicechat-neoforge-1.21.1-2.6.22.jar';jlayer=root/'.verification/radio-continuity-r1/jlayer-1.0.1.jar';classes=out/'classes';classes.mkdir(exist_ok=True)
args=out/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+svc.as_posix()+';'+jlayer.as_posix()+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in source.glob('*.java'))+'\n','utf8')
subprocess.run([str(root/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=out/('erez-radio-hub-r'+str(a.revision)+'.jar')
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
proof=dict(revision=a.revision,jar=str(jar),sha256=hashlib.sha256(jar.read_bytes()).hexdigest(),svc=str(svc),svc_sha256=hashlib.sha256(svc.read_bytes()).hexdigest(),jlayer=str(jlayer),jlayer_sha256=hashlib.sha256(jlayer.read_bytes()).hexdigest())
(out/'hub.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print(json.dumps(proof))
