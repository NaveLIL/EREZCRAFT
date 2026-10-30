from pathlib import Path
import runpy,sys
ROOT=Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'tools'));sys.argv=['build_scene.py','--','--views','','--resolution','1200']
for n in ['build_design','build_scene']:runpy.run_path(str(ROOT/'tools'/f'{n}.py'),run_name='__main__')
