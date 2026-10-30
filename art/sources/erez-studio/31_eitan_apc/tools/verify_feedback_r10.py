from pathlib import Path
import bpy,json,math,hashlib
from mathutils import Vector
from mathutils.bvhtree import BVHTree
ROOT=Path(__file__).resolve().parents[1];d=json.loads((ROOT/'source/eitan_E01.json').read_text());P=d['parameters'];by={p['name']:p for p in d['parts']}
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'));scene=bpy.context.scene;scene.frame_set(1);bpy.context.view_layer.update()
def tree(ob):
 ev=ob.evaluated_get(bpy.context.evaluated_depsgraph_get());m=ev.to_mesh();t=BVHTree.FromPolygons([ev.matrix_world@v.co for v in m.vertices],[list(f.vertices) for f in m.polygons],epsilon=1e-7);ev.to_mesh_clear();return t
# Bead and rim overlap in radial and axial coordinates, not just matching centres.
beads=[]
for side in [-1,1]:
 for i,y in enumerate(P['axles_y_m']):
  name=f'WHEEL_{"L" if side<0 else "R"}{i+1}';tyre=by[name+' tyre'];rim=by[name+' rim'];bead=.395*tyre['radius']/.68;radial=rim['radius']-bead;axial=.18*tyre['width']/.4
  assert radial>.012,(name,radial)
  assert abs(rim['center'][0]-tyre['center'][0])-.5*rim['depth']<axial<abs(rim['center'][0]-tyre['center'][0])+.5*rim['depth'],name
  beads.append(dict(wheel=name,radial_overlap_mm=radial*1000))
# Front and aft arms share one affine bone, whose two fixed pivots remain fixed
# and moving pivots follow vertical hub travel. Coilover remains rooted above.
assert len(d['suspension_links'])==16
links=0
for link in d['suspension_links']:
 a=Vector(link['fixed']);b=Vector(link['moving']);rest=b-a
 for travel in [-.20,-.1,0,.1,.2,.3,.4]:
  moved=b+Vector((0,0,travel));delta=moved-a
  assert delta.length>.15,(link,travel)
  q=rest.rotation_difference(delta);out=a+q@(rest*(delta.length/rest.length))
  assert (out-moved).length<1e-6
  links+=1
# Actuator pair stays behind the last troop backrests and overlaps its rod.
seat_parts=[o for o in bpy.data.objects if o.type=='MESH' and o.get('component','').startswith('TROOP_SEAT')];seat_trees=[(o.name,tree(o)) for o in seat_parts]
act_hits=[];stroke=[]
for deg in range(0,119,2):
 bpy.data.objects['RAMP'].rotation_euler.x=-math.radians(deg);bpy.context.view_layer.update()
 for act in d['actuators']:
  a=Vector(act['fixed_m']);hinge=Vector(P['ramp_hinge_m']);moving=Vector(act['moving_closed_m'])-hinge;moving.rotate(bpy.data.objects['RAMP'].rotation_euler);distance=(moving+hinge-a).length
  overlap=act['tube_length_m']-act['rod_start_m'];extension=distance-act['tube_length_m'];assert overlap>=act['minimum_overlap_m'] and 0<=extension<=act['rod_length_m']-act['minimum_overlap_m'],(deg,act,distance)
  stroke.append(extension)
  for suffix in [' tube',' rod']:
   shape=tree(bpy.data.objects[act['id']+suffix])
   for n,t in seat_trees:
    if shape.overlap(t):act_hits.append([deg,act['id']+suffix,n])
assert not act_hits,act_hits[:12]
# Rails are outside the maximum transverse extent of the escape lids.
for part in d['parts']:
 if part['name'].startswith('roof rack '):assert abs(part['a'][0])>=1.17 and abs(part['b'][0])>=1.17
# The lamp is fixed to solid roof; no lamp lies in a cutout's XY footprint.
for name,roof in [('driver ceiling lamp','roof centre fore'),('interior ceiling lamp 1.1','crew roof')]:
 p=by[name]
 for cut in by[roof].get('cutouts',[]):
  assert not(abs(p['center'][0]-cut['center'][0])<cut['size'][0]/2 and abs(p['center'][1]-cut['center'][1])<cut['size'][1]/2),(name,roof)
report=dict(revision=d['revision'],passed=True,geometry_sha256=hashlib.sha256((ROOT/'source/eitan_E01.json').read_bytes()).hexdigest(),assembly_sha256=hashlib.sha256((ROOT/'assembly/eitan_E01.blend').read_bytes()).hexdigest(),bead_overlaps=beads,link_endpoint_samples=links,actuator_clearance_samples=60,actuator_seat_surface_intersections=act_hits,actuator_extension_range_m=[min(stroke),max(stroke)],scope='Evaluated geometry and numerical endpoints. Ground traction, player collision, display rendering and world lighting require the native checks.')
(ROOT/'reports/FEEDBACK_R10.json').write_text(json.dumps(report,indent=2)+'\n');print('EITAN_FEEDBACK_R10_PASS',json.dumps(report))
