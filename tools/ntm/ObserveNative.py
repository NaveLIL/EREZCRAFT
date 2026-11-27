"""Attach read-only diagnostics after checking the owned native runner parent."""
from pathlib import Path
import argparse,hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1';p=argparse.ArgumentParser();p.add_argument('pid',type=int);a=p.parse_args()
def process(pid):
    raw=subprocess.check_output(['powershell.exe','-NoProfile','-Command',f'Get-CimInstance Win32_Process -Filter "ProcessId={pid}" | Select-Object Name,ParentProcessId,CommandLine | ConvertTo-Json -Compress'],text=True)
    return json.loads(raw)
child=process(a.pid);parent=process(child['ParentProcessId']);assert child['Name'] in ['java.exe','javaw.exe'] and parent['Name']=='ntm-native-check.exe' and '/.verification/ntm-native-' in parent['CommandLine'].replace('\\','/')
classes=S/'observe-classes';classes.mkdir(exist_ok=True);bin=R/'.verification/toolchain/jdk-21.0.12.1+1/bin'
source=(R/'tools/ntm/NativeObserveAgent.java').read_text();name='NativeObserve_'+hashlib.sha256(source.encode()).hexdigest()[:12];generated=classes/(name+'.java');generated.write_text(source.replace('public final class NativeObserveAgent','public final class '+name))
subprocess.run([str(bin/'javac.exe'),'-d',str(classes),str(generated),str(R/'tools/ntm/AttachOwnedAgent.java')],check=True)
jar=S/(name+'.jar')
with zipfile.ZipFile(jar,'w') as z:
    z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\nAgent-Class: '+name+'\n\n')
    z.write(classes/(name+'.class'),name+'.class')
subprocess.run([str(bin/'java.exe'),'-Xmx128m','--add-modules','jdk.attach','-cp',str(classes),'AttachOwnedAgent',str(a.pid),str(jar)],check=True)
