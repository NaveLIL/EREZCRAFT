from pathlib import Path
import runpy,sys
ROOT=Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'tools'));sys.argv=['build_scene.py','--','--views','','--resolution','1200']
for name in ['build_design','build_scene','audit_cabin','audit_mounts_r11','probe_cabin_r11','verify_model','verify_roof_fit','verify_hatch_seal','verify_exterior_r9','verify_footwell','verify_cockpit_r8','verify_feedback_r10','probe_seated_body_r12','verify_rear_r12','verify_shell_r12','verify_seating_r12']:
 print('EITAN_R12_STAGE',name,flush=True);runpy.run_path(str(ROOT/'tools'/f'{name}.py'),run_name='__main__')
print('EITAN_R12_GEOMETRY_SUITE_COMPLETE',flush=True)
