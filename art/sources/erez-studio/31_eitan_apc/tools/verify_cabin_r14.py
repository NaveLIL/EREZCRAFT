"""Aggregate offline cabin evidence for exactly the current source/assembly bytes."""
from pathlib import Path
import json,hashlib
ROOT=Path(__file__).resolve().parents[1]
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
load=lambda n:json.loads((ROOT/'reports'/n).read_text())
g=sha(ROOT/'source/eitan_E01.json');a=sha(ROOT/'assembly/eitan_E01.blend');model=json.loads((ROOT/'source/eitan_E01.json').read_text());assert model['revision']=='E01-R14'
required=['EXTERIOR_INTERIOR_R14.json','EXTERIOR_FITTINGS_R14.json','BOW_PROFILE_R14.json','WHEEL_ENVELOPE_R14.json','WHEEL_ARCH_R14_DIAGNOSTIC.json','CABIN_SHELL_R14.json','REAR_WALL_R14.json','MODEL_CHECK.json','ROOF_FIT.json','HATCH_SEAL.json','EXTERIOR_R9.json','FOOTWELL.json','COCKPIT_R8.json','FEEDBACK_R10.json'];reports={n:load(n) for n in required}
for n,r in reports.items():
 assert r['passed'],n
 assert r['geometry_sha256']==g and r['assembly_sha256']==a,('Stale evidence',n)
probes=load('CABIN_PROBES_R14.json');mounts=load('CABIN_MOUNTS_R14.json')
for n,r in [('probes',probes),('mounts',mounts)]:assert r['geometry_sha256']==g and r['assembly_sha256']==a,n
for key in ['head_hits','motion_hits','aisle_hits','suspension_hits']:assert not probes[key],(key,probes[key][:12])
assert not mounts['floating_components'],mounts['floating_components']
assert probes['head_samples']==84 and probes['motion_samples']==330 and probes['suspension_samples']==112 and probes['aisle_samples']==13
assert len(model['seats'])==12 and len(model['suspension_links'])==16
body=load('SEATED_BODY_R14.json');assert body['geometry_sha256']==g
soft=lambda r:r['obstacle'].startswith(r['seat']+' ') and r['obstacle'].endswith(('olive pad','cushion','back pad'))
hard=[r for r in body['contacts'] if not soft(r)]
assert not hard,hard[:10]
assert not body['passenger_contacts'],body['passenger_contacts']
heights=[];by={p['name']:p for p in model['parts']}
for seat in model['seats']:
 pad=by[seat['id']+(' olive pad' if seat['role']=='troop' else ' cushion')]
 top=pad['center'][2]+pad['size'][2]/2;h=top-model['parameters']['floor_z_m'];assert .38<=h<=.46,(seat['id'],h)
 heights.append(dict(seat=seat['id'],cushion_above_floor_m=h))
report=dict(revision=model['revision'],passed=True,scope='Offline evaluated geometry only; no Minecraft process was started for R14.',native_accepted=False,geometry_sha256=g,assembly_sha256=a,
 dimensions_m_xyz=reports['MODEL_CHECK.json']['dimensions_m_xyz'],evaluated_triangles=reports['MODEL_CHECK.json']['evaluated_triangles'],
 cushion_heights=heights,neutral_body_hard_contacts=hard,neutral_passenger_contacts=body['passenger_contacts'],checks=dict(wheel_envelope_angular_nodes=reports['WHEEL_ENVELOPE_R14.json']['angular_nodes'],wheel_envelope_intersections=len(reports['WHEEL_ENVELOPE_R14.json']['intersections']),lining_materials=reports['WHEEL_ARCH_R14_DIAGNOSTIC.json']['lining']['first_hit_materials'],rear_joint_rays=reports['REAR_WALL_R14.json']['closed_joint_rays'],rear_joint_misses=reports['REAR_WALL_R14.json']['miss_count'],whole_cabin_rays=reports['CABIN_SHELL_R14.json']['visibility_rays'],whole_cabin_misses=reports['CABIN_SHELL_R14.json']['miss_count'],helmet_neutral_pitch_yaw_poses=84,helmet_intersections=0,moving_channel_poses=330,moving_unrelated_surface_intersections=0,suspension_link_travel_poses=112,suspension_cabin_intersections=0,crouching_aisle_volumes=13,aisle_intersections=0,unmounted_surface_components=0,closed_roof_rays=reports['HATCH_SEAL.json']['closed_roof_visibility_rays'],shell_visibility_rays=reports['EXTERIOR_R9.json']['closed_shell_visibility_rays'],driver_screen_visibility_rays=len(reports['COCKPIT_R8.json']['screen_rays']),driver_control_visibility_rays=len(reports['COCKPIT_R8.json']['control_rays'])),
 evidence_sha256={n:sha(ROOT/'reports'/n) for n in required+['CABIN_PROBES_R14.json','CABIN_MOUNTS_R14.json','CABIN_AUDIT_R14.json','SEATED_BODY_R14.json']},
 limitations=['Cabin tests are finite samples. The separate wheel test conservatively encloses continuous spin, stated vertical travel and yaw intervals; it is not native physics acceptance.','Neutral body samples cover the declared compact torso and one-piece Minecraft legs; they do not simulate human knee joints or prove that feet rest on the floor.','Helmet test uses neutral pitch and a conventional vanilla 1 px helmet; other armour, pitch and full passenger limb poses need native inspection.','Cabin aisle volume is 0.60 m wide and 1.50 m tall: crouch, not standing clearance.','An 8 mm surface proximity graph checks visible mounting continuity, not attachment strength.','Raw static contacts include fasteners, upholstery, overlap seals and bracket joints; their report is retained, not reported as zero.','No R14 client/server gameplay, cold reload, shader toggle or performance acceptance.'])
(ROOT/'reports/CABIN_R14.json').write_text(json.dumps(report,indent=2)+'\n');print('EITAN_CABIN_R14_OFFLINE_PASS',json.dumps(report))
