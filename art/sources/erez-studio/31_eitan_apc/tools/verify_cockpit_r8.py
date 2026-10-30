"""R8: actual evaluated mesh rays from the declared seated eye to the screen surfaces."""
from pathlib import Path
import bpy,json,hashlib,sys,time
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1]
data=json.loads((ROOT/'source/eitan_E01.json').read_text())
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assembly/eitan_E01.blend'))
bpy.context.scene.frame_set(1);bpy.context.view_layer.update();graph=bpy.context.evaluated_depsgraph_get()
eye=Vector(data['parameters']['driver_eye_m']);objects=[]
for ob in bpy.data.objects:
    if ob.type!='MESH' or not ob.get('component'):continue
    ev=ob.evaluated_get(graph);objects.append((ob.name,ev,ev.matrix_world.inverted()))
rows=[];failures=[]
for index,name in enumerate(['driver display 0','driver display 1','driver display 2','driver instruments']):
    ob=bpy.data.objects[name];part=next(p for p in data['parts'] if p['name']==ob.name);w,d,h=part['size']
    for u in [-.9,-.45,0,.45,.9]:
        for v in [-.85,0,.85]:
            point=ob.matrix_world@Vector((w*u/2,d/2+.002,h*v/2));delta=point-eye;distance=delta.length;direction=delta.normalized();hits=[]
            for name,mesh,inv in objects:
                if name==ob.name:continue
                local_dir=inv.to_3x3()@direction;ok,at,normal,_=mesh.ray_cast(inv@eye,local_dir,distance=distance+.01)
                if ok:
                    world=mesh.matrix_world@at;travel=(world-eye).dot(direction)
                    if .005<travel<distance-.003:hits.append((travel,name))
            hits.sort();row=dict(screen=index,u=u,v=v,distance_m=distance,blocker=hits[0][1] if hits else None)
            rows.append(row)
            if hits:failures.append(row)
control_rows=[]
for name in ['engine','lights','parking']:
    ob=bpy.data.objects['driver control '+name];part=next(p for p in data['parts'] if p['name']==ob.name)
    point=ob.matrix_world@Vector((0,0,part['size'][2]/2+.003));delta=point-eye;distance=delta.length;direction=delta.normalized();hits=[]
    for other,mesh,inv in objects:
        if other==ob.name:continue
        ok,at,_,_=mesh.ray_cast(inv@eye,inv.to_3x3()@direction,distance=distance+.01)
        if ok:
            travel=(mesh.matrix_world@at-eye).dot(direction)
            if .005<travel<distance-.003:hits.append((travel,other))
    hits.sort();row=dict(control=name,blocker=hits[0][1] if hits else None);control_rows.append(row)
    if hits:failures.append(row)
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
report=dict(revision=data['revision'],passed=not failures,geometry_sha256=sha(ROOT/'source/eitan_E01.json'),assembly_sha256=sha(ROOT/'assembly/eitan_E01.blend'),script_sha256=sha(Path(__file__)),eye_m=list(eye),screen_rays=rows,control_rays=control_rows,blocked_rays=len(failures),scope='60 screen and 3 console visibility rays at closed-rest pose; native projection, motion and interaction checked separately')
report_path=ROOT/('reports/COCKPIT_R8_'+time.strftime('%Y%m%dT%H%M%S')+'.json');report_path.write_text(json.dumps(report,indent=2)+'\n')
(ROOT/'reports/COCKPIT_R8.json').write_text(json.dumps(report,indent=2)+'\n')
print('COCKPIT_R8_RAYS',json.dumps(dict(passed=report['passed'],blocked=len(failures),blockers=sorted(set(x['blocker'] for x in failures)))))
if failures:raise RuntimeError('Screen obscured: '+str(failures[:6]))
