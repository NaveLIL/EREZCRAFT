"""Narrow contact patch preserving the accepted RD01 candidate and production base."""
from pathlib import Path
import hashlib,io,json,re,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/vehicle-contacts-r1';STAGE.mkdir(exist_ok=True)
JDK=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin'
args=(ROOT/'.verification/rd01-native-r2/javac.args').read_text('utf-8');cp=(ROOT/'build/classes/java/main').as_posix()+';'+re.search(r'-cp "([^"]+)"',args).group(1)
sources=[ROOT/'src/main/java/pro/erez/interstice/vehicle'/f'{name}.java' for name in ['VehicleImpactMath','VehicleContacts','VehicleAccess','VehiclesBootstrap']]
sources+=list(Path(__file__).parent.glob('*Check.java'))
classes=STAGE/'classes';classes.mkdir(exist_ok=True)
argfile=STAGE/'javac.args';argfile.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+p.as_posix()+'"' for p in sources)+'\n','utf-8')
subprocess.run([str(JDK/'javac.exe'),'@'+str(argfile)],check=True)
base=ROOT/'.verification/rd01-r1/interstice-0.7.0-preview.148-roadbuilder-r1-cdf8fd487d.jar'
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='cdf8fd487d11acea6f2217ce808450c1f98ccb6a574be796131247e503787679'
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for f in (classes/'pro/erez/interstice/vehicle').glob('*.class'):new[f.relative_to(classes).as_posix()]=f.read_bytes()
n='data/interstice/damage_type/vehicle_impact.json';new[n]=(ROOT/'src/main/resources'/n).read_bytes()
for lang,label in [('en_us','%1$s was struck by a vehicle'),('ru_ru','%1$s попал под транспорт')]:
 n=f'assets/interstice/lang/{lang}.json';d=json.loads(old[n]);d['death.attack.interstice.vehicle_impact']=label;d['death.attack.interstice.vehicle_impact.player']=label+' (%2$s)';new[n]=(json.dumps(d,ensure_ascii=False,indent=2)+'\n').encode()
version='0.7.0-preview.149-vehicle-contacts'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.148-roadbuilder-r1',version.encode())
changed=[n for n in old if new[n]!=old[n]]
assert set(changed)<={'pro/erez/interstice/vehicle/VehicleAccess.class','pro/erez/interstice/vehicle/VehiclesBootstrap.class','META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF',*[f'assets/interstice/lang/{n}.json' for n in ['en_us','ru_ru']]},changed
assert 'pro/erez/interstice/vehicle/VehicleAccess.class' in changed
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,11,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
proof=dict(jar=str(jar),sha256=digest,version=version,base_sha256=sha(base.read_bytes()),changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),production_touched=False)
(STAGE/'candidate.json').write_text(json.dumps(proof,indent=2)+'\n','utf-8')
with zipfile.ZipFile(STAGE/'erez-vehicle-contact-check.jar','w') as z:
 for f in (classes/'pro/erez/launcher/ocean').glob('*.class') if (classes/'pro/erez/launcher/ocean').exists() else []:z.write(f,f.relative_to(classes).as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_vehicle_contact_check"\nversion="1"\ndisplayName="Owned vehicle contact acceptance"\n')
if (classes/'VehicleImpactMathCheck.class').exists():subprocess.run([str(JDK/'java.exe'),'-cp',str(classes),'VehicleImpactMathCheck'],check=True)
print(json.dumps(proof))
