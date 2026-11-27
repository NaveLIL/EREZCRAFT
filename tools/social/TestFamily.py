from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';classes=S/'family-test-classes';classes.mkdir(exist_ok=True)
src=R/'integrations/social/src';cp=(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf8')
args=S/'family-test.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n'+ '\n'.join('"'+(src/p).as_posix()+'"' for p in ['main/java/pro/erez/social/FamilyRegistry.java','test/java/pro/erez/social/FamilyRegistryTest.java'])+'\n',encoding='utf8')
jdk=R/'.verification/toolchain/jdk-21.0.12.1+1/bin';subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
runargs=S/'family-test-run.args';runargs.write_text('-cp "'+classes.as_posix()+';'+cp+'"\npro.erez.social.FamilyRegistryTest\n',encoding='utf8')
out=subprocess.check_output([str(jdk/'java.exe'),'@'+str(runargs)],encoding='utf8')
proof=json.loads(out);assert proof['passed'];(S/'family-model-test.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(out)
