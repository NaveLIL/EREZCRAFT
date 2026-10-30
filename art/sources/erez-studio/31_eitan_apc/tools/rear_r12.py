"""Interior weather overlaps close rear sightline gaps without thickening the shell."""
def apply(model,box):
 by={p['name']:p for p in model['parts']}
 for side in [-1,1]:
  p=by[f'ramp side seal {side}'];p['center']=[side*.699,3.238,1.695];p['size']=[.070,.024,1.640];p['bevel']=.001
 box('rear aperture upper overlap','HULL','black',(0,3.238,2.490),(1.46,.024,.080),.001)
 box('rear threshold overlap','HULL','black',(0,3.240,.882),(1.46,.028,.026),.001)
 box('ramp door upper rebate','RAMP','black',(0,3.297,2.3225),(.77,.026,.060),.001)
 for act in model['actuators']:act['moving_closed_m'][1]+=.03
 for part in model['parts']:
  if part['name'].startswith('actuator lower pin '):part['center']=list(part['center']);part['center'][1]+=.03
 model['parameters']['rear_wall_revision']='R12 interior overlaps: close side/top/threshold and door header sightlines; preserve outward opening and source stern contour.'
