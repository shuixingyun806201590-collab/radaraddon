"""Bake the detailed inventory meshes onto bounded, independently animated world shells.
Run from the repository root with python -B tools/art/cannon_world.py.
"""
import json
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
from cannon_belt_paths import MODELS, feed, path, BLOCK

ROOT = BLOCK.parents[1]
STEP = 12  # Preserve silhouettes of parts thinner than a single colour texel.
SIZE = 1536


def triangles(quads):
    return np.concatenate((quads[:, [0,1,2]], quads[:, [0,2,3]]))


def raster(mesh, texture, w, h):
    """Depth-resolved orthographic projection. Use point sampling at texel centres."""
    canvas = np.zeros((h,w,4),np.uint8)
    depth = np.full((h,w), -np.inf)
    ix,iy = np.arange(w)+.5, np.arange(h)+.5
    for a,b,c in mesh:
        ux,uy,uz,us,ut = b-a
        vx,vy,vz,vs,vt = c-a
        det = ux*vy-uy*vx
        if abs(det)<1e-7:
            continue
        x,y,z,s,t = a
        l,r = max(0,math.ceil(min(x,b[0],c[0])-.5)), min(w,int(max(x,b[0],c[0])+.5))
        top,bot = max(0,math.ceil(min(y,b[1],c[1])-.5)), min(h,int(max(y,b[1],c[1])+.5))
        if r<=l or bot<=top:
            continue
        dx,dy = ix[l:r]-x,iy[top:bot,None]-y
        u,v = (dx*vy-dy*vx)/det, (dy*ux-dx*uy)/det
        d = z+u*uz+v*vz
        old = depth[top:bot,l:r]
        keep = (u>=-1e-6)&(v>=-1e-6)&(u+v<=1.000001)&(d>old)
        if not keep.any():
            continue
        j,i = np.nonzero(keep)
        U,V = u[j,i],v[j,i]
        tex = texture[((t+U*ut+V*vt)*texture.shape[0]).astype(int)%texture.shape[0],
                      ((s+U*us+V*vs)*texture.shape[1]).astype(int)%texture.shape[1]]
        mask = tex[:,3]>0
        j,i = j[mask],i[mask]
        old[j,i] = d[j,i]
        canvas[top+j,l+i] = tex[mask]
    return canvas


def source(name):
    vs,uv,mesh = [None],[None],[]
    for line in (BLOCK/(name+'.obj')).read_text('ascii').splitlines():
        cmd,*args = line.split()
        if cmd=='v':
            vs.append([float(x)*16 for x in args])
        elif cmd=='vt':
            uv.append(list(map(float,args)))
        elif cmd=='f':
            q=[vs[int(i)]+uv[int(j)] for i,j in (v.split('/') for v in args)]
            mesh.append(q if len(q)==4 else q+[q[-1]])
    return np.array(mesh)


