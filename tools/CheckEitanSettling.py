"""Real Sable settling gate, confined to the existing disposable R14 server."""
from pathlib import Path
import argparse,json,subprocess

root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser();parser.add_argument('label');parser.add_argument('--pitch',type=float,default=0);parser.add_argument('--yaw',type=float,default=0);args=parser.parse_args()
assert args.label.replace('-','').replace('_','').isalnum()
code=r'''
import subprocess,json,time,re,math
name='erezcraft-eitan-r14-check-20261031'
body='d6c4b52c-b721-4c1c-b608-bf581619fee2'
def r(s):return re.sub(r'\x1b\[[0-9;]*m','',subprocess.check_output(['docker','exec',name,'rcon-cli',s],text=True))
assert 'Mass:' in r('sable info '+body)
r('sable teleport '+body+' 0 72 0 YAW PITCH')
time.sleep(8)
samples=[]
for i in range(32):
 text=r('sable info '+body)
 def v(label):return [float(x) for x in re.search(label+r': ([^\n]+)',text).group(1).split()]
 p=v('Position');q=v('Orientation');vel=v('Linear Velocity');ang=v('Angular Velocity')
 samples.append(dict(time=time.monotonic(),position=p,velocity=vel,up_y=1-2*(q[0]**2+q[2]**2),speed=math.sqrt(sum(x*x for x in vel)),spin=math.sqrt(sum(x*x for x in ang))))
 time.sleep(.5)
tail=samples[-16:]
summary=dict(min_up_y=min(s['up_y'] for s in tail),max_speed=max(s['speed'] for s in tail),max_spin=max(s['spin'] for s in tail),height_range=max(s['position'][1] for s in tail)-min(s['position'][1] for s in tail))
summary['max_observed_speed']=max(math.dist(a['position'],b['position'])/(b['time']-a['time']) for a,b in zip(tail,tail[1:]))
# Sable's reported velocity includes its within-step gravity phase. Compare
# actual positions over wall time as well, retaining raw velocity in the report.
passed=summary['min_up_y']>.995 and summary['max_observed_speed']<.01 and summary['max_spin']<.03 and summary['height_range']<.01
print(json.dumps(dict(passed=passed,summary=summary,samples=samples,scope='Unoccupied flat stone platform, no client or production world used.')))
'''.replace('YAW',str(args.yaw)).replace('PITCH',str(args.pitch))
p=subprocess.run(['ssh','-o','BatchMode=yes','-o','ConnectTimeout=8','minecraft','python3','-'],input=code,capture_output=True,text=True,encoding='utf8',timeout=55)
if p.returncode:raise RuntimeError(p.stderr)
result=json.loads(p.stdout)
out=root/'.verification/eitan-r14'/('settling-'+args.label+'.json');out.write_text(json.dumps(result,indent=2)+'\n',encoding='utf8')
print(json.dumps(dict(passed=result['passed'],summary=result['summary'],report=str(out))))
