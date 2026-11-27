from pathlib import Path
import hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/shader-startup-r1';S.mkdir(exist_ok=True)
base=Path(json.loads((R/'.verification/ntm-r1/vehicle-core-candidate.json').read_text())['jar'])
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='ed040b8829bf22e868eb6f2d12d8412b55803dabe5599ef421e81dc8d5a2b8be'
cp=base.as_posix()+';'+(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()
empty=S/'no-sources';empty.mkdir(exist_ok=True)
classes=S/'classes';classes.mkdir(exist_ok=True)
test=S/'ShaderNullCheck.java'
test.write_text('''import pro.erez.interstice.client.V6ShaderBridge;
public class ShaderNullCheck {
 public static void main(String[] args)throws Exception {
  Object sentinel=new Object();
  if(args.length>0){
   try{V6ShaderBridge.programSet(null,null,sentinel);throw new AssertionError("Base must reproduce crash");}
   catch(NullPointerException expected){System.out.println("BASE_NULL_DIMENSION_CRASH_REPRODUCED");return;}
  }
  var field=V6ShaderBridge.class.getDeclaredField("adaptedPipeline");field.setAccessible(true);
  for(boolean active:new boolean[]{false,true}){
   field.setBoolean(null,active);
   if(V6ShaderBridge.programSet(null,null,sentinel)!=sentinel||field.getBoolean(null)!=active)throw new AssertionError("Probe changed result/state");
   if(V6ShaderBridge.programSet(null,null,null)!=null||field.getBoolean(null)!=active)throw new AssertionError("Null original changed state");
  }
  if(V6ShaderBridge.programSet(null,"minecraft:overworld",sentinel)!=sentinel||field.getBoolean(null))throw new AssertionError("Other dimension changed");
  System.out.println("NULL_DIMENSION_AND_PIPELINE_STATE_PASS");
 }
}''',encoding='utf-8')
jdk=R/'.verification/toolchain/jdk-21.0.12.1+1/bin'
args=S/'compile.args'
args.write_text('-proc:none\n-implicit:none\n-encoding UTF-8\n-sourcepath "'+empty.as_posix()+'"\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+test.as_posix()+'"\n')
subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
runargs=S/'run.args'
runargs.write_text('-cp "'+cp+';'+classes.as_posix()+'"\nShaderNullCheck\nbase\n')
subprocess.run([str(jdk/'java.exe'),'@'+str(runargs)],check=True)
args.write_text(args.read_text()+'"'+(R/'src/main/java/pro/erez/interstice/client/V6ShaderBridge.java').as_posix()+'"\n')
subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
runargs.write_text('-cp "'+classes.as_posix()+';'+cp+'"\nShaderNullCheck\n')
subprocess.run([str(jdk/'java.exe'),'@'+str(runargs)],check=True)
with zipfile.ZipFile(base) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);name='pro/erez/interstice/client/V6ShaderBridge.class';new[name]=(classes/name).read_bytes()
version='0.7.0-preview.157-shader-startup'
for n in ['META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF']:new[n]=old[n].replace(b'0.7.0-preview.156-vehicle-snapshots',version.encode())
changed=[n for n in new if new[n]!=old[n]];assert set(changed)=={name,'META-INF/neoforge.mods.toml'}
jar=S/f'interstice-{version}.jar'
with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(new.items()):z.writestr(n,b)
proof=dict(version=version,jar=str(jar),sha256=sha(jar.read_bytes()),base_sha256=sha(base.read_bytes()),changed=changed,preserved_entries=len(old)-len(changed),base_crash_reproduced=True,null_and_state_checks_passed=True,native_verified=False,published=False)
(S/'candidate.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
