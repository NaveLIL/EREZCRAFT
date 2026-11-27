from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';classes=S/'atomic-test-classes';classes.mkdir(exist_ok=True)
src=R/'integrations/social/src/test/java/pro/erez/social/AtomicBankTest.java';jdk=R/'.verification/toolchain/jdk-21.0.12.1+1/bin'
cp=(R/'.verification/create-expansion-r1/compile-classpath.txt').read_text(encoding='utf8').strip()+';'+(S/'runtime-classes').as_posix()+';'+';'.join(p.as_posix() for p in (S/'downloads').glob('*.jar'))
args=S/'atomic-test.args';args.write_text('-proc:none\n-encoding UTF-8\n-cp "'+cp+'"\n-d "'+classes.as_posix()+'"\n"'+src.as_posix()+'"\n',encoding='utf8')
subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
args=S/'atomic-test-run.args';args.write_text('-Xmx256m\n-cp "'+classes.as_posix()+';'+cp+'"\npro.erez.social.AtomicBankTest\n"'+(S/'atomic-file-fixture').as_posix()+'"\n',encoding='utf8')
out=subprocess.check_output([str(jdk/'java.exe'),'@'+str(args)],cwd=S,encoding='utf8',stderr=subprocess.STDOUT)
(S/'atomic-test.log').write_text(out,encoding='utf8');proof=json.loads(out.splitlines()[-1]);assert proof['passed'];(S/'atomic-test.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(json.dumps(proof))
