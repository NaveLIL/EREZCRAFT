"""R13 wheel envelope and a continuous dark wheel-bay liner, metres."""
import math

def apply(model):
 P=model['parameters'];parts=model['parts'];by={p['name']:p for p in parts};old=P['wheel_x_m'];track=1.74
 P['revision']=model['revision']='E01-R13';P['wheel_x_m']=track;P['width_m']=3.94
 P['wheel_compression_limit_m']=.35
 P['wheel_arch_revision']='R13 physical 350 mm compression stop; unchanged tyre diameter and steering; 300 mm wider per side track, recessed lower liner and real crown clearance.'
 for g in model['groups']:
  if g['id'].startswith('WHEEL_'):g['pivot'][0]=math.copysign(track,g['pivot'][0])
 for p in parts:
  if p['group'].startswith('WHEEL_'):
   side=-1 if '_L' in p['group'] else 1
   for key in ['center','a','b']:
    if key in p:p[key]=list(p[key]);p[key][0]+=side*(track-old)
 for link in model['suspension_links']:
  if link['kind']=='arm':
   side=-1 if link['fixed'][0]<0 else 1;link['moving'][0]+=side*(track-old)
   for suffix in [' fore',' aft']:by[link['name']+suffix]['b'][0]+=side*(track-old)
 for p in parts:
  if p['name'].startswith('cabin panel fastener ') and p.get('center',[0,0,0])[2]<1.46:p['center'][2]=1.52
  if p['name'].startswith('engine grille ') and p['shape']=='box':
   z=p['center'][2];h=p['size'][2];low=z-h/2;high=z+h/2
   if low<1.89 and high>1.89:p['center'][2]=(high+1.89)/2;p['size'][2]=high-1.89
 def sx(z):return 1.57-max(0,z-1.72)*(.17/.84)
 def set_mesh(p,v,f):
  p.update(shape='mesh',vertices=v,faces=f)
  for k in ['center','size','rotation','cutouts']:p.pop(k,None)
 def loft(p,rings):
  n=len(rings[0]);v=[q for r in rings for q in r];f=[tuple(range(n-1,-1,-1)),tuple(range((len(rings)-1)*n,len(rings)*n))]
  f += [(k*n+j,k*n+(j+1)%n,(k+1)*n+(j+1)%n,(k+1)*n+j) for k in range(len(rings)-1) for j in range(n)]
  set_mesh(p,v,f)
 for side in [-1,1]:
  # The lower liner remains behind the seats; its exposed face is one finish.
  p=by[f'raised wheelwell {side}'];p['center'][0]=side*1.04;p['size'][0]=.27
  p['cutouts'].append(dict(center=[side*1.65,-2.50,1.15],size=[1.20,1.30,1.00]))
  p=by[f'V belly {side}'];p['vertices']=[(math.copysign(min(abs(x),1.06),x),y,z) for x,y,z in p['vertices']]
  p=by['sealed engine bay'];p['center'][0]=.62;p['size'][0]=1.02
  p=by[f'inner side floor underlap {side}'];p['center'][0]=side*1.10;p['size'][0]=.15
  p=by[f'interior liner {side}'];p['center'][2]=(2.44+1.46)/2;p['size'][2]=2.44-1.46
  p=by[f'wheel arch inner wall {side}'];outer=[(1.175,.865),(1.175,1.46),(1.215,1.52),(1.215,1.91)];inner=[(x-.025,z) for x,z in outer];profile=outer+list(reversed(inner));n=len(profile)
  v=[(side*x,y,z) for y in [-2.23,3.20] for x,z in profile];f=[tuple(range(n-1,-1,-1)),tuple(range(n,n*2))]+[(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)]
  set_mesh(p,v,f);p['material']='wheelwell';p['bevel']=.001
  for p in [q for q in parts if q['name'].startswith(f'sloped modular side {side} ')]:
   rings=[]
   for off in range(0,len(p['vertices']),6):
    r=p['vertices'][off:off+6];y=r[0][1];low=1.24+(r[0][2]-1.24)*(.64/.42);top=r[2][2];low=min(low,top-.035);mid=max(1.72,low+.01)
    rings.append([(side*sx(low),y,low),(side*sx(mid),y,mid),(side*abs(r[2][0]),y,top),(side*abs(r[3][0]),y,top),(side*1.215,y,mid),(side*1.215,y,low)])
   loft(p,rings)
  p=by[f'bow cheek {side}'];rings=[]
  for y,low,top,taper in [(-4.20,1.61,1.65,.18),(-3.62,1.43,1.925,.10),(-3.50,1.50,1.982,.090),(-3.30,1.75,2.076,.073),(-2.80,1.88,2.313,.030),(-2.45,1.88,2.48,0)]:
   rings.append([(side*(sx(low)-taper),y,low),(side*(sx(top)-taper),y,top),(side*(1.45-(top-1.72)*(.28/.84)-taper),y,top),(side*1.215,y,low)])
  loft(p,rings)
  p=by[f'front wheelwell liner {side}'];p['material']='wheelwell';p.pop('material_rules',None)
  rings=[]
  for j in range(0,len(p['vertices']),6):
   r=p['vertices'][j:j+6];y=r[0][1];lo=r[0][2];shelf=r[2][2];top=max(shelf+.065,1.91 if y>=-3.5 else shelf+.065)
   profile=[(.99,lo),(1.035,lo),(1.035,shelf),(1.270,shelf),(1.270,top),(1.245,top),(1.245,shelf+.045),(.99,shelf+.045)]
   rings.append([(side*x,y,z) for x,z in profile])
  loft(p,rings)
  # An L-shaped stern section replaces the diagonal volume through the rear tyre.
  p=by[f'projecting aft hull shoulder {side}'];rings=[]
  for off in range(0,len(p['vertices']),6):
   r=p['vertices'][off:off+6];y=r[2][1];end=off==len(p['vertices'])-6;low=1.70 if end else 1.88;top=2.60;mid=low+.02
   xin=min(1.18,abs(r[5][0]));zin=min(r[5][2],1.30) if y<3.1 else r[5][2]
   profile=[(sx(low),low),(sx(mid),mid),(abs(r[2][0]),top),(abs(r[3][0]),top),(xin,zin+(top-zin)*.75),(xin,zin),(1.215,zin),(1.215,low)]
   rings.append([(side*x,4.15-(2.60-z)*(.38/1.17) if end else y,z) for x,z in profile])
  loft(p,rings)
  # Underbody faces and the wheel-bay-facing aft edges have no camouflage.
  p['wheel_bay_rule']='all non-exterior sides retain wheelwell'
