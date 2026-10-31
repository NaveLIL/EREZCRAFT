from pathlib import Path
import os,subprocess,argparse
p=argparse.ArgumentParser();p.add_argument('--profile',default='vehicle-native-svc-r1');p.add_argument('--output',default='voice-filter');a=p.parse_args()
assert a.profile.startswith('vehicle-native-') and a.output.startswith('voice-filter') and '/' not in a.profile+a.output and '\\' not in a.profile+a.output
root=Path(__file__).resolve().parents[2];fixture=root/'.verification'/a.profile;out=root/'.verification/vehicle-audio-r1'/a.output;out.mkdir(exist_ok=True)
base=(fixture/'javac.args').read_text('utf8');cp=base.split('-cp "',1)[1].split('"',1)[0]
args=out/'javac.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+out.as_posix()+'"\n"'+Path(__file__).with_name('VoiceFilterCheck.java').as_posix()+'"\n','utf8')
java=root/'.verification/toolchain/jdk-21.0.12.1+1/bin'
subprocess.run([str(java/'javac.exe'),'@'+str(args)],check=True)
runtime=out/'java.args';runtime.write_text('-cp "'+out.as_posix()+os.pathsep+cp+'"\npro.erez.clientui.audio.VoiceFilterCheck\n"'+(out/'proof.json').as_posix()+'"\n','utf8')
subprocess.run([str(java/'java.exe'),'@'+str(runtime)],check=True)
