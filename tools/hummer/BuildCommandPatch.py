"""Server command hotfix on the immutable accepted146; client payloads unchanged."""
from pathlib import Path
import hashlib,io,json,subprocess,zipfile
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/hummer-command-fix';STAGE.mkdir(exist_ok=True)
base=json.loads((ROOT/'.verification/hummer-r1/candidate.json').read_text(encoding='utf8'));assert base['sha256']=='2b01d441aef30497d331dd585eca22b3755219e03c79b821537e9bca4b291884'
with zipfile.ZipFile(base['jar']) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old)
for name in ['VehicleCommands','HummerBlueprintItem']:
 n='pro/erez/interstice/vehicle/'+name+'.class';new[n]=(ROOT/'build/classes/java/main'/n).read_bytes()
jdk=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin'
# Retain the accepted ownership SavedData class. Its disassembly is identical;
# the compiler's bookkeeping/constant-pool layout need not be copied.
name='pro.erez.interstice.vehicle.VehicleCommands$Owners'
a=subprocess.check_output([str(jdk/'javap.exe'),'-c','-p','-classpath',base['jar'],name])
b=subprocess.check_output([str(jdk/'javap.exe'),'-c','-p','-classpath',str(ROOT/'build/classes/java/main'),name]);assert a==b
version='0.7.0-preview.147-hummer-commands'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(base['version'].encode(),version.encode())
changed=[n for n in old if new[n]!=old[n]]
allowed={'pro/erez/interstice/vehicle/VehicleCommands.class','pro/erez/interstice/vehicle/HummerBlueprintItem.class','META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'}
assert set(changed)<=allowed and all(old[n]==new[n] for n in old if n not in allowed)
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):i=zipfile.ZipInfo(n,(2026,10,31,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
sha=hashlib.sha256(buf.getvalue()).hexdigest();jar=STAGE/('interstice-'+version+'-'+sha[:10]+'.jar');jar.write_bytes(buf.getvalue())
info=dict(jar=str(jar),sha256=sha,version=version,base_sha256=base['sha256'],base_jar=base['jar'],changed=changed,all_resources_registrations_and_network_byte_identical=True,server_only=True)
(STAGE/'core.json').write_text(json.dumps(info,indent=2)+'\n',encoding='utf8')
profile=ROOT/'.verification/hummer-native-r8';s=(profile/'javac.args').read_text(encoding='utf8').replace((profile/'check-classes').as_posix(),(STAGE/'classes').as_posix()).replace('tools/hummer/HummerCheck.java','tools/hummer/HummerCommandCheck.java');s='\n'.join(l for l in s.splitlines() if 'NativeChunkSettler.java' not in l)
assert '-d "'+(STAGE/'classes').as_posix()+'"' in s
(STAGE/'classes').mkdir(exist_ok=True);args=STAGE/'javac.args';args.write_text(s,encoding='utf8');subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
with zipfile.ZipFile(STAGE/'erez-hummer-command-check.jar','w') as z:
 for f in (STAGE/'classes').rglob('*.class'):z.write(f,f.relative_to(STAGE/'classes').as_posix())
 z.writestr('META-INF/neoforge.mods.toml','modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_hummer_command_check"\nversion="1"\ndisplayName="Owned H01 command check"\n')
print(json.dumps(info))
