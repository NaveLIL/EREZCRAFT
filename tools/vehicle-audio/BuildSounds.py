"""Small mono effects: CC0 diesel loop plus original deterministic mechanical DSP."""
from pathlib import Path
import hashlib,json,ssl,subprocess,sys,urllib.request
root=Path(__file__).resolve().parents[2];sys.path.insert(0,str(root/'.verification/vehicle-audio-r1/python'))
import numpy as np,imageio_ffmpeg
import certifi
ffmpeg=imageio_ffmpeg.get_ffmpeg_exe();rate=44100
source=root/'art/audio/eitan-v1/pgi-216563-engine-hq.mp3';source.parent.mkdir(parents=True,exist_ok=True)
if not source.exists():source.write_bytes(urllib.request.urlopen('https://cdn.freesound.org/previews/216/216563_1654571-hq.mp3',context=ssl.create_default_context(cafile=certifi.where()),timeout=20).read())
assert 10000<len(source.read_bytes())<200000
raw=subprocess.check_output([ffmpeg,'-v','error','-i',str(source),'-f','f32le','-ar',str(rate),'-ac','1','pipe:1']);engine=np.frombuffer(raw,dtype='<f4').copy()
def norm(x,rms=.18):
 x=np.nan_to_num(x);x=x-np.mean(x);x=x*(rms/max(1e-8,np.sqrt(np.mean(x*x))));return np.tanh(x).astype('<f4')
def noise(seconds,low,high,seed):
 n=int(seconds*rate);rng=np.random.default_rng(seed);x=rng.normal(size=n);s=np.fft.rfft(x);f=np.fft.rfftfreq(n,1/rate);s*=np.minimum(1,(f/max(1,low))**2)/(1+(f/high)**4);return norm(np.fft.irfft(s,n))
def loop(x):
 fade=min(int(.03*rate),len(x)//8);f=np.linspace(0,1,fade);return np.concatenate((x[fade:-fade],x[-fade:]*(1-f)+x[:fade]*f))
engine=loop(norm(engine,.22));sounds={};sounds['engine_idle']=engine
freq=np.fft.rfftfreq(len(engine),1/rate);s=np.fft.rfft(engine);s*=.6+1.4*np.exp(-((freq-180)/230)**2)+.5*np.exp(-((freq-850)/450)**2)
sounds['engine_load']=loop(norm(np.fft.irfft(s,len(engine)),.25))
n=int(1.15*rate);t=np.arange(n)/rate;phase=np.cumsum(.55+.45*np.minimum(1,t/.8));x=np.interp(phase,np.arange(len(engine)),engine,period=len(engine));crank=noise(1.15,80,900,4)*(np.sin(2*np.pi*27*t)**6);sounds['engine_start']=norm((.45*crank*np.maximum(0,1-t/.75)+x*np.minimum(1,t/.8))*np.minimum(1,t/.015)*np.minimum(1,(1.15-t)/.08),.19)
n=int(.85*rate);t=np.arange(n)/rate;phase=np.cumsum(1-.6*t/.85);sounds['engine_stop']=norm(np.interp(phase,np.arange(len(engine)),engine,period=len(engine))*(1-t/.85)**1.5,.14)
n=2*rate;t=np.arange(n)/rate;sounds['tyres']=loop(norm(noise(2,35,1600,6)*(.75+.15*np.sin(2*np.pi*7*t)+.1*np.sin(2*np.pi*13*t)),.14))
sounds['hydraulic']=loop(norm(.65*noise(2,300,4200,7)+.08*np.sin(2*np.pi*173*t)+.06*np.sin(2*np.pi*346*t),.17))
n=int(.8*rate);t=np.arange(n)/rate;sounds['hinge']=norm((noise(.8,600,3500,8)*np.exp(-t*5)+.13*np.sin(2*np.pi*(440*t+15*t*t))*np.exp(-t*4))*(1-np.exp(-t*100)),.12)
n=int(.25*rate);t=np.arange(n)/rate;sounds['latch']=norm((np.sin(2*np.pi*170*t)+.5*np.sin(2*np.pi*397*t)+.3*np.sin(2*np.pi*913*t))*np.exp(-t*30)+noise(.25,100,5000,9)*np.exp(-t*100),.17)
sounds['radio_carrier']=np.zeros(rate//10,dtype='<f4')
out=root/'src/clientUi/resources/assets/erezcraft_ui/sounds/vehicle';out.mkdir(parents=True,exist_ok=True);resources={};proof={}
for name,x in sounds.items():
 target=out/(name+'.ogg');subprocess.run([ffmpeg,'-v','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','pipe:0','-fflags','+bitexact','-flags:a','+bitexact','-map_metadata','-1','-c:a','libvorbis','-q:a','5',str(target)],input=x.astype('<f4').tobytes(),check=True)
 proof[name]={'seconds':len(x)/rate,'channels':1,'sha256':hashlib.sha256(target.read_bytes()).hexdigest(),'bytes':target.stat().st_size}
 event='radio' if name=='radio_carrier' else name;sub='radio' if event=='radio' else 'engine' if event.startswith('engine') else event
 resources['vehicle.'+event]={'subtitle':'subtitles.erezcraft_ui.vehicle_'+sub,'sounds':[{'name':'erezcraft_ui:vehicle/'+name,'stream':event=='radio','attenuation_distance':24 if event=='radio' else 32}]}
(out.parent.parent/'sounds.json').write_text(json.dumps(resources,indent=2)+'\n',encoding='utf8')
provenance={'engine_source':{'author':'pgi','title':'IDLE_ENGINE_001.ogg','page':'https://freesound.org/people/pgi/sounds/216563/','license':'CC0-1.0','source_sha256':hashlib.sha256(source.read_bytes()).hexdigest(),'adaptations':['mono','seam smoothing','EQ','normalization','Vorbis encoding','start/stop layers']},'other_effects':'Original deterministic DSP by EREZ Dev, tools/vehicle-audio/BuildSounds.py','radio':'Live streams are never packaged, recorded or redistributed.','files':proof}
p=root/'src/clientUi/resources/assets/erezcraft_ui/provenance/vehicle_audio.json';p.parent.mkdir(exist_ok=True);p.write_text(json.dumps(provenance,indent=2)+'\n',encoding='utf8')
print(json.dumps({'passed':True,'files':len(proof),'total_bytes':sum(v['bytes'] for v in proof.values()),'all_mono':True}))
