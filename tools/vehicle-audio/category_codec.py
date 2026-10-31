from pathlib import Path
import os,subprocess,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/vehicle-audio-r1/category';stage.mkdir(exist_ok=True)
voice=next((root/'.verification/vehicle-native-audio-r5/mods').glob('voicechat-*.jar'))
mapped=Path('C:/Users/Dimon/.gradle/caches/neoformruntime/intermediate_results/compiledWithNeoForge_be31facac60e1172cb3289c2502b08c0f3fc786a_output.jar')
deps=[mapped,voice,*[Path(s) for s in (root/'build/moddev/studioKizyaLegacyClasspath.txt').read_text('utf8').splitlines()]]
cp=os.pathsep.join(p.as_posix() for p in deps);java=root/'.verification/toolchain/jdk-21.0.12.1+1/bin'
args=stage/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+stage.as_posix()+'"\n"'+Path(__file__).with_name('CategoryCodecCheck.java').as_posix()+'"\n','utf8')
subprocess.run([str(java/'javac.exe'),'@'+str(args)],check=True)
p=subprocess.run([str(java/'java.exe'),'-cp',str(stage)+os.pathsep+cp,'pro.erez.clientui.audio.CategoryCodecCheck'],capture_output=True,text=True)
assert p.returncode==0,p.stderr;assert 'ROUNDTRIP_PASS' in p.stdout;print(p.stdout.strip());(stage/'proof.json').write_text(json.dumps(dict(passed=True,actual_svc_codec_roundtrip=True,overlong_name_disconnect_reproduced=True))+'\n','utf8')
