"""Stream an owned JFR through the bounded-memory Java consumer."""
from pathlib import Path
import argparse,json,subprocess
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--run',default='runtime2');p.add_argument('--recording',type=Path);p.add_argument('--frame-peak',action='store_true');a=p.parse_args();assert a.run.isalnum()
bin=ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin'
cp=(ROOT/'.verification/create-expansion-r1/compile-classpath.txt').read_text().strip()
gson=next(x for x in cp.split(';') if Path(x).name.startswith('gson-'))
classes=OUT/'jfr-classes';classes.mkdir(exist_ok=True)
subprocess.run([str(bin/'javac.exe'),'-proc:none','-cp',gson,'-d',str(classes),str(ROOT/'tools/ntm/JfrSummary.java')],check=True)
report=OUT/(a.run+'-profile.json')
subprocess.run([str(bin/'java.exe'),'-Xmx512m','-cp',str(classes)+';'+gson,'JfrSummary',str(a.recording or OUT/(a.run+'-blasts.jfr')),str(report)]+(['framepeak'] if a.frame_peak else []),check=True)
d=json.loads(report.read_text());print(json.dumps({k:d[k] for k in ['recording_sha256','events','execution_samples','allocation_stalls','allocation_stall_thread_seconds']}))
