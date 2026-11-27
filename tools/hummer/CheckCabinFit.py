"""Background Blender fit checks for the exact game-only cabin modifications."""
from pathlib import Path
import json,math
import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

REPO=Path(__file__).resolve().parents[2]
export=REPO/'tools/hummer/ExportHummer.py'
# Execute only the isolated load and named cabin changes, without export writes.
exec(compile(export.read_text(encoding='utf8').split("CHANNELS=")[0],str(export),'exec'))
graph=bpy.context.evaluated_depsgraph_get()
def bvh(name):
    obj=bpy.data.objects[name].evaluated_get(graph);mesh=obj.to_mesh();mesh.calc_loop_triangles()
    result=BVHTree.FromPolygons([obj.matrix_world@v.co for v in mesh.vertices],[list(t.vertices) for t in mesh.loop_triangles],all_triangles=True)
    obj.to_mesh_clear();return result
def bounds(name):
    obj=bpy.data.objects[name].evaluated_get(graph)
    points=[obj.matrix_world@Vector(p) for p in obj.bound_box]
    return [[min(p[i] for p in points) for i in range(3)],[max(p[i] for p in points) for i in range(3)]]
plinth=bounds('game selector mounting plinth');tunnel=bvh('drivetrain tunnel');support=[]
for i,(x,y) in enumerate([(-.12,-.15),(.10,.04)]):
    hit,_,_,_=tunnel.ray_cast(Vector((x,y,2)),Vector((0,0,-1)),3)
    assert hit is not None,'Tunnel missing under selector'
    assert plinth[0][2]<hit.z<plinth[1][2],'Plinth must bridge into tunnel'
    gate=bounds('selector gate '+str(i));assert gate[0][2]<=plinth[1][2] and gate[1][2]>plinth[1][2]
    boot=bounds('game selector boot '+str(i));assert abs(boot[0][2]-gate[1][2])<.003
    support.append(dict(index=i,tunnel_top_z=hit.z,plinth_z=[plinth[0][2],plinth[1][2]],gate_z=[gate[0][2],gate[1][2]],boot_gap_m=boot[0][2]-gate[1][2]))
housing=bvh('centre switch console');glazing=[o for o in bpy.data.objects if 'windscreen' in o.name.lower() and o.type=='MESH' and o.get('material_id')=='glass']
assert glazing,'Windscreen geometry required'
assert all(not housing.overlap(bvh(o.name)) for o in glazing),'Switch housing intersects glass'
report=dict(passed=True,source_unchanged=sha(source)==before,source_sha256=before,units='metres',selectors=support,switch_bank_centre=list(bpy.data.objects['centre switch console'].matrix_world.translation),windshield_triangle_intersections=0,scope='Geometry fit only; native image and human reach acceptance are separate')
(REPO/'.verification/hummer-r1/cabin-fit.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8')
print('H01_CABIN_FIT',json.dumps(report))
