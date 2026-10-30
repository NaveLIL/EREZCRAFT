from pathlib import Path
import subprocess,json,hashlib
ROOT=Path(__file__).resolve().parents[1];JDK=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin';OUT=ROOT/'.verification/eitan-r13/java-checks';OUT.mkdir(parents=True,exist_ok=True)
subprocess.run([str(JDK/'javac.exe'),'-d',str(OUT),str(ROOT/'src/main/java/pro/erez/interstice/vehicle/EitanDynamics.java'),str(ROOT/'tools/ReadEitanWheelEnvelope.java')],check=True,cwd=ROOT)
runtime=json.loads(subprocess.check_output([str(JDK/'java.exe'),'-Xmx64m','-cp',str(OUT),'ReadEitanWheelEnvelope'],cwd=ROOT))
jar=ROOT/'.verification/skat-20261029/apis/dev.ryanhcode.offroad.offroad-neoforge-1.21.1-1.3.2.jar'
bytecode=subprocess.check_output([str(JDK/'javap.exe'),'-c','-p','-classpath',str(jar),'dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity'],cwd=ROOT,text=True)
physics=bytecode.split('public void sable$physicsTick(')[1].split('private ')[0];client=bytecode.split('private double computeMaxExtension(float);')[1].split('public ')[0]
assert 'TerrainCastResult.maxExtension:()D' in physics and 'TerrainCastResult.maxExtension:D' in client
v=json.loads((ROOT/'src/main/resources/data/interstice/eitan/vehicle.json').read_text());assert v['revision'] in ['E01-R13','E01-R14'];assert abs(v['wheel_kinematics']['max_compression_m']-runtime['maximum_compression_m'])<1e-8
report=dict(passed=True,revision=v['revision'],geometry_sha256=v['geometry_sha256'],assembly_sha256=v['assembly_sha256'],runtime=runtime,offroad_sha256=hashlib.sha256(jar.read_bytes()).hexdigest(),physics_getter_site_present=True,client_field_site_present=True,native_accepted=False,scope='Executed pure Java compression/interpolation arithmetic, exported parameter identity and actual pinned Offroad bytecode call sites; does not apply mixins or run a physics solver.')
(ROOT/f"docs/verification/EITAN_{v['revision'].split('-')[-1]}_KINEMATICS.json").write_text(json.dumps(report,indent=2)+'\n');print('EITAN_R13_KINEMATICS_PASS',json.dumps(report))