class Sheet:
    def __init__(self):
        self.img=Image.new('RGBA',(SIZE,SIZE))
        self.x=self.y=self.row=0
        self.mesh=[[],[],[],[]]

    def add(self,img):
        w,h=img.size
        if self.x+w+2>SIZE:
            self.x=0
            self.y+=self.row
            self.row=0
        if w+2>SIZE or self.y+h+2>SIZE:
            raise ValueError('Atlas full')
        pos=np.array([self.x+1,self.y+1])
        self.img.paste(img,tuple(pos))
        self.x+=w+2
        self.row=max(self.row,h+2)
        return pos

    def face(self,slot,p,uv):
        self.mesh[slot].append(np.column_stack((p,uv/SIZE)))

    def hull(self,slot,mesh,tex,rings):
        # Project source detail along each axis, then wrap it over a bevelled loft.
        # Independent members (e.g. each tube in a drum) retain their own silhouettes.
        # Tiny six-sided fasteners become one dark texel on the supporting plate.
        # Nothing is extruded for a screw head in the world mesh.
        trianglesOnly=np.all(mesh[:,2,:3]==mesh[:,3,:3],axis=1)
        points,hits=np.unique(mesh[trianglesOnly,2,:3],axis=0,return_counts=True)
        stamps=[]
        for center in points[hits==6]:
            cap=mesh[trianglesOnly & np.all(mesh[:,2,:3]==center,axis=1)]
            if np.linalg.norm(cap[:,0,:3]-center,axis=1).max()>.34:continue
            v=cap[0,0,:3]-center
            n=np.cross(v,cap[0,1,:3]-center)
            axis=abs(n).argmax()
            stamps.append((axis,np.sign(n[axis]),center))
        tris=triangles(mesh)
        faces=[]
        for a,b in zip(rings,rings[1:]):
            for i in range(len(a)):
                faces.append(np.array([a[i-1],a[i],b[i],b[i-1]]))
        for cap in (rings[0][::-1],rings[-1]):
            for i in range(1,len(cap)-1,2):
                faces.append(cap[[0,i,i+1,min(i+2,len(cap)-1)]])
        n=np.cross(np.array(faces)[:,1]-np.array(faces)[:,0],np.array(faces)[:,2]-np.array(faces)[:,0])
        for k,(i,j) in enumerate(((2,1),(2,0),(0,1))):
            for sign in (-1,1):
                take=(np.abs(n).argmax(axis=1)==k)&(n[:,k]*sign>0)
                if not take.any(): continue
                flat=tris[:,:,[i,j,k,3,4]].copy()
                start=flat[:,:,:2].min((0,1))
                flat[:,:,:2]=(flat[:,:,:2]-start)*STEP
                flat[:,:,2]*=sign
                w,h=np.ceil(flat[:,:,:2].max((0,1))).astype(int)
                draw=raster(flat,tex,w,h)
                # Extend coloured borders by one texel into rounding gaps.
                for axis in (1,0):
                    for step in (1,-1):
                        neigh=np.roll(draw,step,axis=axis)
                        hole=draw[:,:,3]==0
                        draw[hole]=neigh[hole]
                for axis,facing,point in stamps:
                    if axis!=k or facing!=sign: continue
                    u,v=np.round((point[[i,j]]-start)*STEP).astype(int)
                    dot=STEP//4
                    tile=draw[max(0,v-dot):v+dot,max(0,u-dot):u+dot]
                    tile[tile[:,:,3]!=0]=(35,39,44,255)
                offset=self.add(Image.fromarray(draw))
                for p in np.array(faces)[take]:
                    uv=np.clip((p[:,[i,j]]-start)*STEP,.5,(w-.5,h-.5))
                    self.face(slot,p,uv+offset)

    def wrap(self,slot,mesh,tex,steps):
        # Keep the largest changes of section in both silhouettes. Detail inside
        # the outline (bolts, vents, recessed panels) is supplied by the projections.
        xyz=mesh[:,:,:3].reshape(-1,3)
        z0,z1=xyz[:,2].min(),xyz[:,2].max()
        samples=np.linspace(z0,z1,max(3,round((z1-z0)*5)))
        a,b=xyz,np.roll(mesh[:,:,:3],1,axis=1).reshape(-1,3)
        mask=np.abs(a[:,2]-b[:,2])>1e-5
        a,b=a[mask],b[mask]
        bounds=[]
        for z in samples:
            t=(z-a[:,2])/(b[:,2]-a[:,2])
            use=(t>=-.0001)&(t<=1.0001)
            cloud=a[use,:2]+t[use,None]*(b[use,:2]-a[use,:2])
            if not len(cloud):
                cloud=xyz[np.abs(xyz[:,2]-z).argmin(),:2][None]
            bounds.append(np.r_[cloud.min(0),cloud.max(0)])
        bounds=np.array(bounds)
        keys=[0,len(samples)-1]
        while len(keys)<steps+1:
            interp=np.stack([np.interp(samples,samples[keys],col[keys]) for col in bounds.T],1)
            err=np.abs(bounds-interp).max(1)
            if err.max()<.13: break
            keys.append(err.argmax())
            keys.sort()
        rings=[]
        for idx in keys:
            x,y,X,Y=bounds[idx]
            w,h=max(.03,(X-x)/2),max(.03,(Y-y)/2)
            cut=.46*min(w,h)
            rings.append(np.array([(x0+(x+X)/2,y0+(y+Y)/2,samples[idx]) for x0,y0 in
                         ((w,-h+cut),(w,h-cut),(w-cut,h),(-w+cut,h),(-w,h-cut),
                          (-w,-h+cut),(-w+cut,-h),(w-cut,-h))]))
        self.hull(slot,mesh,tex,rings)

    def beam(self,slot,a,b,r):
        # Rectangular struts follow the centre lines of the original tubular guards.
        delta=np.subtract(b,a)
        axis=delta/np.linalg.norm(delta)
        u=np.cross(axis,np.eye(3)[np.argmin(abs(axis))])
        u*=r/np.linalg.norm(u)
        v=np.cross(axis,u)
        cross=[u+v,v-u,-u-v,u-v]
        a,b=a-axis*r*.33,b+axis*r*.33
        tile=Image.new('RGBA',(8,4),'#515B66')
        d=ImageDraw.Draw(tile)
        d.line((0,0,7,0),'#79828D')
        d.line((0,3,7,3),'#30363D')
        uv=self.add(tile)+np.array([[.5,.5],[.5,3.5],[7.5,3.5],[7.5,.5]])
        for i in range(4):
            p,q=cross[i-1],cross[i]
            self.face(slot,[a+p,a+q,b+q,b+p],uv)
        if slot==0:  # Cage joints overlap, only the exposed guide rods need ends.
            for end in (a,b):self.face(slot,[end+k for k in cross],uv)

    def guide(self,slot,r):
        # A four-face articulated channel. Each aperture in the outer skin is cut
        # through the texture so the moving cartridge and the dark bed show through.
        def panel(kind):
            pic=Image.new('RGBA',(80,10),'#31363C')
            d=ImageDraw.Draw(pic)
            if kind=='rail':
                d.rectangle((1,1,78,8),'#59636E')
                d.line((1,1,78,1),'#929BA7')
                d.rectangle((6,2,73,9),(0,0,0,0))
                for u in (3,76):d.rectangle((u-1,4,u+1,6),'#23272C')
            if kind=='cover':
                d.rectangle((2,1,77,8),'#58626D')
                d.line((3,1,76,1),'#929BA7')
                d.line((5,7,74,7),'#444A53')
            if kind=='side':
                d.rectangle((1,1,78,8),'#606973')
                d.rectangle((23,3,56,6),'#23272C')
                d.rectangle((30,3,49,5),'#9DA7B4')
            if kind=='bed':d.rectangle((0,0,79,9),'#181A1E')
            return self.add(pic)+np.array([[.5,.5],[79.5,.5],[79.5,9.5],[.5,9.5]])
        rail,cover,side,bed=map(panel,('rail','cover','side','bed'))
        p=r.pitch
        for k in range(r.count+1):
            x,y,z,a=path(r,k)
            def point(depth,l):
                return [x+p*depth*math.cos(a),y+p*depth*math.sin(a),z+l*(r.half+.38*p)]
            ring=[point(h,s) for h,s in [(.74,-1),(.74,1),(-1.16,1),(-1.16,-1)]]
            if k:
                for i,uv in enumerate((rail if k<=r.open else cover,side,bed,side)):
                    j=(i+1)%4
                    self.face(slot,[prev[i],prev[j],ring[j],ring[i]],uv)
            if k in (0,r.count): self.face(slot,ring,cover)
            prev=ring


