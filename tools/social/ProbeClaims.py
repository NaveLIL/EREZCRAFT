"""Use the isolated runtime harness with an independent claims acceptance mod."""
from pathlib import Path
import subprocess,sys,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
classes=S/'claims-classes';classes.mkdir(exist_ok=True)
cp=(S/'runtime.args').read_text(encoding='utf8').split('-cp "',1)[1].split('"',1)[0]+';'+(S/'erez-social-0.1.0.jar').as_posix()
args=S/'claims.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+(R/'tools/social/ClaimsCheck.java').as_posix()+'"\n',encoding='utf8')
if sys.argv[1]=='start':
 subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
 with zipfile.ZipFile(S/'erez-claims-check.jar','w',zipfile.ZIP_DEFLATED) as z:
  for f in classes.rglob('*.class'):z.write(f,f.relative_to(classes).as_posix())
  z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_claims_check"\nversion="1"\ndisplayName="Owned claim and RD01 acceptance"\n')
t=(R/'tools/social/ProbeRuntime.py').read_text(encoding='utf8').replace("R=Path(__file__).resolve().parents[2]","R=Path("+repr(str(R))+")").replace('erez-social-check.jar','erez-claims-check.jar').replace('social-runtime.json','social-claims.json')
generated=S/'probe-claims-generated.py';generated.write_text(t,encoding='utf8')
subprocess.run([sys.executable,str(generated),*sys.argv[1:]],check=True)
