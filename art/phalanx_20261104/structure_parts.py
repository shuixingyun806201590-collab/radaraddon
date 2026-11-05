"""Readable load-bearing parts and an illustrative articulated feed loop.

This is game art, not an engineering model of the real feed mechanism.
"""
import math
import numpy as np

def mesh(m,name,vertices,polygons,parent,style,capstyle=None):
    verts={str(i):list(p) for i,p in enumerate(np.asarray(vertices)*16)};faces={}
    center=np.mean(list(verts.values()),axis=0)
    for i,keys in enumerate(polygons):
        keys=[str(k) for k in keys];pts=np.array([verts[k] for k in keys]);u=pts[1]-pts[0];u/=np.linalg.norm(u)
        normal=np.cross(u,pts[2]-pts[0]);normal/=np.linalg.norm(normal)
        v=np.cross(normal,u)
        if v[1]>.5:v=-v
        xy=np.stack([(pts-pts[0])@u,(pts-pts[0])@v],axis=1);lo=xy.min(0);sz=xy.max(0)-lo
        x,y,X,Y=m.atlas.tile(capstyle if capstyle and i<2 else style,*sz)
        uv=(xy-lo)*[(X-x)/max(sz[0],1e-6),(Y-y)/max(sz[1],1e-6)]+[x,y]
        mapping={k:uv[j].tolist() for j,k in enumerate(keys)}
        if np.dot(normal,pts.mean(0)-center)<0:keys.reverse()
        faces[str(i)]={'vertices':keys,'uv':mapping,'texture':0}
    import uuid
    ident=str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:phalanx:20261104:'+name))
    e=dict(name=name,uuid=ident,type='mesh',origin=[0,0,0],rotation=[0,0,0],vertices=verts,faces=faces,visibility=True,export=True,color=0)
    m.elements.append(e);parent['children'].append(ident)
    return e

def prism(m,name,polygon,span,axis,parent,style,capstyle=None):
    cross=[i for i in range(3) if i!=axis];verts=[];n=len(polygon)
    for end in span:
        for p in polygon:
            v=[0.,0.,0.];v[axis]=end
            for ax,value in zip(cross,p):v[ax]=value
            verts.append(v)
    polygons=[list(reversed(range(n))),list(range(n,2*n))]
    polygons += [[i,(i+1)%n,(i+1)%n+n,i+n] for i in range(n)]
    return mesh(m,name,verts,polygons,parent,style,capstyle)

def octagon(m,name,center,r,depth,axis,parent,style='grey',capstyle=None):
    ax={'x':0,'y':1,'z':2}[axis];cross=[i for i in range(3) if i!=ax]
    # Flat sides align to X/Y/Z; one closed prism replaces six overlapping boxes.
    rad=r/math.cos(math.pi/8)
    polygon=[(center[cross[0]]+rad*math.cos(math.pi/8+i*math.pi/4),center[cross[1]]+rad*math.sin(math.pi/8+i*math.pi/4)) for i in range(8)]
    return prism(m,name,polygon,[center[ax]-depth/2,center[ax]+depth/2],ax,parent,style,capstyle)

def curve(t,a,b,c,d):
    return (1-t)**3*np.array(a)+3*(1-t)**2*t*np.array(b)+3*(1-t)*t*t*np.array(c)+t**3*np.array(d)

def feed_path():
    # Outer branch is visible in front of the column; return runs inside the
    # receiver and drum. Only game-art positions; no real feed geometry implied.
    a=(.38,1.28,-.58);d=(.37,2.10,-.44)
    outer=[curve(t,a,(1.18,1.05,-.58),(1.18,2.14,-.58),d) for t in np.linspace(0,1,97)]
    inner=[curve(t,d,(.03,2.05,-.1),(.03,1.35,-.1),a) for t in np.linspace(0,1,97)[1:]]
    points=np.array(outer+inner);dist=np.r_[0,np.cumsum(np.linalg.norm(np.diff(points,axis=0),axis=1))]
    def at(s):
        distance=(s%1)*dist[-1];i=min(len(dist)-2,np.searchsorted(dist,distance,side='right')-1)
        f=(distance-dist[i])/(dist[i+1]-dist[i]);p=points[i]*(1-f)+points[i+1]*f
        delta=points[i+1]-points[i];angle=math.degrees(math.atan2(-delta[0],delta[1]))
        return p,angle
    return at,np.array(outer),float(dist[-1])

