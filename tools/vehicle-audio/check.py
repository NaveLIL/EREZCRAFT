from pathlib import Path
import os,subprocess,zipfile,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-r1/component';stage.mkdir(parents=True,exist_ok=True)
jar=next(Path('C:/Users/Dimon/.gradle/caches/modules-2/files-2.1/javazoom/jlayer/1.0.1').rglob('jlayer-1.0.1.jar'))
mapped=Path('C:/Users/Dimon/.gradle/caches/neoformruntime/intermediate_results/compiledWithNeoForge_be31facac60e1172cb3289c2502b08c0f3fc786a_output.jar')
deps=[mapped,jar,*[Path(s) for s in (root/'build/moddev/studioKizyaLegacyClasspath.txt').read_text('utf8').splitlines()]]
sources=[root/'src/clientUi/java/pro/erez/clientui/audio/RadioPcmStream.java',root/'src/clientUi/java/pro/erez/clientui/vehicle/VehicleLayout.java',Path(__file__).with_name('AudioCheck.java')]
args=stage/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+os.pathsep.join(p.as_posix() for p in deps)+'"\n-d "'+stage.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources),encoding='utf8')
java=root/'.verification/toolchain/jdk-21.0.12.1+1/bin';subprocess.run([str(java/'javac.exe'),'@'+str(args)],check=True)
subprocess.run([str(java/'java.exe'),'-cp',os.pathsep.join([str(stage),*[str(p) for p in deps]]),'pro.erez.clientui.audio.AudioCheck',str(stage/'proof.json')],check=True)
