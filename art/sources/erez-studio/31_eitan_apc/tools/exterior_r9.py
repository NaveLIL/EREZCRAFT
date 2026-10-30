"""E01-R9: photo/GLB-informed game shell; reference mesh is never exported."""
import math

def apply(P, parts, groups, box, beam, cyl, ring, solid, panel):
    for p in parts:
        for k in ['center','size','rotation','a','b']:
            if k in p:p[k]=list(p[k])
    by={p['name']:p for p in parts}
    faces=[(0,1,2,3),(4,7,6,5),(0,4,5,1),(1,5,6,2),(2,6,7,3),(3,7,4,0)]
    def move(p,delta):
        for k in ['center','a','b']:
            if k in p:p[k]=[v+delta[i] for i,v in enumerate(p[k])]
        if 'vertices' in p:p['vertices']=[[v+delta[i] for i,v in enumerate(q)] for q in p['vertices']]
        for cut in p.get('cutouts',[]):cut['center']=[v+delta[i] for i,v in enumerate(cut['center'])]
    def mesh(p,v,f):
        p.update(shape='mesh',vertices=v,faces=f);p.pop('size',None);p.pop('center',None);p.pop('rotation',None)
    # Shared outer/inner planes: deliberately overlap the roof edge internally.
    def sx(side,z,inner=False):
        return side*((1.45 if inner else 1.57)-(z-1.72)*((.28 if inner else .17)/.84))
    for side in [-1,1]:
        for i,p in enumerate([p for p in parts if p['name'].startswith(f'sloped modular side {side} ')]):
            a,b=[(-2.45,-1.2),(-1.2,0),(0,1.2),(1.2,2.4),(2.4,3.03)][i]
            stations=[(a,2.48),(-1.50,2.48),(-1.40,2.56),(b,2.56)] if i==0 else [(a,2.56),(b,2.56)]
            vv=[]
            for y,top in stations:
                vv += [(sx(side,1.72),y,1.72),(sx(side,top),y,top),(sx(side,top,True),y,top),(sx(side,1.72,True),y,1.72)]
            n=len(stations);ff=[(3,2,1,0),tuple(range((n-1)*4,n*4))]+[(k*4+j,k*4+(j+1)%4,(k+1)*4+(j+1)%4,(k+1)*4+j) for k in range(n-1) for j in range(4)]
            mesh(p,vv,ff)
        # A continuous upper skirt, with deep inter-axle teeth and open tyre crowns.
        axles=P['axles_y_m']
        lower=[(-3.72,1.73),(-3.72,1.36)]
        for i,y in enumerate(axles):
            lower.extend([(y-.56,1.66),(y+.56,1.66)])
            if i+1<len(axles):lower.append(((y+axles[i+1])/2,1.24))
        lower.extend([(4.02,1.36),(4.02,1.73)])
        p=by[f'wheel arch scallops {side}'];n=len(lower)
        mesh(p,[(t,y,z) for t in [side*1.57,side*1.45] for y,z in lower],[tuple(range(n-1,-1,-1)),tuple(range(n,n*2))]+[(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)])
        # The exterior is wider; the existing crew envelope remains sealed.
        box(f'inner side floor underlap {side}','HULL','olive_dark',(side*1.18,.47,1.27),(.08,5.42,.11),.003)
        box(f'roof side underlap {side}','HULL','olive_dark',(side*1.235,.49,2.49),(.09,5.40,.08),.003)
        for p in [p for p in parts if p['name'].startswith(f'armor fastener {side} ')]:
            if p['center'][2]<1.8:p['center'][2]=1.86
            p['center'][0]=sx(side,p['center'][2])+side*.010;p['segments']=6
        # No low overhanging bumper or blade across the approach angle.
        for p in [p for p in parts if p['name'].startswith(f'rubber mudflap {side} ')]:
            p['center']=[side*1.34,-3.60 if p['center'][1]<0 else 3.55,.85];p['size']=[.42,.045,.68]
        p=by[f'V belly {side}'];p['vertices']=[(x,y,max(z,.64)) for x,y,z in p['vertices']]
    # Broad shallow upper glacis, a short sloping fascia, then a strongly undercut chin.
    vv=[(-1.36,-4.20,1.65),(1.36,-4.20,1.65),(1.40,-2.45,2.478),(-1.40,-2.45,2.478),(-1.34,-4.10,1.55),(1.34,-4.10,1.55),(1.22,-2.45,2.378),(-1.22,-2.45,2.378)]
    mesh(by['main sloped glacis'],vv,faces)
    vv=[(-1.36,-4.20,1.65),(1.36,-4.20,1.65),(1.15,-3.95,1.04),(-1.15,-3.95,1.04),(-1.33,-4.08,1.63),(1.33,-4.08,1.63),(1.11,-3.84,1.04),(-1.11,-3.84,1.04)]
    mesh(by['lower nose'],vv,faces)
    # Receding lower shield ends well ahead of the wheels, leaving visible suspension.
    solid('bow underside shield','HULL','olive_dark',[(-1.15,-3.95,1.04),(1.15,-3.95,1.04),(1.12,-3.52,.78),(-1.12,-3.52,.78),(-1.10,-3.86,1.10),(1.10,-3.86,1.10),(1.07,-3.48,.85),(-1.07,-3.48,.85)],faces,.008)
    by['front identification plate'].update(center=[0,-4.119,1.39],size=[.34,.008,.10],rotation=[-22.3,0,0])
    for side in [-1,1]:
        stations=[(-4.20,1.61,1.65,.18),(-3.62,1.43,1.925,.10),(-2.45,1.72,2.48,0)]
        vv=[]
        for y,low,high,taper in stations:
            vv.extend([(sx(side,low)-side*taper,y,low),(sx(side,high)-side*taper,y,high),(sx(side,high,True)-side*taper,y,high),(sx(side,low,True)-side*taper,y,low)])
        ff=[(3,2,1,0),tuple(range(8,12))]+[(k*4+j,k*4+(j+1)%4,(k+1)*4+(j+1)%4,(k+1)*4+j) for k in range(2) for j in range(4)]
        mesh(by[f'bow cheek {side}'],vv,ff)
        # Three lamps in a single triangular black pocket, the outer one larger.
        pocket=[(side*.82,1.98),(side*1.43,2.12),(side*1.41,1.87),(side*.95,1.78)]
        p=by[f'headlight recess {side}'];n=len(pocket)
        mesh(p,[(x,y,z) for y in [-3.675,-3.59] for x,z in pocket],[tuple(range(n-1,-1,-1)),tuple(range(n,2*n))]+[(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)])
        # Raised armour brow frames rather than floating luminous strips.
        beam(f'headlight armored brow {side}','HULL','olive_light',(side*.82,-3.67,2.00),(side*1.44,-3.67,2.14),.055)
        beam(f'headlight armored outer rim {side}','HULL','olive',(side*1.44,-3.67,2.14),(side*1.42,-3.67,1.86),.04)
        p=by[f'headlight lens {side}'];p.clear();p.update(id='pending',name=f'headlight lens {side}',group='HULL',material='lens',shape='cylinder',center=[side*1.31,-3.691,2.005],radius=.084,depth=.022,axis='Y',segments=12)
        for j,(x,z,r) in enumerate([(1.10,1.960,.052),(.94,1.921,.042)]):cyl(f'headlight auxiliary lens {side} {j}','HULL','lens',(side*x,-3.691,z),r,.022,axis='Y',segments=12)
        cyl(f'lower headlight guard {side}','HULL','black',(side*.91,-4.092,1.405),.092,.04,axis='Y',segments=12)
        cyl(f'lower headlight lens {side}','HULL','lens',(side*.91,-4.118,1.405),.062,.018,axis='Y',segments=12)
        p=by[f'front towing eye {side}'];p['center']=[side*.65,-4.13,1.44];p['radius']=.095
        box(f'front recovery bracket {side}','HULL','olive_dark',(side*.65,-4.08,1.45),(.18,.15,.23),.008)
        for n in ['folded mirror arm','folded mirror','mirror glass']:
            p=by[f'{n} {side}'];move(p,[side*.08,.10,.04])
    angle=math.degrees(math.atan2(.828,1.75))
    for i in range(5):
        p=by['hood seam '+str(i)];y=-4.00+i*.29;p['center']=[0,y,1.65+(y+4.20)*(.828/1.75)+.008];p['size'][0]=2.44;p['rotation']=[angle,0,0]
    for p in [p for p in parts if p['name'].startswith('hood service latch ')]:
        x,y,z=p['center'];y=-3.85 if y<-3 else -2.78;p['center']=[x,y,1.65+(y+4.20)*(.828/1.75)+.025];p['rotation']=[angle,0,0]
    # Shift just the driver's hatch/aperture; cabin and six screen transforms stay fixed.
    dy=.090
    for p in parts:
        if p['group']=='DRIVER_HATCH' or p['name'].startswith('driver hatch gasket') or p['name'].startswith('driver periscope'):move(p,[0,dy,0])
    for g in groups:
        if g['id']=='DRIVER_HATCH':g['pivot'][1]+=dy
    p=by['roof centre fore'];p['center'][1]=-1.975;p['size'][1]=.95;p['cutouts'][0]['center'][1]+=dy
    p=by['glacis roof transition'];p['center'][1]=-2.45;p['size'][0]=2.47
    P['driver_hatch_center_m']=[-.65,-1.990,2.49]
    # Rear tyres now sit at the ramp axis: remove old flaps which cut through them.
    parts[:]=[p for p in parts if not (p['name'].startswith('rubber mudflap ') and p['center'][1]>0)]
    # Faceted hatch covers keep their existing real openings and hinge channels.
    for name,clip in [('driver hatch lid',.07),('commander hatch lid',.08),('troop hatch half -1',.028),('troop hatch half 1',.028)]:
        p=by[name];w,d,h=p['size'];x,y=w/2,d/2
        outline=[(-x+clip,-y),(x-clip,-y),(x,-y+clip),(x,y-clip),(x-clip,y),(-x+clip,y),(-x,y-clip),(-x,-y+clip)]
        p.update(shape='mesh',vertices=[(xx,yy,z) for z in [-h/2,h/2] for xx,yy in outline],faces=[tuple(range(7,-1,-1)),tuple(range(8,16))]+[(i,(i+1)%8,(i+1)%8+8,i+8) for i in range(8)],bevel=.004);p.pop('size')
    # Integral faceted stern: original shoulder silhouette with an inclined aft cut.
    # The doorway is recessed; the corners are armour continuations, not beams.
    slope=.38/1.25
    def aft_y(z):return 4.15-(2.68-z)*slope
    aft_angle=-math.degrees(math.atan(slope))
    for side in [-1,1]:
        sections=[(2.86,[(.78,1.68),(1.57,1.72),(1.40,2.56),(.95,2.60),(.78,2.48)]),
                  (3.34,[(.78,1.42),(1.54,1.48),(1.41,2.69),(.95,2.77),(.78,2.54)]),
                  (4.15,[(.78,1.43),(1.49,1.47),(1.40,2.56),(.95,2.68),(.78,2.49)])]
        vv=[(side*x,aft_y(z) if y==4.15 else y,z) for y,section in sections for x,z in section]
        mesh(by[f'projecting aft hull shoulder {side}'],vv,[tuple(range(4,-1,-1)),tuple(range(10,15))]+[(k*5+j,k*5+(j+1)%5,(k+1)*5+(j+1)%5,(k+1)*5+j) for k in range(2) for j in range(5)])
        # Every fitting lies on the same inclined aft plane.
        p=by[f'rear service cover {side}'];p.update(center=[side*1.075,aft_y(2.10)+.023,2.10],size=[.46,.030,.57],rotation=[aft_angle,0,0])
        for p in [p for p in parts if p['name'].startswith(f'service cover hinge {side} ')]:
            z=p['center'][2];p['center']=[side*1.29,aft_y(z)+.045,z];p['rotation']=[aft_angle,0,0]
        p=by[f'service cover pull {side}']
        for k in ['a','b']:p[k]=[p[k][0],aft_y(p[k][2])+.068,p[k][2]]
        p=by[f'rear light surround {side}'];p.update(center=[side*1.34,aft_y(2.17)+.026,2.17],size=[.11,.035,.32],rotation=[aft_angle,0,0])
        p=by[f'rear red lamp {side}'];p.update(center=[side*1.34,aft_y(2.27)+.050,2.27],size=[.067,.018,.065],rotation=[aft_angle,0,0])
        for j,(z,mat) in enumerate([(2.17,'control_amber'),(2.07,'lens')]):box(f'rear lamp stack {side} {j}','HULL',mat,(side*1.34,aft_y(z)+.050,z),(.067,.018,.065),.004,rot=(aft_angle,0,0))
        panel(f'rear shoulder hood {side}','HULL','olive_dark',[(side*.94,2.23),(side*1.08,2.23),(side*1.08,2.11),(side*.94,2.11)],aft_y(2.17)+.035,aft_y(2.17)+.12,axis='Y',b=.004)
        # Trim the inner cheek and lower corner to the same swept silhouette.
        p=by[f'recess passage cheek {side}'];outline=[(3.27,.92),(3.70,.92),(3.79,1.43),(aft_y(2.49),2.49),(3.27,2.49)];n=len(outline)
        mesh(p,[(x,y,z) for x in [side*.790,side*.830] for y,z in outline],[tuple(range(n-1,-1,-1)),tuple(range(n,n*2))]+[(i,(i+1)%n,(i+1)%n+n,i+n) for i in range(n)])
        p=by[f'lower aft corner {side}'];outline=[(3.18,.84),(3.63,.84),(3.79,1.43),(3.18,1.43)];n=len(outline)
        mesh(p,[(x,y,z) for x in [side*.80,side*1.36] for y,z in outline],[tuple(range(n-1,-1,-1)),tuple(range(n,n*2))]+[(i,(i+1)%n,(i+1)%n+n,i+n) for i in range(n)])
        box(f'rear recovery mount {side}','HULL','olive_dark',(side*1.03,3.72,1.31),(.18,.18,.20),.008)
        ring(f'rear recovery eye {side}','HULL','steel',(side*1.03,3.82,1.27),.085,.026,.045,axis='Y',segments=12)
    # Remove the old hanging cuboid guards; the sloped lower shell replaces them.
    parts[:]=[p for p in parts if not p['name'].startswith(('lower corner access cover ','towing socket ','towing clevis ','towing cross pin ','rear towing shackle ','rear skid bracket ','rear skid '))]
    box('aft passage floor extension','HULL','floor',(0,3.215,.869),(1.40,.086,.012),.003)
    # Louvred engine cooling/exhaust grille. A solid dark backing keeps the hull closed.
    box('engine grille backing','HULL','black',(1.505,-1.88,2.06),(.040,.92,.54),.008)
    for i in range(7):box('engine grille louvre '+str(i),'HULL','olive_dark',(1.543,-1.88,1.83+i*.075),(.045,.89,.035),.002,rot=(0,18,0))
    for y in [-2.36,-1.40]:box('engine grille edge '+str(y),'HULL','olive',(1.545,y,2.06),(.06,.045,.58),.004)
    # Radius and tyre width are source driven, with fewer circumferential segments.
    for side in [-1,1]:
        for a,y in enumerate(P['axles_y_m']):
            gid=f'WHEEL_{"L" if side<0 else "R"}{a+1}';g=next(g for g in groups if g['id']==gid);g['pivot']=[side*P['wheel_x_m'],y,P['wheel_radius_m']]
            p=by[gid+' tyre'];p.update(center=list(g['pivot']),radius=P['wheel_radius_m'],width=P['wheel_width_m'],segments=32)
            for p in parts:
                if p['group']==gid and p['shape'] in ['cylinder','ring']:
                    p['center'][0]+=side*.07;p['center'][2]+=.04
                    p['segments']=min(p['segments'],16)
            for p in parts:
                if p['name'].startswith(gid+' wishbone') or p['name']==gid+' damper':
                    for k in ['a','b']:p[k]=[p[k][0]*1.06,p[k][1],p[k][2]+.07]
                elif p['name'].startswith(gid+' coil '):p['center'][0]*=1.06;p['center'][2]+=.07;p['segments']=12
    # Preserve the old minimum body/RCWS height while giving its optics more presence.
    for p in parts:
        if p['name'] in ['remote station body','remote station optics','optics lens','remote station receiver','visual barrel']:
            move(p,[0,0,.12])
    P.update(rear_recess_status='R9: original integral faceted stern silhouette retained, aft face cut on a 0.38m/1.25m incline; about 0.77m beyond the closed ramp. Owner photograph correction takes precedence over the simplified printing reference.',ride_height_increase_m=.10,reference_geometry_used_as='Visual proportions only. No third-party triangles included.',driver_hatch_shift_y_m=dy)

    from shell_r9 import apply as clean_shell
    clean_shell(P,parts)
