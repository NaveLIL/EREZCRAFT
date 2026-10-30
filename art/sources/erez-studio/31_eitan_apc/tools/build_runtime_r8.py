from pathlib import Path
import runpy,sys
ROOT=Path(__file__).resolve().parents[1]
sys.argv=['build_scene.py','--','--views','driver,cutaway,hero','--resolution','1200']
for name in ['build_scene','verify_model','verify_roof_fit','verify_hatch_seal','verify_footwell','verify_cockpit_r8','export_vehicle']:
    print('EITAN_R8_STAGE',name,flush=True);runpy.run_path(str(ROOT/'tools'/f'{name}.py'),run_name='__main__')
