"""R14: close the bow profile, seat exterior fittings and finish bay liners."""
import math

def apply(model):
 P=model['parameters'];P['revision']=model['revision']='E01-R14';parts=model['parts'];by={p['name']:p for p in parts}
 def loft(name,rings,material='wheelwell',rules=None):
  n=len(rings[0]);v=[q for r in rings for q in r];f=[tuple(range(n-1,-1,-1)),tuple(range((len(rings)-1)*n,len(rings)*n))]+[(k*n+j,k*n+(j+1)%n,(k+1)*n+(j+1)%n,(k+1)*n+j) for k in range(len(rings)-1) for j in range(n)]
  p=by.get(name)
  if p is None:p=dict(name=name,id='pending',group='HULL');parts.append(p);by[name]=p
  for key in ['center','size','rotation','cutouts']:p.pop(key,None)
  p.update(shape='mesh',vertices=v,faces=f,material=material,bevel=.001)
  if rules:p['material_rules']=rules
  return p
 def sx(z):return 1.57-max(0,z-1.72)*(.17/.84)
 # A continuous sheet closes the triangular bow side, respecting the approach cut.
 for side in [-1,1]:
  rings=[]
  for y in [-4.175,-4.08,-3.95,-3.81,-3.62,-3.50]:
   low=1.04+(-y-3.95)*(.61/.25) if y<-3.95 else 1.04+(y+3.95)*(-.4/1.15)
   xb=1.15+(-y-3.95)*(.21/.25) if y<-3.95 else 1.15+(y+3.95)*(-.19/1.15)
   if y<=-3.62:top=1.61+(y+4.20)*(-.18/.58);xt=1.39+(y+4.20)*(.08/.58)
   else:top=1.43+(y+3.62)*(.07/.12);xt=1.47+(y+3.62)*(.01/.12)
   rings.append([(side*xb,y,low-.004),(side*xt,y,top+.006),(side*(xt-.045),y,top+.006),(side*(xb-.045),y,low+.04)])
  loft(f'bow lower side closure {side}',rings,rules=[dict(material='exterior_camo',axes=[[side,0,0]],min_dot=.35)])
  # Plain vertical main bay, without the former sharp horizontal ledge.
  outer=[(1.175,.865),(1.175,1.85),(1.215,1.91)];profile=outer+[(x-.025,z) for x,z in reversed(outer)]
  loft(f'wheel arch inner wall {side}',[[(side*x,y,z) for x,z in profile] for y in [-2.23,3.20]])
  p=by[f'interior liner {side}'];p['center'][0]=side*1.145;p['size'][0]=.04
  p=by[f'raised wheelwell {side}'];p['center'][0]=side*1.03;p['size'][0]=.25
  p=by[f'inner side floor underlap {side}'];p['center'][0]=side*1.09;p['size'][0]=.13
  # Keep the interior footwell liner, trim its exposed rectangular upper lip.
  p=by[f'front wheelwell liner {side}']
  rings=[]
  for j in range(0,len(p['vertices']),8):
   r=p['vertices'][j:j+8];y=r[0][1];lo=r[0][2];shelf=r[2][2];profile=[(.99,lo),(1.035,lo),(1.035,shelf),(1.065,shelf),(1.065,shelf+.045),(.99,shelf+.045)]
   rings.append([(side*x,y,z) for x,z in profile])
  loft(p['name'],rings)
  rings=[]
  for y in [-3.62,-3.50,-3.13,-2.23,-1.96]:
   floor=1.04+(y+3.95)*(-.4/1.15)+.06 if y<-3.13 else .865
   frac=max(0,min(1,(y+2.23)/.27));lowx=1.07+.105*frac;upperx=1.27-.055*frac
   outer=[(lowx,floor),(lowx,1.46),(1.175,1.52),(1.175,1.70),(upperx,1.91)];profile=outer+[(x-.035,z) for x,z in reversed(outer)]
   rings.append([(side*x,y,z) for x,z in profile])
  loft(f'fore bay outer liner {side}',rings)
 # The powerpack stays fully inside the new outer liner.
 p=by['sealed engine bay'];p['center'][0]=.59;p['size'][0]=.86
 p=by['engine partition liner'];p['center'][0]=.62;p['size'][0]=1.02
 # All exterior fasteners sit on the new side surface, including their rear faces.
 for p in parts:
  if p['name'].startswith('armor fastener '):
   side=-1 if p['center'][0]<0 else 1
   if p['center'][2]<1.95:p['center'][2]=2.00
   p['center'][0]=side*(sx(p['center'][2])+p['depth']/2-.002)
   p['rotation']=[0,-math.degrees(math.atan(.17/.84)),0]
 # Rebuild the whole grille, rather than leaving a shortened edge over old slats.
 angle=-math.degrees(math.atan(.17/.84))
 for p in [q for q in parts if q['name'].startswith('engine grille ')]:
  if 'louvre ' in p['name']:
   i=int(p['name'].split()[-1]);z=1.955+i*.064;p['size']=[.035,.89,.027];offset=.043
  elif p['name']=='engine grille backing':z=2.15;p['size']=[.040,.92,.44];offset=.010
  else:z=2.15;p['size']=[.060,.045,.46];offset=.025
  p['center'][2]=z;p['center'][0]=sx(z)+offset;p['rotation']=[0,angle,0]
 for label,z in [('lower',1.917),('upper',2.383)]:
  parts.append(dict(name=f'engine grille {label} crossbar',id='pending',group='HULL',material='olive',shape='box',center=[sx(z)+.025,-1.88,z],size=[.060,1.005,.035],rotation=[0,angle,0],bevel=.003))
 # Keep all three large screens inside the liner, with their real brackets.
 for i in range(3):
  for name in [f'driver monitor {i}',f'driver display {i}',f'driver monitor rear mounting plate {i}']:
   by[name]['center'][2]+=.04;by[name]['center'][0]+=.08
  for key in ['a','b']:by[f'driver monitor bracket {i}'][key][0]+=.08
  by[f'driver monitor bracket {i}']['b'][2]+=.04
 by['driver display support rail']['center'][0]+=.08
 for name in ['driver display rail foot','driver monitor cable trunk']:
  for key in ['a','b']:by[name][key][0]+=.08
 P['exterior_fit_revision']='R14 bow side sheets, supported grille/fasteners and plain continuous bay side; wheel envelope and full cabin gates required.'
