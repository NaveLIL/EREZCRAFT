"""SK05 over the exact accepted alpha.33, excluding unrelated development work."""
from pathlib import Path
import io,zipfile,json,hashlib
ROOT=Path(__file__).resolve().parents[1];STAGE=ROOT/'.verification/skat-usability-release';STAGE.mkdir(exist_ok=True)
base=ROOT/'.verification/vehicle-render-final/interstice-0.7.0-preview.135-vehicle-render.jar'
sha=lambda b:hashlib.sha256(b).hexdigest();assert sha(base.read_bytes())=='2d5ea5554bcfb89e4a7442233614b46aac9d74e0c2fd3e5d9c1e6629798cf729'
version='0.7.0-preview.137-skat-usability'
classes=['ship/'+n for n in ['SkatBlock','SkatOpeningBlock','SkatData','SkatHelmEntity','SkatShips','SkatNetwork','SkatInteractions','SkatUsabilityData','SkatWorkshops','SkatWorkshopMenus','SkatRefit']]+['client/'+n for n in ['SkatClient','SkatInteractionHints','SkatCargoPanelScreen','SkatWorkshopScreens']]
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);classfiles=[]
for stem in classes:
    p=ROOT/'build/classes/java/main/pro/erez/interstice'/stem
    for f in [p.with_suffix('.class'),*p.parent.glob(p.name+'$*.class')]:
        assert f.is_file(),str(f);n=str(f.relative_to(ROOT/'build/classes/java/main')).replace('\\','/');new[n]=f.read_bytes();classfiles.append(n)
resources=json.loads((ROOT/'.verification/skat-usability/resources.json').read_text())
names=['data/interstice/skat/sk03.json','assets/interstice/provenance/skat_usability.json']
names+=['assets/interstice/models/block/skat/c'+str(i)+'.json' for i in resources['changed_models']]
names+=['assets/interstice/blockstates/'+n+'.json' for n in ['skat_part','skat_cargo','skat_helm','skat_seat','skat_opening','skat_boarding']]
names+=['assets/interstice/lang/'+lang+'.json' for lang in ['ru_ru','en_us']]
for n in names:new[n]=(ROOT/'src/main/resources'/n).read_bytes()
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.135-vehicle-render',version.encode())
changed=[n for n in new if old.get(n)!=new[n]]
allowed=set(classfiles+names+['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']);assert set(changed)<=allowed
assert all(new[n]==b for n,b in old.items() if n.endswith('.png') or n.startswith(('pro/erez/interstice/eitan/','pro/erez/interstice/ocean/','pro/erez/interstice/worldgen/','pro/erez/interstice/mixin/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
    for n,b in sorted(new.items()):
        i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
jar=STAGE/('interstice-'+version+'.jar')
if jar.exists():assert jar.read_bytes()==buf.getvalue(),'Immutable candidate differs; increment preview'
else:jar.write_bytes(buf.getvalue())
d=dict(passed=True,mod_version=version,jar=str(jar),jar_sha256=sha(jar.read_bytes()),base_jar_sha256=sha(base.read_bytes()),server_base_sha256='a155305e779aa1344a4efbdb6c37b3e0579a95d35d99dd79d538b34c2088f877',changed_entries=changed,class_sha256={n:sha(new[n]) for n in classfiles},preserved_entries=sum(new.get(n)==b for n,b in old.items()),textures_and_physics_unchanged=True,resources=resources)
(STAGE/'input.json').write_text(json.dumps(d,indent=2)+'\n');print(json.dumps(dict(passed=True,jar=str(jar),sha256=d['jar_sha256'],changed=len(changed))))
