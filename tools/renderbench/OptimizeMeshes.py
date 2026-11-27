"""Join coplanar triangle pairs with continuous UVs into convex Minecraft quads.

No vertex moves, no removed surface, no collision or animation edits. Glass keeps
its original primitive order. This precedes any deliberately lossy simplification.
"""
from collections import defaultdict
import json,math

def sub(a,b):return tuple(x-y for x,y in zip(a,b))
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def cross(a,b):return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def length(a):return math.sqrt(dot(a,a))

def polygon(q):
 if q['material']=='glass':return None
 count=3 if q['vertices'][2]==q['vertices'][3] and q['uv'][2]==q['uv'][3] else 4
 return tuple(tuple(p+u) for p,u in zip(q['vertices'][:count],q['uv'][:count]))

def joined(a,b):
 # Winding and UV are part of the edge key, so a material/tile seam never joins.
 edges=[(t[i],t[(i+1)%len(t)]) for t in (a,b) for i in range(len(t))]
 boundary=[e for e in edges if (e[1],e[0]) not in edges]
 if not 3<=len(boundary)<=6:return None
 order=[boundary[0][0]]
 for _ in range(len(boundary)-1):
  nxt=[v for u,v in boundary if u==order[-1]]
  if len(nxt)!=1:return None
  order.append(nxt[0])
 if len(set(order))!=len(boundary) or (order[-1],order[0]) not in boundary:return None
 n=cross(sub(a[1][:3],a[0][:3]),sub(a[2][:3],a[0][:3]));size=length(n)
 if size<1e-14:return None
 n=tuple(x/size for x in n)
 if any(abs(dot(sub(v[:3],a[0][:3]),n))>2e-7 for v in b):return None
 # Remove only truly collinear boundary vertices; preserve every corner.
 changed=True
 while changed and len(order)>3:
  changed=False
  for i in range(len(order)):
   u=sub(order[i][:3],order[i-1][:3]);v=sub(order[(i+1)%len(order)][:3],order[i][:3])
   if length(cross(u,v))<=1e-10 and dot(u,v)>0:order.pop(i);changed=True;break
 if len(order)>4:return None
 for i in range(len(order)):
  turn=cross(sub(order[(i+1)%len(order)][:3],order[i][:3]),sub(order[(i+2)%len(order)][:3],order[(i+1)%len(order)][:3]))
  if dot(turn,n)<=1e-14:return None
 # Verify one affine UV mapping for the entire surface, not merely edge agreement.
 u=sub(a[1][:3],a[0][:3]);v=sub(a[2][:3],a[0][:3]);uu=dot(u,u);uv=dot(u,v);vv=dot(v,v);den=uu*vv-uv*uv
 if abs(den)<1e-22:return None
 for point in a+b:
  w=sub(point[:3],a[0][:3]);wu=dot(w,u);wv=dot(w,v);s=(wu*vv-wv*uv)/den;t=(wv*uu-wu*uv)/den
  for k in (3,4):
   if abs(a[0][k]+s*(a[1][k]-a[0][k])+t*(a[2][k]-a[0][k])-point[k])>5e-7:return None
 return order

def merge_pass(quads):
 triangles={i:t for i,q in enumerate(quads) if (t:=polygon(q)) is not None};edges=defaultdict(list)
 for i,t in triangles.items():
  for k in range(len(t)):edges[(quads[i]['material'],t[k],t[(k+1)%len(t)])].append(i)
 used=set();replacement={}
 for i,a in triangles.items():
  if i in used:continue
  for k in range(len(a)):
   candidates=edges.get((quads[i]['material'],a[(k+1)%len(a)],a[k]),())
   found=False
   for j in candidates:
    if j==i or j in used:continue
    order=joined(a,triangles[j])
    if order is None:continue
    if len(order)==3:order=order+[order[-1]]
    q=dict(quads[i]);q['vertices']=[list(p[:3]) for p in order];q['uv']=[list(p[3:]) for p in order]
    replacement[min(i,j)]=q;used.update((i,j));found=True;break
   if found:break
 return [replacement[i] if i in replacement else q for i,q in enumerate(quads) if i not in used or i in replacement]

def optimize(quads):
 for _ in range(8):
  new=merge_pass(quads)
  if len(new)==len(quads):return new
  quads=new
 return quads

if __name__=='__main__':
 from pathlib import Path
 import argparse,zipfile
 p=argparse.ArgumentParser();p.add_argument('--jar',required=True);a=p.parse_args();rows=[]
 with zipfile.ZipFile(a.jar) as z:
  for vehicle in ('eitan','hummer','rd01'):
   data=json.loads(z.read(f'data/interstice/{vehicle}/vehicle.json'));before=after=0;details=[]
   for b in data['bones']:
    if b['name']=='SOFT_TOP_INSTALLED':continue
    namespace,path=b['model'].split(':');suffix='' if vehicle=='eitan' else '_0';m=json.loads(z.read(f'assets/{namespace}/models/{path}{suffix}.json'))
    old=m['quads'];new=old if vehicle=='eitan' else optimize(old);before+=len(old);after+=len(new);details.append(dict(name=b['name'],before=len(old),after=len(new)))
   rows.append(dict(vehicle=vehicle,before=before,after=after,largest=sorted(details,key=lambda x:x['before'],reverse=True)[:8]))
 print(json.dumps(rows,indent=2))
