"""External paint is distinct from plain cabin/underbody materials."""
def apply(P,parts,palette):
    palette.update(wheelwell='#30372F',exterior_camo='#817E66')
    def rule(material,axes,minimum=.5,minimum_z=None):
        r=dict(material=material,axes=axes,min_dot=minimum)
        if minimum_z is not None:r['minimum_z']=minimum_z
        return r
    for p in parts:
        n=p['name'];r=[]
        if n.startswith(('sloped modular side ','bow cheek ')):
            side=-1 if n.split()[-1]=='-1' or n.startswith('sloped modular side -1 ') else 1
            p['material']='wheelwell';r=[rule('exterior_camo',[[side,0,0]],.4)]
        elif n.startswith('projecting aft hull shoulder '):
            side=int(n.split()[-1]);p['material']='wheelwell';r=[dict(rule('exterior_camo',[[side,0,0]],.4),minimum_abs_x=1.30),rule('exterior_camo',[[0,1,0]],.85,1.91),rule('exterior_camo',[[0,0,1]],.65,2.55)]
        elif n=='main sloped glacis':p['material']='olive_dark';r=[rule('exterior_camo',[[0,-1,1]],.6)]
        elif n=='lower nose':p['material']='olive_dark';r=[rule('exterior_camo',[[0,-1,0]],.5)]
        elif n in ['roof centre fore','crew roof','troop roof','glacis roof transition','stepped roof transition','driver hatch lid','commander hatch lid'] or n.startswith('troop hatch half '):
            p['material']='olive_dark';r=[rule('exterior_camo',[[0,0,1]],.65),rule('ivory',[[0,0,-1]],.65)]
        elif n in ['continuous ramp frame','ramp door leaf']:
            p['material']='olive_dark';r=[rule('exterior_camo',[[0,1,0]],.65),rule('ivory',[[0,-1,0]],.65)]
        elif n.startswith('rear service cover '):r=[rule('exterior_camo',[[0,1,0]],.6)]
        elif n in ['remote station body','remote station receiver'] or n.startswith(('folded mirror ','headlight armored brow ','headlight armored outer rim ')) and 'glass' not in n:
            r=[rule('exterior_camo',[[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1]],.5)]
        if r:p['material_rules']=r
    P['paint_style']='Original sand/olive spotted exterior; solid cabin and dark wheelwell materials. Owner authorized replacement of the old tiled steel pattern on 2026-10-30.'
    P['paint_uv']='Global uniform-scale box projection from closed vehicle coordinates; no per-panel or per-block repeat.'
