"""Selective RD01 candidate on the exact accepted server147 baseline."""
from pathlib import Path
import io,json,zipfile,hashlib
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/rd01-r1';STAGE.mkdir(exist_ok=True)
base_info=json.loads((ROOT/'.verification/hummer-command-fix/core.json').read_text(encoding='utf-8'));base=Path(base_info['jar'])
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='1e2d540f2e5a57f8b282f3b824837f5c46de20079a109939a84fe9370275a6cf'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);classes=ROOT/'build/classes/java/main'
for pattern in ['Rd01*.class','Road*.class']:
 for f in classes.rglob(pattern):new[f.relative_to(classes).as_posix()]=f.read_bytes()
patched=['vehicle/VehiclesBootstrap','vehicle/VehicleAccess','vehicle/VehicleCommands','vehicle/HummerTerrainContact','vehicle/EitanTerrainContact','mixin/VehicleViewBobbingMixin','mixin/EitanWheelContactMixin']
for path in patched:
 n='pro/erez/interstice/'+path+'.class';new[n]=(classes/n).read_bytes()
resources=ROOT/'src/main/resources'
for f in resources.rglob('*'):
 if not f.is_file():continue
 n=f.relative_to(resources).as_posix()
 if any(part in n for part in ['rd01','/road/','/road_','asphalt_road','bridge_road_deck']):new[n]=f.read_bytes()
mix=json.loads(old['interstice.mixins.json'])
for name in ['Rd01WheelContactMixin','Rd01SeatedEyeMixin','Rd01PassengerLoadMixin','Rd01PhysicsColliderMixin']:
 if name not in mix['mixins']:mix['mixins'].append(name)
for name in ['Rd01CameraViewMixin','Rd01HumanoidPoseMixin']:
 if name not in mix['client']:mix['client'].append(name)
new['interstice.mixins.json']=(json.dumps(mix,indent=2)+'\n').encode()
version='0.7.0-preview.148-roadbuilder-r1'
for name in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:
 new[name]=old[name].replace(b'0.7.0-preview.147-hummer-commands',version.encode()).replace(b'0.7.0-preview.146-hummer-r1',version.encode())
for language in ['ru_ru','en_us']:
 n=f'assets/interstice/lang/{language}.json';d=json.loads(old[n]);source=json.loads((resources/n).read_text(encoding='utf-8'))
 d.update({k:v for k,v in source.items() if 'rd01' in k or any(t in k for t in ['asphalt_road','road_foundation','road_bridge','bridge_road_deck','road_fill','road_mix'])})
 new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode()
name='assets/interstice/sounds.json';events=json.loads(old[name]);events.update(json.loads((ROOT/'art/audio/rd01-v1/sounds.json').read_text(encoding='utf-8')));new[name]=(json.dumps(events,indent=2)+'\n').encode()
name='data/minecraft/tags/block/mineable/pickaxe.json';d=json.loads(old[name]) if name in old else {'replace':False,'values':[]}
for id in ['asphalt_road','road_foundation','bridge_road_deck','road_bridge_support','road_fill']:
 if 'interstice:'+id not in d['values']:d['values'].append('interstice:'+id)
new[name]=(json.dumps(d,indent=2)+'\n').encode()
allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF','interstice.mixins.json','assets/interstice/sounds.json','data/minecraft/tags/block/mineable/pickaxe.json',*[f'assets/interstice/lang/{n}.json' for n in ['en_us','ru_ru']],*[f'pro/erez/interstice/{n}.class' for n in patched]}
changed=[n for n in old if new[n]!=old[n]]
assert set(changed)<=allowed,changed
assert all(new[n]==value for n,value in old.items() if n not in allowed)
buffer=io.BytesIO()
with zipfile.ZipFile(buffer,'w',zipfile.ZIP_DEFLATED) as z:
 for n,value in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,value)
digest=sha(buffer.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buffer.getvalue())
proof=dict(jar=str(jar),sha256=digest,version=version,base_jar=str(base),base_sha256=base_info['sha256'],changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),production_touched=False)
(STAGE/'candidate.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8')
print(json.dumps(dict(jar=str(jar),sha256=digest,preserved=proof['preserved'],added=len(proof['added']))))
