from pathlib import Path
import sys,runpy
R=Path(__file__).resolve().parents[1];sys.path.insert(0,str(R/'tools'))
for n in ['verify_exterior_interior_r14','verify_exterior_fittings_r14','verify_cabin_r14','export_vehicle','render_wheel_arch_r14']:print('FINAL_R14_STAGE',n,flush=True);runpy.run_path(str(R/'tools'/f'{n}.py'),run_name='__main__')
