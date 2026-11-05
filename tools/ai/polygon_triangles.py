"""Winding-preserving ear clipping for planar OBJ/BB polygons, including concave rails."""
def triangles(points):
    if len(points) < 3:
        raise ValueError('Face needs three vertices')
    normal = [sum((a[(k+1)%3]-b[(k+1)%3])*(a[(k+2)%3]+b[(k+2)%3])
                  for a,b in zip(points,points[1:]+points[:1])) for k in range(3)]
    axis = max(range(3), key=lambda k: abs(normal[k]))
    if abs(normal[axis]) < 1e-12:
        raise ValueError('Degenerate polygon')
    axes = [k for k in range(3) if k != axis]
    p = [(v[axes[0]],v[axes[1]]) for v in points]
    def cross(a,b,c):
        return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
    area = sum(a[0]*b[1]-b[0]*a[1] for a,b in zip(p,p[1:]+p[:1]))
    sign = 1 if area > 0 else -1
    ring = list(range(len(p))); out=[]
    while len(ring)>3:
        for j,b in enumerate(ring):
            a,c=ring[j-1],ring[(j+1)%len(ring)]
            if sign*cross(p[a],p[b],p[c]) <= 1e-12: continue
            if any(all(sign*cross(p[u],p[v],p[k]) >= -1e-12 for u,v in [(a,b),(b,c),(c,a)])
                   for k in ring if k not in (a,b,c)): continue
            out.append((a,b,c));ring.pop(j);break
        else:
            raise ValueError('Non-simple polygon or unresolvable collinear face')
    out.append(tuple(ring))
    if abs(sum(cross(p[a],p[b],p[c]) for a,b,c in out)-area)>max(1e-9,abs(area)*1e-8):
        raise ValueError('Triangulation lost polygon area')
    return out
