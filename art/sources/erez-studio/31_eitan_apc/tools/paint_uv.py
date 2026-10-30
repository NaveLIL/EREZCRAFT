"""World-aligned box projection; MC coordinates X, height, length. Never resets per panel/cell."""
def camo_uv(point,normal):
    axis=max(range(3),key=lambda i:abs(normal[i]))
    u=(point[2]+4.5)/9 if axis in (0,1) else (point[0]+4.5)/9
    v=(point[0]+4.5)/9 if axis==1 else .82-point[1]/9
    assert 0<=u<=1 and 0<=v<=1,(point,normal,u,v)
    return u,v
