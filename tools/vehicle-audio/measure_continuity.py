"""Read live PCM at 50Hz inside the actual main container. Tiny helper, never a game client."""
from pathlib import Path
import argparse,subprocess,json
root=Path(__file__).resolve().parents[2];stage=root/'.verification/radio-continuity-r1'
p=argparse.ArgumentParser();p.add_argument('station',type=int,choices=[1,2]);p.add_argument('--seconds',type=int,default=120);p.add_argument('--label',default='relay');a=p.parse_args()
probe=stage/'probe-candidate.jar'
subprocess.run(['scp','-q','-o','BatchMode=yes',str(probe),'minecraft:/tmp/erez-radio-probe-candidate.jar'],check=True,timeout=30)
code=r'''import subprocess,json
name='erezcraft-minecraft-1'
subprocess.run(['docker','cp','/tmp/erez-radio-probe-candidate.jar',name+':/tmp/erez-radio-probe-candidate.jar'],check=True,capture_output=True)
r=subprocess.run(['docker','exec',name,'java','-Xms16m','-Xmx96m','-cp','/tmp/erez-radio-probe-candidate.jar:/tmp/erez-radio-jlayer.jar','pro.erez.interstice.vehicle.RadioContinuityCheck',str(STATION),str(SECONDS)],capture_output=True,text=True,timeout=SECONDS+15)
assert r.returncode==0,r.stderr
print(r.stdout.strip())
'''.replace('STATION',str(a.station)).replace('SECONDS',str(a.seconds))
r=subprocess.run(['ssh','-T','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,text=True,capture_output=True,encoding='utf8',timeout=a.seconds+40)
assert r.returncode==0,r.stderr
d=json.loads(r.stdout);(stage/(a.label+'-station'+str(a.station)+'.json')).write_text(json.dumps(d,indent=2)+'\n','utf8');print(json.dumps(d))
assert d['connections']==1 and d['steadyUnderflows']==0 and d['nonzeroFrames']>d['frames']*.9
