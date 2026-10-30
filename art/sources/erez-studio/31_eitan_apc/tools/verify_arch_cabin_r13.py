from pathlib import Path
import sys,runpy
ROOT=Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'tools'))
for n in ['probe_wheel_arch_r13','verify_wheel_envelope_r13','audit_cabin','audit_mounts_r11','probe_cabin_r11','verify_model','verify_roof_fit','verify_hatch_seal','verify_exterior_r9','verify_footwell','verify_cockpit_r8','verify_feedback_r10','probe_seated_body_r12','verify_rear_r12','verify_shell_r12','verify_cabin_r13']:
 print('R13_STAGE',n,flush=True);runpy.run_path(str(ROOT/'tools'/f'{n}.py'),run_name='__main__')
