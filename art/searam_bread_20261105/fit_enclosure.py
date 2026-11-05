"""R3: continuous 1.20 x .875 cross section. Keep all eleven mouths and pivot unchanged."""
def fit(d):
    if d.get('enclosure_revision')=='flush-r3': return d
    for e in d['elements']:
        name=e['name']
        for key,p in e.get('vertices',{}).items():
            if name=='bread_pitch_0':
                p[0]*=1.20/.625; p[1]=24+(p[1]-24)*.875/.625
            elif name=='bread_pitch_1': p[0]*=1.20/1.125
            elif name.startswith('pod_skin_') or name=='pod_rear_bulkhead' or (name=='eleven_aperture_front' and int(key)%96<8):
                p[0]*=1.20/1.36; p[1]=24+(p[1]-24.5)*.875/.92
            if name.startswith(('pod_skin_','tube_')) or name=='pod_rear_bulkhead':
                if p[2]>-16: p[2]-=.06*16
    # Keeping the old hole bridges after moving the outer contour flips a few triangles.
    # Re-tessellate the perforated plate, retaining per-corner UVs and all edge walls.
    import numpy as np
    import mapbox_earcut
    plate=next(e for e in d['elements'] if e['name']=='eleven_aperture_front')
    uv={k:p for name,f in plate['faces'].items() if name.startswith(('front_','back_')) for k,p in f['uv'].items()}
    pts=np.array([plate['vertices'][str(k)][:2] for k in range(96)])
    tris=mapbox_earcut.triangulate_float64(pts,np.arange(8,97,8,dtype=np.uint32)).reshape(-1,3)
    faces={k:f for k,f in plate['faces'].items() if k.startswith('edge_')}
    total=0
    for i,tri in enumerate(tris):
        a,b,c=pts[tri];cross=(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
        if abs(cross)<1e-10:continue
        total+=abs(cross)/2
        ids=tri.tolist() if cross>0 else tri[::-1].tolist()
        for label,indices in [('front',ids[::-1]),('back',[k+96 for k in ids])]:
            keys=list(map(str,indices));faces[f'{label}_{i}']={'vertices':keys,'texture':0,'uv':{k:uv[k] for k in keys}}
    def area(p):return abs(sum(a[0]*b[1]-b[0]*a[1] for a,b in zip(p,np.roll(p,-1,axis=0))))/2
    assert abs(total-(area(pts[:8])-sum(area(pts[k:k+8]) for k in range(8,96,8))))<1e-7
    plate['faces']=faces
    d['enclosure_revision']='flush-r3'
    return d
