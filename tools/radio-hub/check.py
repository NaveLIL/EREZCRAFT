from pathlib import Path
import subprocess,argparse
root=Path(__file__).resolve().parents[2];stage=root/'.verification/direct-radio-r1'
p=argparse.ArgumentParser();p.add_argument('station',type=int);p.add_argument('--seconds',type=int,default=120);p.add_argument('--pair',action='store_true');p.add_argument('--label',default='direct');a=p.parse_args();assert a.label.replace('-','').isalnum()
svc=root/'.verification/vehicle-ui-release/client/mods/voicechat-neoforge-1.21.1-2.6.22.jar';classes=stage/'check-classes';classes.mkdir(exist_ok=True)
sources=[root/'src/clientUi/java/pro/erez/clientui/audio/DirectRadioStream.java',Path(__file__).with_name('DirectStreamCheck.java')]
args=stage/('check-'+str(a.station)+'.args');args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+svc.as_posix()+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources)+'\n','utf8')
java=root/'.verification/toolchain/jdk-21.0.12.1+1/bin'
subprocess.run([str(java/'javac.exe'),'@'+str(args)],check=True)
subprocess.run([str(java/'java.exe'),'-Xmx96m','-cp',str(classes)+';'+str(svc),'pro.erez.radio.check.DirectStreamCheck',str(a.station),str(a.seconds),str(stage/(a.label+'-station'+str(a.station)+'.json'))]+(['pair'] if a.pair else []),check=True)
