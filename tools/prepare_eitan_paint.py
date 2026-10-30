from pathlib import Path
import argparse,json,os,subprocess
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('--project',type=Path);a=p.parse_args()
local=Path('D:/repos/Blender/creations/31_eitan_apc');project=a.project or (local if local.is_dir() else ROOT/'art/sources/erez-studio/31_eitan_apc')
d=json.loads((project/'source/eitan_E01.json').read_text())
assert d['revision']=='E01-R9' and 'exterior_camo' in d['palette']
java=Path(os.environ['JAVA_HOME'])/'bin/java.exe' if os.environ.get('JAVA_HOME') else ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/java.exe'
subprocess.run([str(java),str(ROOT/'tools/GenerateEitanPaint.java'),str(project),str(project/'materials/exterior_camo_original.png'),*[n+':'+v.removeprefix('#') for n,v in d['palette'].items()]],cwd=ROOT,check=True)
