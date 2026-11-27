"""Original H01 cross-plane diesel-inspired sound design; no E01 recording reuse."""
from pathlib import Path
import sys,json,hashlib,subprocess
ROOT=Path(__file__).resolve().parents[2];sys.path.insert(0,str(ROOT/'.verification/vehicle-audio-r1/python'))
import numpy as np,imageio_ffmpeg
rate=44100;ffmpeg=imageio_ffmpeg.get_ffmpeg_exe();out=ROOT/'src/main/resources/assets/interstice/sounds/hummer';out.mkdir(parents=True,exist_ok=True)
def normal(x,rms=.19):
    x=x-np.mean(x);x=x*rms/max(1e-9,np.sqrt(np.mean(x*x)));return np.tanh(x).astype('<f4')
def noise(n,seed,cut):
    r=np.random.default_rng(seed);f=np.fft.rfftfreq(n,1/rate);return np.fft.irfft(np.fft.rfft(r.normal(size=n))/(1+(f/cut)**4),n)
def motor(seconds,hz,load):
    n=int(seconds*rate);t=np.arange(n)/rate;phase=2*np.pi*hz*t
    # Separate banks, low exhaust pulse and restrained injection clatter.
    banks=sum((1/k**1.35)*np.sin(k*phase+.23*np.sin(phase/4)) for k in range(1,12))
    air=noise(n,51,1100+load*1700);pulse=(.5+.5*np.cos(phase))**9
    crank=.16*np.sin(phase*.5)+.06*np.sin(phase*.25)
    x=banks*.50+crank+air*(.08+load*.07)+pulse*noise(n,52,6500)*.27
    fade=882;f=np.linspace(0,1,fade);x[:fade]=x[:fade]*f+x[-fade:]*(1-f);x[-fade:]=x[:fade]
    return normal(x,.20+load*.04)
sounds={'idle':motor(4,48,0),'load':motor(4,64,1)}
n=int(.26*rate);t=np.arange(n)/rate;sounds['latch']=normal((np.sin(2*np.pi*112*t)+.4*np.sin(2*np.pi*684*t))*np.exp(-t*25)+noise(n,11,4500)*np.exp(-t*65),.14)
n=int(.65*rate);t=np.arange(n)/rate;sounds['hinge']=normal(noise(n,12,1700)*np.exp(-t*4)+.08*np.sin(2*np.pi*210*t)*np.exp(-t*8),.065)
proof={};events={}
for name,x in sounds.items():
    target=out/(name+'.ogg');subprocess.run([ffmpeg,'-v','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','pipe:0','-fflags','+bitexact','-flags:a','+bitexact','-map_metadata','-1','-c:a','libvorbis','-q:a','5',str(target)],input=x.tobytes(),check=True)
    proof[name]=dict(seconds=len(x)/rate,channels=1,sha256=hashlib.sha256(target.read_bytes()).hexdigest(),bytes=target.stat().st_size)
    events['hummer.'+name]={'sounds':[{'name':'interstice:hummer/'+name,'stream':False,'attenuation_distance':32}]}
p=ROOT/'art/audio/hummer-v1';p.mkdir(parents=True,exist_ok=True);(p/'sounds.json').write_text(json.dumps(events,indent=2)+'\n')
(ROOT/'src/main/resources/assets/interstice/provenance/hummer_audio.json').write_text(json.dumps(dict(origin='Original deterministic EREZ Dev DSP. Diesel-inspired artistic sound, not an OEM recording or simulated RPM measurement.',generator='tools/hummer/BuildSounds.py',files=proof),indent=2)+'\n')
print(json.dumps(dict(sounds=len(sounds),bytes=sum(v['bytes'] for v in proof.values()))))
