"""Owner-feedback revision. Geometry here stays separate from historical R9."""
import math

def apply(model,box,beam,cyl,ring,solid):
 P=model['parameters'];parts=model['parts'];groups=model['groups'];palette=model['palette'];by={p['name']:p for p in parts}
 for p in parts:
  for key in ['center','size','a','b']:
   if key in p:p[key]=list(p[key])
 P['revision']=model['revision']='E01-R10'
 P['wheel_x_m']=1.44;P['width_m']=3.34
 # The R9 hood and cheek cap shared one plane over a strip. Sink only the
 # hidden inner cap, retaining the exterior contour and actual hull overlap.
 for side in [-1,1]:
  p=by[f'bow cheek {side}']
  for i in [6,11]:p['vertices'][i]=list(p['vertices'][i]);p['vertices'][i][2]-=.012
 by['roof centre fore']['center'][2]+=.004
 next(g for g in groups if g['id']=='DRIVER_HATCH')['pivot'][2]+=.004
 for p in parts:
  if p['group']=='DRIVER_HATCH' and 'center' in p:p['center'][2]+=.004
 # A wheel is a closed tyre/bead with a single common centre and a supported rim.
 for side in [-1,1]:
  for a,y in enumerate(P['axles_y_m']):
   gid=f'WHEEL_{"L" if side<0 else "R"}{a+1}';cx=side*P['wheel_x_m'];r=P['wheel_radius_m']
   next(g for g in groups if g['id']==gid)['pivot']=[cx,y,r]
   for p in parts:
    if p['group']!=gid:continue
    if p['shape']=='tire':p.update(center=[cx,y,r],segments=32,profile_revision='closed_bead_r10')
    elif p['shape'] in ['cylinder','ring']:
     p['center'][0]+=side*.10;p['segments']=max(p['segments'],24 if 'rim' in p['name'] else 12)
     if p['name']==gid+' rim':p['radius']=.435
     elif p['name']==gid+' rim lip':p.update(radius=.442,thickness=.025)
 # Replace the static decorative bars and floating coils with explicit links.
 parts[:]=[p for p in parts if not any(w in p['name'] for w in [' wishbone',' damper',' coil '])]
 links=[]
 for side in [-1,1]:
  for a,y in enumerate(P['axles_y_m']):
   wheel=f'WHEEL_{"L" if side<0 else "R"}{a+1}'
   name=wheel+' link';links.append(dict(name=name,wheel=wheel,fixed=[side*.90,y,.95],moving=[side*1.24,y,.72],kind='arm'))
   for n,dz in [('fore',-.14),('aft',.14)]:
    aa=[side*.90,y+dz,.95];bb=[side*1.24,y+dz,.72]
    beam(name+' '+n,'HULL','wheelwell',aa,bb,.055)
   name=wheel+' coilover';aa=[side*1.14,y,1.42];bb=[side*1.14,y,.72]
   beam(name+' body','HULL','olive_dark',aa,[aa[0],y,1.02],.085)
   beam(name+' rod','HULL','steel',[aa[0],y,1.07],bb,.030)
   for k in range(8):ring(name+' spring '+str(k),'HULL','steel',(aa[0],y,.79+k*.074),.073,.012,.022,segments=12)
   links.append(dict(name=name,wheel=wheel,fixed=aa,moving=bb,kind='coilover'))
 model['suspension_links']=links
 # All surfaces seen from outside the wheel bays use one dark lining material.
 for p in parts:
  if p['name'].startswith(('raised wheelwell ','inner side floor underlap ','V belly ')):p['material']='wheelwell'
  if p['name'].startswith('front wheelwell liner '):
   side=int(p['name'].split()[-1]);p['material_rules']=[dict(material='wheelwell',axes=[[side,0,0]],min_dot=.55)]
 # Keep hand rails on solid roof strips outside all escape-lid swept widths.
 for side in [-1,1]:
  for p in parts:
   if p['name'].startswith('roof rack ') and p['shape']=='beam' and p['a'][0]*side>0:
    p['a'][0]=p['b'][0]=side*1.18
  # The service-channel blocks are radio electronics, not passenger optics.
  # Replace their anonymous five black plugs by a recognizable ventilated case.
 parts[:]=[p for p in parts if not p['name'].startswith('radio unit ')]
 for side in [-1,1]:
  for j in range(4):box(f'radio ventilation {side} {j}','INTERIOR','vent',(side*.965,-.40+j*.13,2.04),(.012,.065,.14),.002)
  box(f'radio status {side}','INTERIOR','control_amber',(side*.958,.00,2.08),(.008,.022,.025),.001)
  # Passenger screen is a shared camera feed: no extra scene render per seat.
  angle=side*90
  box(f'troop monitor {side}','INTERIOR','black',(side*1.055,.30,2.11),(.47,.055,.27),.008,rot=(0,0,angle))
  box(f'troop display {side}','INTERIOR','screen',(side*1.020,.30,2.11),(.425,.002,.225),.0004,rot=(0,0,angle))
 # All passenger video faces sit behind a real bezel rim.
 for display in [p for p in parts if p['name'].startswith('troop display ')]:
  side=int(display['name'].split()[-1]);case=next(p for p in parts if p['name']==f'troop monitor {side}')
  w,d,h=case['size'];front=d/2;inside=front-.012
  outer=[(-w/2,-h/2),(w/2,-h/2),(w/2,h/2),(-w/2,h/2)]
  iw=display['size'][0]+.002;ih=display['size'][2]+.002;inner=[(-iw/2,-ih/2),(iw/2,-ih/2),(iw/2,ih/2),(-iw/2,ih/2)]
  vv=[(x,y,z) for ring_,y in [(outer,front),(outer,-d/2),(inner,front),(inner,inside)] for x,z in ring_];ff=[(7,6,5,4),(12,13,14,15)]
  for i in range(4):
   j=(i+1)%4;ff.extend([(i,j,4+j,4+i),(i,8+i,8+j,j),(8+i,12+i,12+j,8+j)])
  case.update(shape='mesh',vertices=vv,faces=ff,bevel=.003);case.pop('size')
  display['center']=list(display['center']);display['center'][0]=case['center'][0]-side*(front-.006)
 # Fixed periscopes must sit on their bases rather than float above the roof.
 for p in parts:
  if p['name'].startswith(('driver periscope','commander periscope')):p['center'][2]-=.048
 # Relocate lights to solid ceiling, never across an aperture.
 for name in ['driver ceiling lamp','driver ceiling lamp housing']:
  p=by[name];p['center'][0]=.10;p['center'][2]=2.353 if name.endswith('lamp') else 2.371
 by['interior ceiling lamp 1.1']['center'][1]=.42
 # Monochrome inside, with visible panel joins and fasteners instead of huge
 # unbroken featureless slabs. The outer camouflage remains unchanged.
 for side in [-1,1]:
  for j in range(7):
   y=-1.90+j*.75
   box(f'cabin panel seam {side} {j}','INTERIOR','vent',(side*1.130,y,1.88),(.008,.010,1.02),.001)
   for z in [1.43,2.30]:cyl(f'cabin panel fastener {side} {j} {z}','INTERIOR','steel',(side*1.120,y+.035,z),.013,.012,axis='X',segments=8)
 # Door pritvor overlaps the opening behind the moving leaf; not a coplanar
 # false surface. It remains attached to RAMP so the large ramp can open.
 for side in [-1,1]:box(f'ramp door rebate {side}','RAMP','olive_dark',(side*.348,3.300,1.70),(.075,.026,1.27),.003)
 box('ramp door lower rebate','RAMP','olive_dark',(0,3.300,1.080),(.77,.026,.065),.003)
 # Compact actuator pair occupies the aft recess, behind the last seat shells.
 for act in model['actuators']:
  side=-1 if act['fixed_m'][0]<0 else 1
  act.update(fixed_m=[side*.75,3.10,1.75],moving_closed_m=[side*.65,3.27,1.13],tube_length_m=.60,rod_start_m=.42,rod_length_m=.60,minimum_overlap_m=.08,certainty='Game linkage, not a real hydraulic specification; rest and swept clearances verified separately.')
  cyl(f'actuator upper pin {side}','HULL','steel',(side*.75,3.10,1.75),.035,.12,axis='X',segments=12)
  cyl(f'actuator lower pin {side}','RAMP','steel',(side*.65,3.27,1.13),.030,.06,axis='X',segments=12)
 # Large protected rear floodlight, controlled only by the ramp-open channel.
 palette['ramp_lamp']='#F0EAD4'
 box('ramp floodlight case','HULL','black',(0,3.35,2.71),(.72,.17,.22),.012)
 box('ramp floodlight lens','HULL','ramp_lamp',(0,3.445,2.69),(.62,.025,.15),.004,rot=(18,0,0))
 for side in [-1,1]:beam(f'ramp floodlight mount {side}','HULL','steel',(side*.26,3.22,2.57),(side*.26,3.35,2.71),.035)
 P['feedback_revision']='Owner inspection 30 October: tyre beads, linked suspension, apertures, camera feeds, door rebate and ramp floodlight.'
