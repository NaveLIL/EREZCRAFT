"""Narrow local H01 candidate on accepted production core145, never a full build."""
from pathlib import Path
import io,json,zipfile,hashlib
ROOT=Path(__file__).resolve().parents[2];stage=ROOT/'.verification/hummer-r1';stage.mkdir(exist_ok=True)
base=ROOT/'.verification/radio-continuity-release/interstice-0.7.0-preview.145-radio-continuity.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='021b494829adf04e7c2e287b34108d048973e945ac87e068b1efc12b05d11b01'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);classes=ROOT/'build/classes/java/main'
for f in classes.rglob('Hummer*.class'):new[f.relative_to(classes).as_posix()]=f.read_bytes()
for path in ['vehicle/VehiclesBootstrap','vehicle/VehicleAccess','mixin/VehicleViewBobbingMixin','mixin/EitanWheelContactMixin']:
    n='pro/erez/interstice/'+path+'.class';new[n]=(classes/n).read_bytes()
resources=ROOT/'src/main/resources'
for f in resources.rglob('*'):
    if f.is_file() and 'hummer' in f.relative_to(resources).as_posix().lower():new[f.relative_to(resources).as_posix()]=f.read_bytes()
mix=json.loads(old['interstice.mixins.json']);mix['mixins']+=['HummerWheelContactMixin','HummerSeatedEyeMixin','HummerPassengerLoadMixin'];mix['client']+=['HummerCameraViewMixin','HummerHumanoidPoseMixin'];new['interstice.mixins.json']=(json.dumps(mix,indent=2)+'\n').encode()
version='0.7.0-preview.146-hummer-r1'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.145-radio-continuity',version.encode())
for lang in ['en_us','ru_ru']:
    n=f'assets/interstice/lang/{lang}.json';d=json.loads(old[n]);d.update({'item.interstice.hummer_blueprint':'Hummer H01 · blueprint' if lang=='en_us' else 'Хаммер H01 · чертёж','key.interstice.hummer_panel':'Hummer controls' if lang=='en_us' else 'Панель Хаммера','interstice.hummer.created':'H01 created' if lang=='en_us' else 'Хаммер H01 готов','interstice.hummer.create_failed':'H01 assembly failed' if lang=='en_us' else 'Не удалось собрать Хаммер','interstice.hummer.clear_site':'Clear a loaded 4 × 7 site' if lang=='en_us' else 'Нужна свободная загруженная площадка 4 × 7','interstice.hummer.creative_blueprint':'Creative blueprint' if lang=='en_us' else 'Чертёж доступен в творческом режиме'});new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode()
sounds='assets/interstice/sounds.json';events=json.loads(old[sounds]);events.update(json.loads((ROOT/'art/audio/hummer-v1/sounds.json').read_text()));new[sounds]=(json.dumps(events,indent=2)+'\n').encode()
changed=[n for n in old if old[n]!=new[n]]
allowed={'META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF','interstice.mixins.json','assets/interstice/sounds.json',*[f'assets/interstice/lang/{n}.json' for n in ['en_us','ru_ru']],*[f'pro/erez/interstice/{n}.class' for n in ['vehicle/VehiclesBootstrap','vehicle/VehicleAccess','mixin/VehicleViewBobbingMixin','mixin/EitanWheelContactMixin']]}
assert set(changed)<=allowed,changed
assert all(new[n]==b for n,b in old.items() if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
    for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=stage/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
proof=dict(jar=str(jar),sha256=digest,version=version,changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==b for n,b in old.items()),production_touched=False)
(stage/'candidate.json').write_text(json.dumps(proof,indent=2)+'\n')
print(json.dumps(dict(jar=str(jar),sha256=digest,preserved=proof['preserved'],added=len(proof['added']))))
