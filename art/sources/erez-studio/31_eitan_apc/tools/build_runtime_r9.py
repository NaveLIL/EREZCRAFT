from pathlib import Path
import runpy,sys
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
sys.argv=['build_scene.py','--','--views','','--resolution','1200']
for name in ['build_design','build_scene','verify_model','verify_roof_fit','verify_hatch_seal','verify_exterior_r9','verify_footwell','verify_cockpit_r8','export_vehicle']:
    print('EITAN_R9_STAGE',name,flush=True);runpy.run_path(str(ROOT/'tools'/f'{name}.py'),run_name='__main__')
