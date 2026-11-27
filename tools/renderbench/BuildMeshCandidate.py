from pathlib import Path
import hashlib,io,json,zipfile
from OptimizeMeshes import optimize,cross,sub,length
ROOT=Path(__file__).resolve().parents[2];STAGE=ROOT/'.verification/renderbench-r1';RES=ROOT/'src/main/resources'
sha=lambda b:hashlib.sha256(b).hexdigest()
base=json.loads((STAGE/'optimized-candidate.json').read_text());assert sha(Path(base['jar']).read_bytes())==base['sha256']
with zipfile.ZipFile(base['jar']) as z:old={n:z.read(n) for n in z.namelist()}
new=dict(old);models=[];totals=[]
def area(q):
 v=q['vertices'];return (length(cross(sub(v[1],v[0]),sub(v[2],v[0])))+length(cross(sub(v[2],v[0]),sub(v[3],v[0]))))/2
def bounds(qs):
 points=[v for q in qs for v in q['vertices']];return [[min(p[k] for p in points),max(p[k] for p in points)] for k in range(3)] if points else []
for vehicle in ('hummer','rd01'):
 data=json.loads(old[f'data/interstice/{vehicle}/vehicle.json']);before=after=0
 for b in data['bones']:
  for lit in (0,1):
   ns,path=b['model'].split(':');name=f'assets/{ns}/models/{path}_{lit}.json';model=json.loads(old[name]);qs=model['quads'];optimized=optimize(qs)
   assert bounds(qs)==bounds(optimized),name
   for material in {q['material'] for q in qs}:
    a=sum(area(q) for q in qs if q['material']==material);barea=sum(area(q) for q in optimized if q['material']==material)
    assert abs(a-barea)<max(1e-7,a*2e-6),(name,material,a,barea)
   assert [q for q in qs if q['material']=='glass']==[q for q in optimized if q['material']=='glass']
   vertices={tuple(p+u) for q in qs for p,u in zip(q['vertices'],q['uv'])}
   assert all(tuple(p+u) in vertices for q in optimized for p,u in zip(q['vertices'],q['uv']))
   model['quads']=optimized;raw=(json.dumps(model,separators=(',',':'))+'\n').encode()
   if len(optimized)==len(qs):raw=old[name]
   new[name]=raw
   source=RES/name;assert source.read_bytes() in (old[name],raw),'Unrelated source edit: '+name
   source.write_bytes(raw)
   models.append(dict(path=name,before=len(qs),after=len(optimized),bounds_unchanged=True,material_area_unchanged_within_tolerance=True,uv_vertices_from_original=True,glass_order_unchanged=True))
   if lit==0 and b['name']!='SOFT_TOP_INSTALLED':before+=len(qs);after+=len(optimized)
 totals.append(dict(vehicle=vehicle,animated_quads_before=before,animated_quads_after=after))
provenance=dict(algorithm='Coplanar convex surface joins; affine UV continuity; no new vertex positions; original glass order',source_sha256=base['sha256'],optimizer_sha256=sha((Path(__file__).parent/'OptimizeMeshes.py').read_bytes()),vehicles=totals,physics_and_animations_unchanged=True,authored_blender_assemblies_untouched=True)
name='assets/interstice/provenance/vehicle_render_optimization.json';new[name]=(json.dumps(provenance,indent=2)+'\n').encode();(RES/name).write_bytes(new[name])
version='0.7.0-preview.152-vehicle-mesh-batch'
for name in ('META-INF/neoforge.mods.toml','META-INF/MANIFEST.MF'):new[name]=old[name].replace(base['version'].encode(),version.encode())
changed=[n for n in old if new[n]!=old[n]]
assert all(n=='META-INF/neoforge.mods.toml' or n.startswith(('assets/interstice/models/block/hummer_vehicle/bone','assets/interstice/models/block/rd01_vehicle/bone')) for n in changed)
assert all(new[n]==v for n,v in old.items() if n.startswith(('data/','pro/','assets/interstice/textures/')))
buf=io.BytesIO()
with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as z:
 for name,raw in sorted(new.items()):i=zipfile.ZipInfo(name,(2026,11,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,raw)
digest=sha(buf.getvalue());jar=STAGE/f'interstice-{version}-{digest[:10]}.jar';jar.write_bytes(buf.getvalue())
info=dict(version=version,jar=str(jar),sha256=digest,base_sha256=base['sha256'],changed_existing=changed,added=[n for n in new if n not in old],preserved=sum(new[n]==v for n,v in old.items()),all_data_textures_physics_network_preserved=True,production_changed=False,geometry=provenance,models=models)
(STAGE/'mesh-candidate.json').write_text(json.dumps(info,indent=2)+'\n');print(json.dumps(dict(sha256=digest,jar=str(jar),changed=len(changed),totals=totals)))
