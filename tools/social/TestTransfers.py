from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];S=R/'.verification/social-economy-r1';classes=S/'transfer-test-classes';classes.mkdir(exist_ok=True)
src=R/'integrations/social/src';jdk=R/'.verification/toolchain/jdk-21.0.12.1+1/bin'
args=S/'transfer-test.args';args.write_text('-proc:none\n-encoding UTF-8\n-d "'+classes.as_posix()+'"\n'+'\n'.join('"'+(src/p).as_posix()+'"' for p in ['main/java/pro/erez/social/TransferJournal.java','main/java/pro/erez/social/ShekelTransfers.java','test/java/pro/erez/social/ShekelTransfersTest.java'])+'\n',encoding='utf8')
subprocess.run([str(jdk/'javac.exe'),'@'+str(args)],check=True)
out=subprocess.check_output([str(jdk/'java.exe'),'-cp',str(classes),'pro.erez.social.ShekelTransfersTest'],encoding='utf8')
proof=json.loads(out);assert proof['passed'];(S/'transfer-model-test.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8');print(out)
