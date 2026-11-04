class Model:
    def __init__(self):
        self.atlas=Atlas()
        self.elements=[]
        self.roots=[]
        self.named={}

    def group(self,name,parent=None,origin=(0,0,0),rotation=(0,0,0)):
        assert name not in self.named, name
        g=dict(name=name,uuid=uid(name),origin=[round(v*16,6) for v in origin],rotation=list(rotation),
               export=True,visibility=True,isOpen=False,children=[])
        self.named[name]=g
        (self.roots if parent is None else parent['children']).append(g)
        return g

    def box(self,name,lo,hi,parent,style='body',rotation=(0,0,0),origin=None,faces=None):
        assert all(a<b for a,b in zip(lo,hi)),name
        size=np.array(hi)-lo
        dimensions={'north':(size[0],size[1]),'south':(size[0],size[1]),
                    'east':(size[2],size[1]),'west':(size[2],size[1]),
                    'up':(size[0],size[2]),'down':(size[0],size[2])}
        f={key:dict(uv=list(self.atlas.tile((faces or {}).get(key,style),w*16,h*16)),texture=0)
           for key,(w,h) in dimensions.items()}
        e=dict(name=name,uuid=uid(name),type='cube',box_uv=False,from_=None,
               to=[round(v*16,6) for v in hi],origin=[round(v*16,6) for v in (origin or lo)],
               rotation=list(rotation),inflate=0,mirror_uv=False,visibility=True,export=True,faces=f)
        e['from']=[round(v*16,6) for v in lo];del e['from_']
        self.elements.append(e);parent['children'].append(e['uuid'])
        return e

    def octagon(self,name,center,r,depth,axis,parent,style='body',capstyle=None):
        # Exact octagonal union from two rectangles and four rotated corner squares.
        ax={'x':0,'y':1,'z':2}[axis];cross=[i for i in range(3) if i!=ax]
        a=r*(math.sqrt(2)-1);h=(r-a)/math.sqrt(2)
        shapes=[(-r,-a,r,a,0),(-a,-r,a,r,0)]
        shapes += [(sx*a-h,sy*a-h,sx*a+h,sy*a+h,45) for sx in [-1,1] for sy in [-1,1]]
        for k,(x0,y0,x1,y1,angle) in enumerate(shapes):
            lo=list(center);hi=list(center);p=list(center)
            lo[ax]-=depth/2;hi[ax]+=depth/2
            for j,v0,v1 in zip(cross,[x0,y0],[x1,y1]):
                lo[j]+=v0;hi[j]+=v1;p[j]+=(v0+v1)/2
            rot=[0,0,0];rot[ax]=angle
            facekeys={0:['east','west'],1:['up','down'],2:['north','south']}[ax]
            fs={f:capstyle for f in facekeys} if capstyle else None
            self.box(f'{name}_{k}',lo,hi,parent,style,rot,p,fs)

    def beam(self,name,a,b,width,parent,style='dark'):
        # Used for YZ-plane supports only, anchored at a and extending along local +Y.
        a=np.array(a,float);b=np.array(b,float);d=b-a
        assert abs(d[0])<1e-6
        l=float(np.linalg.norm(d));angle=math.degrees(math.atan2(d[2],d[1]))
        lo=a+[-width/2,0,-width/2];hi=a+[width/2,l,width/2]
        self.box(name,lo.tolist(),hi.tolist(),parent,style,[angle,0,0],a.tolist())

    def data(self,name):
        stream=io.BytesIO();self.atlas.image.save(stream,format='PNG')
        return dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=name,
                    model_identifier=name,resolution=dict(width=SIZE,height=SIZE),elements=self.elements,
                    outliner=self.roots,animations=[],textures=[dict(name='phalanx.png',path='phalanx.png',
                        relative_path='phalanx.png',uuid=uid('texture'),id='0',width=SIZE,height=SIZE,
                        uv_width=SIZE,uv_height=SIZE,mode='bitmap',saved=True,
                        source='data:image/png;base64,'+base64.b64encode(stream.getvalue()).decode())])