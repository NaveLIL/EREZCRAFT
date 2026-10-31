"""Pause only the owned radio process for350ms; verify the real TLS buffer absorbs it."""
from pathlib import Path
import subprocess,time,sys,json
root=Path(__file__).resolve().parents[2];sys.path.insert(0,str(root/'tools/vehicle-audio'));from relay import remote
process=subprocess.Popen([sys.executable,str(Path(__file__).with_name('check.py')),'1','--seconds','30','--pair','--label','jitter-r2'])
time.sleep(8)
code=r'''from pathlib import Path
import subprocess,signal,time,os,json
pid=int(subprocess.check_output(['systemctl','show','erezcraft-radio','--property=MainPID','--value'],text=True));assert pid>1 and b'pro.erez.interstice.vehicle.RadioHub' in Path('/proc/'+str(pid)+'/cmdline').read_bytes()
start=time.monotonic()
try:os.kill(pid,signal.SIGSTOP);time.sleep(.35)
finally:os.kill(pid,signal.SIGCONT)
print(json.dumps(dict(owned_radio_process_paused_ms=(time.monotonic()-start)*1000,minecraft_touched=False)))
'''
proof=json.loads(remote(code));assert process.wait(timeout=45)==0
p=root/'.verification/direct-radio-r1';proof['playback']=json.loads((p/'jitter-r2-station1.json').read_text('utf8'));assert proof['playback']['underflows']==proof['playback']['lateFrames']==0
(p/'jitter-r2.json').write_text(json.dumps(proof,indent=2)+'\n','utf8');print('REAL_VPS_350MS_PAUSE_ABSORBED')
