from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[2];stage=root/'.verification/discord-rp-r1/component';stage.mkdir(parents=True,exist_ok=True)
deps=[Path(x) for x in (root/'build/moddev/studioKizyaLegacyClasspath.txt').read_text().splitlines() if '/jna/' in x.replace('\\','/') or '/jna-platform/' in x.replace('\\','/') or '/gson/' in x.replace('\\','/')]
assert len(deps)==3,deps
sources=[*sorted((root/'src/clientUi/java/pro/erez/clientui/presence').glob('*.java'))]
sources=[p for p in sources if p.name!='ClientPresence.java']+[root/'src/clientUi/java/pro/erez/clientui/vehicle/VehicleLayout.java',Path(__file__).with_name('PresenceCheck.java')]
args=stage/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+os.pathsep.join(p.as_posix() for p in deps)+'"\n-d "'+stage.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources),encoding='utf8')
java=root/'.verification/toolchain/jdk-21.0.12.1+1/bin';subprocess.run([str(java/'javac.exe'),'@'+str(args)],check=True)
subprocess.run([str(java/'java.exe'),'-cp',os.pathsep.join([str(stage),*[str(p) for p in deps]]),'pro.erez.clientui.presence.PresenceCheck',str(stage/'proof.json')],check=True)
