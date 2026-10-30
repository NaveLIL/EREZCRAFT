"""Cabin packaging pass: preserve exterior and runtime IDs, add real mounts and head/egress space."""
import math

def apply(model,box,beam,cyl,ring,solid):
 P=model['parameters'];parts=model['parts'];groups=model['groups'];by={p['name']:p for p in parts}
 for p in parts:
  for key in ['center','size','a','b']:
   if key in p:p[key]=list(p[key])
 P['revision']=model['revision']='E01-R11'
 # Retain the twelve stable seat IDs; final coordinates below package their
 # fixtures clear of the wheelwell and neutral-pitch helmet turn envelope.
 # Add actual supports and a captive pin/bearing hinge to each existing pan.
 for seat in model['seats']:
  if seat['role']!='troop':continue
  side=-1 if seat['position_m'][0]<0 else 1;sid=seat['id'];y=seat['position_m'][1]
  for p in parts:
   if not p['name'].startswith(sid+' '):continue
   if p['name'].endswith('seat pan'):p['center'][0]=side*.795;p['size'][0]=.40
   elif p['name'].endswith('olive pad'):p['center'][0]=side*.795;p['size'][0]=.34
   elif p['shape']=='seat_back':p['height']=.54;p['center'][2]=1.57
   elif ' harness ' in p['name']:p['a'][2]=1.82
  for z in [1.32,2.20]:beam(sid+f' wall standoff {z}','INTERIOR','steel',(side*1.140,y,z),(side*1.115,y,z),.035)
  cyl(sid+' hinge pin','INTERIOR','steel',(side*1.020,y,1.18),.018,.42,axis='Y',segments=12)
  for sign in [-1,1]:
   ring(sid+f' hinge bearing {sign}',sid,'steel',(side*1.020,y+sign*.15,1.18),.030,.007,.028,axis='Y',segments=12)
   beam(sid+f' hinge support {sign}','INTERIOR','steel',(side*1.115,y+sign*.195,1.18),(side*1.020,y+sign*.195,1.18),.030)
 # Narrow recessed service channels sit against the liner backing, outside the
 # turned head envelopes. The liner has an actual pocket, not two coplanar boxes.
 for side in [-1,1]:
  p=by[f'overhead service channel {side}'];p['center'][0]=side*1.153;p['size'][0]=.054;p['size'][2]=.16
  liner=by[f'interior liner {side}'];liner['bevel']=.001;liner['cutouts']=[dict(center=(side*1.15,.47,2.38),size=(.060,5.404,.164))]
  for p in parts:
   if p['name'].startswith(f'vent outlet {side} '):p['center'][0]=side*1.125;p['depth']=.012
   elif p['name'].startswith(f'channel plate {side} '):p['center'][0]=side*1.123
  p=by[f'overhead grab rail {side}'];p['a'][2]=p['b'][2]=2.48;p['a'][1]=.15
  for y in [.15,3.12]:beam(f'grab rail roof bracket {side} {y}','INTERIOR','steel',(side*.73,y,2.48),(side*.73,y,2.505),.024)
  # Integrated display/radio station occupies the gap between the crew and
  # first troop seat. Its case back contacts the radio enclosure front face.
  p=by[f'electronics rack {side}'];p['center']=[side*1.2175,-.59,2.03];p['size']=[.07,.34,.31]
  case=by[f'troop monitor {side}'];case['center']=[side*1.155,-.59,2.03]
  case['vertices']=[list(v) for v in case['vertices']];case['bevel']=.0005
  for i in [2,3,6,7]:case['vertices'][i][2]+=.030
  for i in range(8):case['vertices'][i][0]=math.copysign(.22,case['vertices'][i][0])
  display=by[f'troop display {side}'];display['center']=[side*1.1335,-.59,2.03]
  for j in range(4):
   p=by[f'radio ventilation {side} {j}'];p['center']=[side*1.2175,-.766,1.94+j*.055];p['size']=[.05,.012,.025]
  liner['cutouts'].append(dict(center=(side*1.17,-.59,2.045),size=(.140,.432,.292)))
  liner['cutouts'].append(dict(center=(side*1.205,-.59,2.03),size=(.050,.344,.314)))
  p=by[f'radio status {side}'];p['center']=[side*1.1245,-.59,2.180];p['size']=[.008,.022,.015]
 # Floor-mounted loose equipment belongs beside the powerpack partition,
 # leaving the centre access route free.
 for j,side in enumerate([-1,1]):
  x=.43+j*.22
  by[f'extinguisher {side}']['center']=[x,-1.19,1.13]
  by[f'extinguisher top {side}']['center']=[x,-1.19,1.38]
  box(f'extinguisher wall plate {side}','INTERIOR','steel',(x,-1.263,1.13),(.11,.024,.35),.003)
  for z in [1.00,1.27]:
   ring(f'extinguisher retaining band {side} {z}','INTERIOR','black',(x,-1.19,z),.071,.006,.025,segments=16)
   beam(f'extinguisher band mount {side} {z}','INTERIOR','steel',(x,-1.261,z),(x,-1.245,z),.035)
 by['equipment bag']['center']=[.88,-.98,1.075]
 box('equipment bag floor plinth','INTERIOR','black',(.88,-.98,.885),(.29,.27,.010),.002)
 # Contain the spring hardware below the cabin lining. The wheelwell is a
 # thin-wall inner liner and top, open toward the wheel; arms have their
 # full stroke outside the sealed cabin side.
 for side in [-1,1]:
  cover=by[f'raised wheelwell {side}'];cover['center'][1]=.13;cover['center'][2]=1.07;cover['size'][1]=6.42;cover['size'][2]=.44;cover['bevel']=.003
  cover['cutouts']=[dict(center=(side*1.10,.13,1.03),size=(.374,6.404,.504))]
  for a,y in enumerate(P['axles_y_m']):
   wheel=f'WHEEL_{"L" if side<0 else "R"}{a+1}';prefix=wheel+' coilover'
   parts[:]=[p for p in parts if not p['name'].startswith(prefix+' ')]
   for link in model['suspension_links']:
    if link['name']==prefix:link['fixed']=[side*1.14,y,1.275]
   beam(prefix+' body','HULL','olive_dark',(side*1.14,y,1.275),(side*1.14,y,.98),.075)
   beam(prefix+' rod','HULL','steel',(side*1.14,y,1.03),(side*1.14,y,.72),.028)
   for k in range(6):ring(prefix+' spring '+str(k),'HULL','steel',(side*1.14,y,.78+k*.08),.055,.009,.012,segments=12)
   cyl(wheel+' spring top pad','HULL','steel',(side*1.14,y,1.275),.065,.020,segments=12)
 # Wishbone roots sit in the sealed wheelwell rather than protruding
 # through the floor edge beside the engine partition.
 for link in model['suspension_links']:
  if link['kind']=='arm':
   side=-1 if link['fixed'][0]<0 else 1;link['fixed'][0]=side*1.0
   for suffix in [' fore',' aft']:by[link['name']+suffix]['a'][0]=side*1.0
 # The powerpack begins above the sealed wheelwell cover, not inside its spring.
 by['sealed engine bay']['center'][2]=1.7375;by['sealed engine bay']['size'][2]=.875
 # Seat height is adapted to the actual vanilla player model (0.9375 render
 # scale, helmet envelope). Lateral positions and all twelve seat IDs survive.
 for seat in model['seats']:
  drop=.13 if seat['role']=='driver' else .18 if seat['role']=='commander' else .12;seat['position_m'][2]-=drop;sid=seat['id']
  for p in parts:
   if not p['name'].startswith(sid+' '):continue
   for key in ['center','a','b']:
    if key in p:p[key]=list(p[key]);p[key][2]-=drop
   if p['name'].endswith('headrest'):p['center'][2]-=.10
   if p['name'].endswith('pedestal'):
    top=seat['position_m'][2]-.04;p['size'][2]=top-P['floor_z_m'];p['center'][2]=(top+P['floor_z_m'])/2
  g=next((g for g in groups if g['id']==sid),None)
  if g:g['pivot'][2]-=drop
 # Monitor stems meet a rear mounting plate and the actual support rail.
 for i in range(3):
  case=by[f'driver monitor {i}'];cx,cy,cz=case['center'];angle=math.radians(case['rotation'][2]);sn,co=math.sin(angle),math.cos(angle)
  bracket=by[f'driver monitor bracket {i}'];bracket.update(shape='beam',a=[cx,-2.68,1.78],b=[cx+sn*.04,cy-co*.04,cz-.10],width=.035);bracket.pop('center',None);bracket.pop('size',None);bracket.pop('vertices',None);bracket.pop('faces',None);bracket.pop('rotation',None);bracket.pop('bevel',None)
  box(f'driver monitor rear mounting plate {i}','INTERIOR','steel',(cx+sn*.0285,cy-co*.0285,cz-.10),(.075,.007,.11),.001,rot=case['rotation'])
 for side in [-1,1]:
  p=by[f'cabin panel seam {side} 2'];p['center'][2]=1.635;p['size'][2]=.51
  box(f'cabin panel seam upper {side}','INTERIOR','vent',(side*1.13,-.40,2.245),(.008,.010,.03),.001)
 by={p['name']:p for p in parts}
 # Final packaging coordinates. The pans hinge on the inboard face of the
 # sealed wheelwell; no rotating part sweeps through its top or side wall.
 for seat in model['seats']:
  if seat['role']!='troop':continue
  sid=seat['id'];side=-1 if seat['position_m'][0]<0 else 1;y=seat['position_m'][1];seat['position_m'][0]=side*.67
  g=next(g for g in groups if g['id']==sid);g['pivot'][0]=side*.84
  for p in parts:
   if not p['name'].startswith(sid+' '):continue
   if p['name'].endswith(('seat pan','olive pad')):
    p['center'][0]=side*.675
    if p['name'].endswith('seat pan'):p['cutouts']=[dict(center=(side*.86,y+sign*.195,1.06),size=(.090,.038,.060)) for sign in [-1,1]]
   elif p['shape']=='seat_back':p['center'][0]=side*.975;p['center'][2]=1.56;p['height']=.48
   elif p['name'].endswith('suspension rail'):p['a'][2]=1.28;p['b'][2]=2.13
   elif 'wall standoff 1.32' in p['name']:p['a'][2]=p['b'][2]=1.40
   elif ' hinge pin' in p['name'] or ' hinge bearing ' in p['name']:p['center'][0]=side*.865
   elif ' hinge support ' in p['name']:p['a']=[side*.901,p['a'][1],1.06];p['b']=[side*.865,p['b'][1],1.06]
   elif ' harness ' in p['name']:p['a'][0]=side*.95;p['b'][0]=side*.95;p['b'][2]=1.30
   elif p['name'].endswith('belt buckle'):p['center'][0]=side*.62
  # The rear pair remains clear of the ramp jamb when helmets turn.
  if y>2.7:
   seat['position_m'][1]-=.04;g['pivot'][1]-=.04
   for p in parts:
    if p['name'].startswith(sid+' '):
     for k in ['center','a','b']:
      if k in p:p[k]=list(p[k]);p[k][1]-=.04
   y-=.04
  for z in [1.40,1.75]:beam(sid+f' back support {z}','INTERIOR','steel',(side*1.115,y,z),(side*.994,y,z),.025)
 # Short service trunks terminate before the fore roof step and aft shoulder.
 for side in [-1,1]:
  duct=by[f'overhead service channel {side}'];duct['center'][1]=.60;duct['size'][1]=3.60;duct['bevel']=.008
  liner=by[f'interior liner {side}'];liner['cutouts'][0]['center']=(side*1.15,.60,2.38);liner['cutouts'][0]['size']=(.060,3.604,.164)
  for j in range(9):
   if j>6:
    parts[:]=[p for p in parts if p['name'] not in [f'vent outlet {side} {j}',f'channel plate {side} {j}']];continue
   by[f'vent outlet {side} {j}']['center'][1]=-.95+j*.50;by[f'channel plate {side} {j}']['center'][1]=-.95+j*.50
 # Bag sits on a secured wheelwell shelf, rather than through its inner wall.
 by['equipment bag']['center']=[.99,-.98,1.485];by['equipment bag floor plinth']['center']=[.99,-.98,1.295]
 # Console edge clears the front arch liner. Hidden seams behind the engine
 # cover are omitted instead of protruding from it.
 by['driver console']['size'][0]=.76
 parts[:]=[p for p in parts if not((p['name'].startswith('cabin panel seam 1 ') or p['name'].startswith('cabin panel fastener 1 ')) and p.get('center',[0,0,0])[1]<-1.30)]
 by['engine partition liner']['cutouts']=[dict(center=(1.065,-1.30,1.05),size=(.32,.07,.45))]
 for i in range(3):
  case=by[f'driver monitor {i}'];cx,cy,cz=case['center'];a=math.radians(case['rotation'][2]);sn,co=math.sin(a),math.cos(a)
  by[f'driver monitor bracket {i}']['b']=[cx+sn*.06,cy-co*.06,cz-.10]
  plate=next(p for p in parts if p['name']==f'driver monitor rear mounting plate {i}');plate['center']=[cx+sn*.041,cy-co*.041,cz-.10];plate['size']=[.075,.032,.11]
 P['driver_eye_m']=list(P['driver_eye_m']);P['driver_eye_m'][2]-=.13
 # Offset door hinge clears the 120 mm deep ramp frame throughout swing.
 next(g for g in groups if g['id']=='RAMP_DOOR')['pivot'][1]=3.43
 for p in list(parts):
  if p['name'].startswith('door hinge '):
   p['center'][1]=3.43
   beam(p['name']+' fixed strap','RAMP','steel',(-.39,3.375,p['center'][2]),(-.36,3.43,p['center'][2]),.028)
 # Periscope feet are mounted on solid roof ahead of each escape lid.
 for who,shift,base in [('driver',-.14,2.467),('commander',-.07,2.607)]:
  for p in parts:
   if p['name'].startswith(who+' periscope '):p['center'][1]+=shift
  for j in range(3):
   p=by[f'{who} periscope body {j}'];box(f'{who} periscope foot {j}','ROOF','olive_dark',(p['center'][0],p['center'][1],base),(.17,.11,.028),.003)
 by['troop hatch centre underlap']['size'][1]=1.18
 # Commander's camera display is secured to the driver's seat back below
 # the two helmet envelopes; the original unit hung between their heads.
 by['commander display bezel']['center']=[-.60,-1.777,1.47]
 by['commander display']['center']=[-.60,-1.7545,1.47]
 box('commander monitor seat bracket','INTERIOR','steel',(-.60,-1.812,1.47),(.28,.020,.16),.003)
 # Panel joints stop at the visible liner band, not through the upper duct.
 for p in parts:
  if p['name'].startswith('cabin panel seam ') and not(p['name'].endswith(' 2') or ' upper ' in p['name']):p['center']=list(p['center']);p['size']=list(p['size']);p['center'][2]=1.82;p['size'][2]=.88
  elif p['name'].startswith('cabin panel fastener ') and p['center'][2]>2:p['center'][2]=2.23
 # Visible fixtures are mounted to structural surfaces, not suspended in air.
 for p in parts:
  if p['name'].startswith('cabin panel fastener '):p['center'][0]=math.copysign(1.133,p['center'][0])
  if p['name'].startswith('floor grip strip '):p['center'][2]=.883
  if p['name'].startswith('grab rail roof bracket '):p['b']=list(p['b']);p['b'][2]=2.555
 by['driver heel rest']['center'][2]=.8925
 box('driver pedal base plate','INTERIOR','steel',(-.60,-2.93,.888),(.47,.12,.026),.003)
 beam('driver console arch support','INTERIOR','steel',(-.975,-2.67,1.46),(-1.10,-2.68,1.735),.035)
 beam('driver display rail foot','INTERIOR','steel',(-1.10,-2.68,1.735),(-1.10,-2.68,1.78),.035)
 beam('steering column console root','INTERIOR','steel',(-.60,-2.67,1.54),(-.60,-2.51,1.58),.035)
 box('driver side console pedestal','INTERIOR','equipment',(-.045,-2.22,1.03),(.16,.55,.30),.010)
 by['driver instruments mount']['size'][1]=.25
 beam('driver instruments rail stem','INTERIOR','steel',(-.12,-2.68,1.78),(-.12,-2.60,1.70),.028)
 by['driver monitor cable trunk']['a']=[-.08,-2.68,1.78];by['driver monitor cable trunk']['b']=[-.08,-2.52,1.36]
 beam('commander shelf seat root','INTERIOR','steel',(-.65,-1.81,1.30),(-.65,-1.45,1.30),.035)
 beam('commander shelf upright','INTERIOR','steel',(-.65,-1.45,1.30),(-.65,-1.45,1.47),.035)
 beam('operator shelf partition root','INTERIOR','steel',(.65,-1.28,1.455),(.65,-.68,1.455),.035)
 beam('operator shelf upright','INTERIOR','steel',(.65,-.68,1.455),(.65,-.68,1.47),.035)
 beam('operator monitor shelf stem','INTERIOR','steel',(.65,-.78,1.51),(.65,-.76,1.76),.025)
 P['troop_aisle_width_m']=.95
 P['cabin_revision']='R11 packaging: neutral-pitch helmet yaw clearance, supported equipment, narrow ducts, clear access aisle and mounted seat hinges.'
