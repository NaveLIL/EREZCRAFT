"""R12: normal cushion height with an explicit compact Minecraft seated pose."""
def apply(model):
 P=model['parameters'];parts=model['parts'];by={p['name']:p for p in parts}
 for p in parts:
  for k in ['center','size','a','b']:
   if k in p:p[k]=list(p[k])
 model['revision']=P['revision']='E01-R12'
 for seat in model['seats']:
  target=1.29 if seat['role']=='troop' else 1.22 if seat['role'] in ['driver','commander'] else 1.27;delta=target-seat['position_m'][2];seat['position_m'][2]=target;sid=seat['id']
  if seat['role']=='troop':
   seat['position_m'][0]=-.71 if seat['position_m'][0]<0 else .71
   next(g for g in model['groups'] if g['id']==sid)['pivot'][2]+=delta
   for p in parts:
    if not p['name'].startswith(sid+' '):continue
    if p['group']==sid or any(k in p['name'] for k in [' hinge pin',' hinge support ']):
     for k in ['center','a','b']:
      if k in p:p[k]=list(p[k]);p[k][2]+=delta
     for cut in p.get('cutouts',[]):cut['center']=list(cut['center']);cut['center'][2]+=delta
   buckle=by[sid+' belt buckle'];buckle['center'][1]=seat['position_m'][1]+.28
   x=buckle['center'][0];y=seat['position_m'][1]
   parts.append(dict(name=sid+' buckle tab',group=sid,material='strap',shape='beam',a=[x,y+.245,target-.02],b=list(buckle['center']),width=.016))
   back=by[sid+' perforated back'];back['center'][2]=1.535;back['height']=.43
  else:
   by[sid+' cushion']['center'][2]=target
   pedestal=by[sid+' pedestal'];top=target-.04;pedestal['center'][2]=(top+P['floor_z_m'])/2;pedestal['size'][2]=top-P['floor_z_m']
   back=by[sid+' back'];back['center'][2]=1.485;back['size'][2]=.51
   pad=by[sid+' back pad'];pad['center'][2]=1.50;pad['size'][2]=.40
   by[sid+' headrest']['center'][2]=1.65
 P['seated_pose']=dict(id='compact-v1',player_scale=.9375,head_y_pixels=4.2,head_drop_m=4.2*.9375/16,eye_height_m=1.62-4.2*.9375/16,body_pitch_rad=.5,body_forward_pixels=4.0,leg_z_pixels=0.0,feet_drop_m=.54,leg_pitch_rad=-.92,low_crew_leg_pitch_rad=-1.0,troop_leg_pitch_rad=-1.4,troop_leg_z_pixels=1.37,troop_leg_y_pixels=11.8,leg_yaw_rad=.06,leg_roll_rad=.01,source='Vanilla HumanoidModel crouching torso/head with riding legs adjusted down for the raised cushion; one-piece Minecraft legs, not a human joint simulation.')
 for a in model['actuators']:a['fixed_m'][2]-=.03
 for p in parts:
  if p['name'].startswith('actuator upper pin '):p['center']=list(p['center']);p['center'][2]-=.03
 # Driver hips use the established 160 mm longitudinal offset. Its cushion
 # and rear shell follow that support footprint; the commander screen follows.
 by['CREW_DRIVER cushion']['center'][1]+=.10;by['CREW_DRIVER cushion']['size'][1]=.54
 for suffix in ['back','back pad','headrest']:by['CREW_DRIVER '+suffix]['center'][1]+=.21
 for name in ['commander display bezel','commander display','commander monitor seat bracket']:by[name]['center'][1]+=.21;by[name]['center'][2]=1.635
 by['commander shelf seat root']['a'][1]+=.21
 for seat in model['seats']:
  if seat['role']!='troop':
   p=by[seat['id']+' pedestal'];p['center'][1]+=.20;p['size'][1]=.12
  if seat['role'] in ['commander','remote_station_operator']:
   delta=-seat['position_m'][0]+(-.60 if seat['position_m'][0]<0 else .60);seat['position_m'][0]+=delta
   for suffix in ['back','back pad','headrest']:by[seat['id']+' '+suffix]['center'][1]+=.05
   for p in parts:
    if p['name'].startswith(seat['id']+' '):
     for k in ['center','a','b']:
      if k in p:p[k][0]+=delta
 driver=next(s for s in model['seats'] if s['role']=='driver');x,y,z=driver['position_m']
 for side in [-1,1]:parts.append(dict(name=f'CREW_DRIVER back lower support {side}',group='INTERIOR',material='steel',shape='beam',a=[x+side*.252,y+.35,z],b=[x+side*.252,y+.43,z+.01],width=.030))
 P['driver_eye_m'][2]=1.22-.54+P['seated_pose']['eye_height_m']
 P['cabin_revision']='R12 raised cushions (~440 mm above floor), compact rider head/leg pose and matched eye height. R12 native verification pending.'