def feed(m,parent):
    assembly=m.group('feed_assembly',parent);at,outer,length=feed_path();channels={}
    # Fixed open backing strip. Stations share vertices: no gaps between rails.
    verts=[];stations=outer[::6]
    for i,p in enumerate(stations):
        delta=stations[min(i+1,len(stations)-1)]-stations[max(0,i-1)];n=np.array([delta[1],-delta[0],0]);n/=np.linalg.norm(n)
        for offset,z in [(-.105,.10),(.105,.10),(.105,.14),(-.105,.14)]:verts.append(p+n*offset+[0,0,z])
    # This curved open strip has no radial convex normal correction; split into
    # connected quad sections, then orient using the known cross-section winding.
    polygons=[]
    for i in range(len(stations)-1):
        for k in range(4):polygons.append([4*i+k,4*i+(k+1)%4,4*(i+1)+(k+1)%4,4*(i+1)+k])
    polygons.extend([[3,2,1,0],[4*(len(stations)-1)+k for k in range(4)]])
    e=mesh(m,'feed_backing',verts,polygons,assembly,'steel_dark')
    # Override outward orientation for a non-convex sweep using the local centre.
    for i,f in enumerate(e['faces'].values()):
        p=np.array([e['vertices'][k] for k in f['vertices']]);normal=np.cross(p[1]-p[0],p[2]-p[0])
        station=min(len(stations)-2,i//4);center=(stations[station]+stations[station+1])/2+[0,0,.12]
        if i>=4*(len(stations)-1):center=stations[0 if i==4*(len(stations)-1) else -1]+[0,0,.12]
        if np.dot(normal,p.mean(0)-center*16)<0:f['vertices'].reverse()
    m.box('feed_exit_socket',(.28,1.18,-.73),(.54,1.40,-.42),assembly,'steel')
    m.box('feed_entry_socket',(.27,1.99,-.62),(.53,2.22,-.25),assembly,'steel')
    count=24;duration=2.4
    for i in range(count):
        p,angle=at(i/count);name=f'feed_link_{i:02d}';g=m.group(name,assembly,p,rotation=(0,0,angle))
        # Cartridge lies fore/aft. Three readable pieces: case, tip, rear link.
        m.box(name+'_case',(p+[-.06,-.045,-.08]).tolist(),(p+[.06,.045,.075]).tolist(),g,'cartridge')
        # A single tapered four-sided tip, not another square bead on the belt.
        tip=[p+[x,y,z] for z,rx,ry in [(-.08,.06,.045),(-.19,.015,.012)]
             for x,y in [(-rx,-ry),(rx,-ry),(rx,ry),(-rx,ry)]]
        mesh(m,name+'_tip',tip,[[3,2,1,0],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]],g,'steel')
        m.box(name+'_clip',(p+[-.095,-.06,.04]).tolist(),(p+[.095,.06,.095]).tolist(),g,'steel_dark')
        times=np.linspace(0,duration,145);poses=[at(i/count+t/duration) for t in times]
        angles=np.degrees(np.unwrap(np.radians([q[1] for q in poses])))
        channels[name]={'position':[(round(float(t),6),((q[0]-p)*16).tolist()) for t,q in zip(times,poses)],
                        'rotation':[(round(float(t),6),[0,0,float(a-angle)]) for t,a in zip(times,angles)]}
    channels['barrel_cluster']={'rotation':[(0,[0,0,0]),(duration,[0,0,720])]}
    return channels,dict(links=count,duration=duration,closed_path_length_blocks=length)
