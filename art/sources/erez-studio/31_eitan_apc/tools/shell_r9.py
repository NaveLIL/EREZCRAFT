"""One shared skin profile owns the bow, arch edges and integral sloping stern.
No duplicated exterior skirt/cheek surfaces; interior caps end inside that skin.
"""
import math

def apply(P,parts):
    for p in parts:
        for k in ['center','size','rotation','a','b']:
            if k in p:p[k]=list(p[k])
    by={p['name']:p for p in parts};ax=P['axles_y_m']
    knots=[(-3.52,1.66)]
    for i,y in enumerate(ax):
        knots.extend([(y-.56,1.66),(y+.56,1.66)])
        if i+1<len(ax):knots.append(((y+ax[i+1])/2,1.24))
    knots=sorted(set(knots))
    def low(y):
        for (a,z),(b,w) in zip(knots,knots[1:]):
            if a<=y<=b:return z+(w-z)*(y-a)/(b-a)
        return 1.66
    def outside(z):return 1.57-max(0,z-1.72)*(.17/.84)
    def inside(z):return 1.45-max(0,z-1.72)*(.28/.84)
    def mesh(p,v,f,b=.003):
        p.update(shape='mesh',vertices=v,faces=f,bevel=b)
        for k in ['center','size','rotation']:p.pop(k,None)
    def loft(p,sections,n):
        v=[q for section in sections for q in section];count=len(sections)
        f=[tuple(range(n-1,-1,-1)),tuple(range((count-1)*n,count*n))]
        f.extend((k*n+i,k*n+(i+1)%n,(k+1)*n+(i+1)%n,(k+1)*n+i) for k in range(count-1) for i in range(n))
        mesh(p,v,f,.002)
    for side in [-1,1]:
        for i,(a,b) in enumerate([(-2.45,-1.2),(-1.2,0),(0,1.2),(1.2,2.4),(2.4,2.86)]):
            ys=sorted({a,b,*[y for y,z in knots if a<y<b],*[y for y in [-1.50,-1.40] if a<y<b]})
            sections=[]
            for y in ys:
                high=2.48 if y<=-1.50 else 2.48+(y+1.50)*.8 if y<-1.40 else 2.56
                cross=[(1.57,low(y)),(1.57,1.72),(outside(high),high),(inside(high),high),(1.45,1.72),(1.20,low(y))]
                sections.append([(side*x,y,z) for x,z in cross])
            loft(by[f'sloped modular side {side} {i}'],sections,6)
        # The lower front triangle and upper cheek share edges with the nose and
        # the first wheel opening. Explicit triangles avoid a twisted n-gon.
        v=[(1.36,-4.20,1.65),(1.15,-3.95,1.04),(1.57,-3.52,1.66),(1.57,-2.45,1.66),(1.57,-2.45,1.72),(outside(2.478),-2.45,2.478)]
        inner=[(1.24,-4.20,1.65),(1.03,-3.95,1.04),(1.20,-3.52,1.66),(1.20,-2.45,1.66),(1.45,-2.45,1.72),(inside(2.478),-2.45,2.478)]
        surface=[(0,1,2),(0,2,5),(2,3,4),(2,4,5)]
        f=surface+[tuple(6+i for i in reversed(t)) for t in surface]+[(i,(i+1)%6,(i+1)%6+6,i+6) for i in range(6)]
        mesh(by[f'bow cheek {side}'],[(side*x,y,z) for x,y,z in v+inner],f,.002)
        # Flat upper stern, with a rising underside from the last axle and an
        # inclined aft face. No local roof hump or separate hanging guard.
        sections=[]
        for y in [2.86,3.04,3.27,3.60,4.15]:
            end=y==4.15;lo=1.43 if end else low(y)
            factor=max(0,min(1,(y-3.04)/.23));in_hi=inside(2.60)*(1-factor)+.78*factor;in_lo=1.20*(1-factor)+.78*factor;in_kink=1.45*(1-factor)+.78*factor
            bottom=lo if y<=3.04 else .88 if y<=3.27 else 1.43 if end else .88+(y-3.27)*(.55/.50)
            cross=[(outside(lo),lo),(1.57,1.72),(outside(2.60),2.60),(in_hi,2.60),(in_kink,1.72),(in_lo,bottom)]
            sections.append([(side*x,4.15-(2.60-z)*(.38/1.17) if end else y,z) for x,z in cross])
        loft(by[f'projecting aft hull shoulder {side}'],sections,6)
        # An inclined underbody ends at the front axle; the old rails may not
        # project below that approach plane or beyond the rear departure line.
        p=by[f'V belly {side}'];poly=[(ax[0],.72),(-2.60,.64),(ax[-1],.64),(3.60,.98)];n=len(poly)
        mesh(p,[(x,y,z) for x in [side*.90,side*1.18] for y,z in poly],[tuple(range(n-1,-1,-1)),tuple(range(n,n*2))]+[(i,(i+1)%n,(i+1)%n+n,i+n) for i in range(n)],.004)
        p=by[f'raised wheelwell {side}'];p['center'][1]=.095;p['size'][1]=6.35
    # A dark continuous backing hides the pale cabin lining in every opening.
    for side in [-1,1]:
        parts.append(dict(id='pending',name=f'wheel arch inner wall {side}',group='HULL',material='wheelwell',shape='box',center=[side*1.2025,.54,1.46],size=[.025,5.0,.52],bevel=.002,rotation=[0,0,0]))
    # The old decorative strips and lower rear boxes are no longer part of the
    # exterior. Their functions are provided by the shared closed skin above.
    parts[:]=[p for p in parts if not p['name'].startswith(('wheel arch scallops ','rubber mudflap ','lower aft corner ','recess passage cheek ','aft shoulder cap seam '))]
    cheek_outer=list(v);cheek_inner=list(inner);cheek_triangles=list(surface)
    # Complete sloping belly behind the lower nose, reaching the first axle.
    p=by['bow underside shield']
    v=[(-1.15,-3.95,1.04),(1.15,-3.95,1.04),(.96,ax[0],.64),(-.96,ax[0],.64),(-1.10,-3.95,1.10),(1.10,-3.95,1.10),(.91,ax[0],.70),(-.91,ax[0],.70)]
    mesh(p,v,[(0,1,2,3),(4,7,6,5),(0,4,5,1),(1,5,6,2),(2,6,7,3),(3,7,4,0)],.003)
    def floor(y):return max(.875,1.04-(y+3.95)*(.40/1.15)+.12)
    P['fore_floor_rise_m']=dict(front_y=-3.95,front_z=1.04,axle_y=ax[0],axle_z=.64,inner_offset=.12,flat_top=.875)
    # Exact inner/outer cheek intersections determine the cap edge; no guessed
    # width can leave a grass-visible slit or an exterior shelf in the opening.
    def cheek_x(y,z,inner_surface):
        points=cheek_inner if inner_surface else cheek_outer
        for tri in cheek_triangles:
            aa,bb,cc=[points[i] for i in tri];den=(bb[2]-cc[2])*(aa[1]-cc[1])+(cc[1]-bb[1])*(aa[2]-cc[2])
            if abs(den)<1e-12:continue
            u=((bb[2]-cc[2])*(y-cc[1])+(cc[1]-bb[1])*(z-cc[2]))/den
            w=((cc[2]-aa[2])*(y-cc[1])+(aa[1]-cc[1])*(z-cc[2]))/den;t=1-u-w
            if min(u,w,t)>=-1e-6:return u*aa[0]+w*bb[0]+t*cc[0]
        raise ValueError(('Cap does not meet cheek',y,z))
    # Toe space follows the actual sloping shell; pedals and driver station stay.
    sections=[]
    for y,w in [(-3.81,1.0),(-3.45,1.0),(-3.130625,1.0),(-2.26,1.0),(-2.16,.965)]:
        z=floor(y);sections.append([(-w,y,z-.11),(w,y,z-.11),(w,y,z),(-w,y,z)])
    loft(by['sealed fore footwell floor'],sections,4)
    for side in [-1,1]:
        sections=[]
        for y,top,edge in [(-3.81,1.60,1.30),(-3.50,1.72,1.46),(-3.45,1.74,1.46),(-3.130625,1.74,1.46),(-1.96,1.74,1.46)]:
            bottom=floor(y)-.010
            if y< -2.45:
                edge=max(cheek_x(y,top,True),cheek_x(y,top-.045,True))+.025
                assert edge<min(cheek_x(y,top,False),cheek_x(y,top-.045,False))-.020
            else:edge=inside(top-.045)+.025
            cross=[(.99,bottom),(1.035,bottom),(1.035,top-.045),(edge,top-.045),(edge,top),(.99,top)]
            sections.append([(side*x,y,z) for x,z in cross])
        loft(by[f'front wheelwell liner {side}'],sections,6)
    # Reattach rear fittings to the new planar inclined cut.
    angle=-math.degrees(math.atan(.38/1.17))
    def aft(z):return 4.15-(2.60-z)*(.38/1.17)
    for side in [-1,1]:
        for name,offset in [(f'rear service cover {side}',.023),(f'rear light surround {side}',.026),(f'rear red lamp {side}',.050)]+[(f'rear lamp stack {side} {j}',.050) for j in range(2)]:
            p=by[name];p['center'][1]=aft(p['center'][2])+offset;p['rotation']=[angle,0,0]
        for p in [p for p in parts if p['name'].startswith(f'service cover hinge {side} ')]:p['center'][1]=aft(p['center'][2])+.045;p['rotation']=[angle,0,0]
        p=by[f'service cover pull {side}']
        for k in ['a','b']:p[k][1]=aft(p[k][2])+.068
        p=by[f'rear shoulder hood {side}'];move=aft(2.17)-(4.15-(2.68-2.17)*(.38/1.25));p['vertices']=[(x,y+move,z) for x,y,z in p['vertices']]
    P['rear_shoulder_top_z_m']=2.60
    P['rear_recess_status']='Owner-corrected integral flat-top stern: ramp at last axle; rising underside and inclined aft cut, no separate beams or humps.'
