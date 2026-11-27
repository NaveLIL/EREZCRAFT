"""Build the owned full-server social dependency and persistence fixture."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1'
t=(R/'tools/create-expansion/SmokeCheck.java').read_text(encoding='utf8')
t=t.replace('erez_create_expansion_check','erez_social_smoke').replace('expansion-smoke.json','social-smoke.json').replace('.owned-create-expansion','.owned-social-economy')
t=t.replace('"tfmg","createbigcannons","create_winery","brewery","farm_and_charm","architectury","ritchiesprojectilelib","foundation","create","sable","distanthorizons"','"couplesmod","emotecraft","playeranimator","exposure","lightmanscurrency","openpartiesandclaims","foundation","create","sable","distanthorizons"')
t=t.replace('"tfmg","createbigcannons","create_winery","brewery","farm_and_charm"','"couplesmod","exposure","lightmanscurrency"')
src=S/'smoke-source/pro/erez/launcher/ocean/SmokeCheck.java';src.parent.mkdir(parents=True,exist_ok=True);src.write_text(t,encoding='utf8')
classes=S/'smoke-classes';classes.mkdir(exist_ok=True)
args=S/'smoke.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf8')+'"\n-d "'+classes.as_posix()+'"\n"'+src.as_posix()+'"\n',encoding='utf8')
subprocess.run([str(R/'.verification/toolchain/jdk-21.0.12.1+1/bin/javac.exe'),'@'+str(args)],check=True)
jar=S/'erez-social-smoke.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for p in classes.rglob('*.class'):z.write(p,p.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_social_smoke"\nversion="1"\ndisplayName="Owned social addon compatibility fixture"\n')
print(json.dumps({'jar':str(jar),'sha256':hashlib.sha256(jar.read_bytes()).hexdigest()}))