def feed_shoulder(r,z):
    from tools.art.aircraft_cannon import shoulder
    return shoulder(r,r,r*.39,z)


def pipe(x,y,z0,z1,r,n=8):
    return [np.array([(x+r*math.cos(i*2*math.pi/n),y+r*math.sin(i*2*math.pi/n),z)
            for i in range(n)]) for z in (z0,z1)]


def bake(profile,key,name):
    sheet=Sheet()
    route=feed.Route(key)
    texname=(BLOCK/(name+'.mtl')).read_text().split('/')[-1].strip()
    tex=np.array(Image.open(ROOT/'textures/block'/(texname+'.png')).convert('RGBA'))
    groups={}
    route.fill(groups)
    src=source(name)
    # These two receivers carry other parts after the feed.
    from tools.art.aircraft_cannon import Mesh, twin_bay
    tail=Mesh()
    if key=='t30': twin_bay(tail)
    n={'s30':30, 't30':len(tail.faces)+12}.get(key,0)
    base=np.concatenate((src[:-sum(len(m.faces) for m in groups.values())-n],src[len(src)-n:]))
    old=len(src)
    slot=1 if key=='belly' else 0
    if key in feed.SEATS:
        # The socket and elbow remain separate from the magazine.
        count=len(groups['drum_socket'].faces)+len(groups['inlet_elbow'].faces)
        sheet.wrap(slot,src[-count:],tex,4)
    sheet.guide(slot,route)
    if key in (20,30):
        drum=source(name+'_drum')
        old+=len(drum)
        n,rad,a,b,r,each=(6,1.36,-10,25.16,.49,40) if key==20 else (7,2.5,-14,28.43,.91,56)
        for i in range(n):
            x,y=8+rad*math.cos(i*2*math.pi/n),8+rad*math.sin(i*2*math.pi/n)
            sheet.hull(1,drum[each*i:each*(i+1)],tex,pipe(x,y,a,b,r,6))
        # Clamp shoulders span the tube cluster. Do not close the spaces between them.
        for z,d,R in ([(-7.85,1.65,2.25),(8.65,1.26,2.25),(22.1,3.9,2.25)] if key==20
                     else [(-12.1,4.21,3.75),(-7.31,.45,3.75),(-6.24,.45,3.75),(7.8,1.79,3.75),(25.62,4.38,3.75)]):
            section=drum[each*n:]
            section=section[(section[:,:,2].min(1)>=z-.01)&(section[:,:,2].max(1)<=z+d+.01)]
            sheet.hull(1,section,tex,pipe(8,8,z,z+d,R))
        # Preserve the separate underslung drive and the stepped rear magazine.
        motor=base[:,:,1].max(1)<(5.7 if key==20 else 4.6)
        motor &= base[:,:,2].max(1)<(35 if key==20 else 51)
        if key==20:
            sheet.hull(0,base[motor],tex,pipe(8.82,5.1,26.84,34.11,1.04))
        else:
            sheet.hull(0,base[motor],tex,pipe(8,2.04,33.38,48.46,1.94))
        join=35.94 if key==20 else 54
        end,r,cx=(44,3.25,8.5) if key==20 else (82,8,8)
        mag=base[:,:,2].min(1)>=join-.001
        sheet.wrap(0,base[~motor & ~mag],tex,5)
        sheet.hull(0,base[mag],tex,[np.array([(x+cx-8,y,z) for x,y,z in feed_shoulder(r*s,k)])
            for s,k in ((.71,join),(1,join+.28*r),(.91,join+.40*r),
                        (.91,end-.39*r),(1,end-.28*r),(.69,end))])
    elif key=='belly':
        from tools.art.belly_turret import rim,around_y
        name=name.removesuffix('_yaw')
        flange,cradle,barrel=(source(name+x) for x in ('','_pitch','_barrel'))
        old+=len(flange)+len(cradle)+len(barrel)
        sheet.hull(0,flange,tex,[np.array(rim(y,r)) for y,r in
                                 ((13,5.54),(13.16,5.86),(15.54,6),(16,5.86))])
        sheet.hull(1,base[:264],tex,[np.array(around_y(y,r,10)) for y,r in ((11.7,3.9),(13.06,4.3))])
        # Side cheeks and tubular cage must leave the pitch arc completely open.
        x,y,z=base[:,:,:3].mean(1).T
        for sign in (-1,1):
            cheek=base[((x-8)*sign>2.5)&(y>4.6)&(y<12)&(z>4.6)]
            sheet.hull(1,cheek,tex,[np.array([(8+sign*u,v,w) for v,w in
                [(4.1,6.89),(10.89,4.71),(12,5.12),(12,9.65),(5.15,9.85),(4.1,9.42)]])
                for u in (3.04,4.45)])
            def bar(y0,z0,y1,z1,t):
                sheet.beam(1,(8+sign*4.52,y0,z0),(8+sign*4.52,y1,z1),t)
            nodes=[(5.13,7.11),(3.35,-4.32),(3,-4.8),(.75,5.1),(.72,14.7),
                   (1.32,15.66),(4.63,15.28),(5.16,8.8)]
            for a,b in zip(nodes,nodes[1:]):bar(*a,*b,.52)
            bar(4.7,7.56,1,4.55,.32)
            bar(4.53,8.64,1.17,13.31,.32)
        sheet.beam(1,(3.48,.94,15.39),(12.52,.94,15.39),.52)
        sheet.wrap(1,base[(z<4.76)&(x<7)&(y>9)&(y<12.1)],tex,3)
        sheet.wrap(2,cradle,tex,4)
        tube=barrel[np.abs(barrel[:,:,0].mean(1)-8)<1.55]
        sheet.wrap(3,tube,tex,6)
        for s in (-1,1):
            sheet.hull(3,barrel[(barrel[:,:,0].mean(1)-8)*s>1.55],tex,
                       pipe(8+2.02*s,5.2,-1.32,2.16,.56,6))
    elif key in (40,57,75):
        barrel=source(name+'_barrel')
        old+=len(barrel)
        if key==40:
            # The guide below the bore is a distinct recoiling member.
            separate=barrel[:,:,1].max(1)<6.9
            separate&=barrel[:,:,2].min(1)>=12.99
            sheet.hull(1,barrel[separate],tex,pipe(8,5.2,13,31,1.1))
            sheet.wrap(1,barrel[~separate],tex,11)
            bay=base[:,:,1].mean(1)>11.95
            sheet.beam(0,(9.37,11,46.2),(9.37,13.3,46.2),1.06)
            sheet.beam(0,(9.37,11,54.2),(9.37,13.3,54.2),1.06)
            sheet.hull(0,base[bay],tex,[np.array([(x+2.23,y+5,z) for x,y,z in feed_shoulder(3*s,k)])
                                       for s,k in ((.72,44.64),(.99,45.38),(.96,55.4),(.7,56.17))])
            sheet.wrap(0,base[~bay],tex,10)
        else:
            from tools.art import aircraft_cannon_57mm as small, aircraft_cannon_75mm as large
            groups=(small if key==57 else large).build()
            # Split the magazine at the original model group, never through the receiver.
            split=sum(len(groups[g].faces) for g in (('mantlet_collar','mantlet_shroud','receiver_housing')
                      if key==57 else ('vented_shroud','receiver_housing','rotating_chamber')))
            sheet.wrap(1,barrel,tex,11)
            sheet.wrap(0,base[:split],tex,13)
            sheet.wrap(0,base[split:],tex,4)
    elif key=='t30':
        from tools.art.aircraft_cannon import Mesh, brake
        muzzle=Mesh()
        brake(muzzle,1.2,.67,-12,-7.18,4,.91)
        group=len(muzzle.faces)+8*12
        for start in (0,group):
            sheet.wrap(0,base[start:start+group],tex,6)
        # Each guide rod and each transverse bridge is its own closed solid.
        for y in (7.41,8.59):
            sheet.beam(0,(8,y,-2.3),(8,y,28),.23)
        start=2*group+2*(7*8+16)
        for z in (-2.48,10.29,24.49):
            bridge=base[start:start+124]
            sheet.hull(0,bridge,tex,[np.array([(8+dx,8+dy,k) for dx,dy in
                [(2.9,-.54),(2.9,.54),(2.3,1.2),(-2.3,1.2),(-2.9,.54),(-2.9,-.54),(-2.3,-1.2),(2.3,-1.2)]])
                for k in (z,z+1.43)])
            start+=124
        # The angled feed arm is independent of the magazine side panels.
        bay=start+7*8+16+5*6
        sheet.wrap(0,base[start:bay],tex,5)
        from tools.art.aircraft_cannon import shoulder
        sheet.hull(0,base[bay+12:],tex,[np.array(shoulder(w,h,c,z)) for z,w,h,c in
                 ((45.52,3.22,2.08,.95),(46.35,3.19,2.11,1.05),(47.38,3.43,2.39,1.19),
                  (48.32,3.29,2.24,1.11),(57.48,3.29,2.24,1.11),
                  (60.77,2.84,1.88,.91),(61.93,2.39,1.42,.67))])
        sheet.beam(0,(13.38,7.76,41.4),(10.9,8,47.67),.91)
    elif key=='s30':
        upper=base[:,:,2].min(1)>44.5
        sheet.wrap(0,base[~upper],tex,23)
        for s in (-1,1):
            rear=base[upper & ((base[:,:,0].mean(1)-8)*s>0)]
            sheet.hull(0,rear,tex,pipe(8+s*1.49,8,44.6,50,1.19))
    else:
        sheet.wrap(0,base,tex,29)
    # Each moving shell has four longitudinal sides with its own baked links.
    moving=4*(route.open+1)
    count=sum(map(len,sheet.mesh))
    belt=4*route.count+2+moving
    if count+moving>400 or belt>120: raise ValueError((profile,count,moving,belt))
    out=ROOT/'textures/cannon_world'
    out.mkdir(exist_ok=True)
    width,height=sheet.img.getbbox()[2:]
    width=min(SIZE,width+1)
    height=min(SIZE,height+1)
    sheet.img.crop((0,0,width,height)).save(out/(name+'.png'))
    data=[(np.array(part).reshape(-1,5)*[1,1,1,SIZE/width,SIZE/height]).round(7).ravel().tolist() for part in sheet.mesh]
    (out/(name+'.json')).write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='ascii')
    print(f'{profile:12} source {old:5}  fixed+moving {count:3}+{moving:2}  total {count+moving:3}  feed {belt:3}',flush=True)


def belt_texture():
    # Four facets share the same 64-pixel strip. Both retaining clips travel
    # with the case. Rows use the stable ammo codes, not inventory order.
    sheet=Image.new('RGBA',(64,40))
    for i,color in enumerate(('#9E4735','#D9A041','#BFC6D1','#415C84','#81AEAC')):
        d=ImageDraw.Draw(sheet)
        y=8*i
        for v,c in enumerate(('#72522C','#95703F','#B08D57','#C59B60','#DCB574','#C59B60','#A6804A','#785931')):
            d.line((17,y+v,63,y+v),c)
        d.polygon([(0,y+3),(9,y),(20,y),(20,y+7),(9,y+7),(0,y+4)],'#545C67')
        d.line((3,y+3,19,y+3),'#808895')
        d.rectangle((11,y,13,y+7),color)
        d.line((60,y,60,y+7),'#654425')
        for x in (26,49):
            d.rectangle((x,y,x+4,y+7),'#252A30')
            d.line((x+1,y+2,x+3,y+2),'#4B515A')
    sheet.save(ROOT/'textures/cannon_world/belt.png')


if __name__=='__main__':
    for profile,(key,name) in MODELS.items():
        bake(profile,key,name)
    belt_texture()
