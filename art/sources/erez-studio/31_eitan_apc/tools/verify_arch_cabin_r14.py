from pathlib import Path
import sys,runpy
ROOT=Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'tools'))
for n in ['verify_bow_profile_r14','probe_wheel_arch_r14','verify_wheel_envelope_r14','audit_cabin','audit_mounts_r11','probe_cabin_r11','verify_model','verify_roof_fit','verify_hatch_seal','verify_exterior_r9','verify_footwell','verify_cockpit_r8','verify_feedback_r10','probe_seated_body_r12','verify_rear_r12','verify_shell_r12','verify_exterior_interior_r14','verify_exterior_fittings_r14','verify_cabin_r14']:
 print('R14_STAGE',n,flush=True);runpy.run_path(str(ROOT/'tools'/f'{n}.py'),run_name='__main__')
