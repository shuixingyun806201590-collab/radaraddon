import gzip,struct,io,collections,sys,json
def payload(f,t):
    if t==1: return struct.unpack('>b',f.read(1))[0]
    if t==2: return struct.unpack('>h',f.read(2))[0]
    if t==3: return struct.unpack('>i',f.read(4))[0]
    if t==4: return struct.unpack('>q',f.read(8))[0]
    if t==5: return struct.unpack('>f',f.read(4))[0]
    if t==6: return struct.unpack('>d',f.read(8))[0]
    if t==7: n=struct.unpack('>i',f.read(4))[0]; return f.read(n)
    if t==8: n=struct.unpack('>H',f.read(2))[0]; return f.read(n).decode('utf-8','replace')
    if t==9:
        et=f.read(1)[0]; n=struct.unpack('>i',f.read(4))[0]; return [payload(f,et) for _ in range(n)]
    if t==10:
        d={}
        while True:
            tt=f.read(1)[0]
            if tt==0: return d
            n=struct.unpack('>H',f.read(2))[0]; nm=f.read(n).decode(); d[nm]=payload(f,tt)
    if t==11: n=struct.unpack('>i',f.read(4))[0]; return struct.unpack('>%di'%n,f.read(4*n))
    if t==12: n=struct.unpack('>i',f.read(4))[0]; return struct.unpack('>%dq'%n,f.read(8*n))
def load(p):
    raw=open(p,'rb').read()
    try: raw=gzip.decompress(raw)
    except: pass
    f=io.BytesIO(raw); t=f.read(1)[0]; n=struct.unpack('>H',f.read(2))[0]; f.read(n); return payload(f,t)
def unpack(l):
    x=l>>38; y=(l<<52)>>52; z=(l<<26)>>38
    # BlockPos.asLong: x 26 bits <<38, z 26 bits <<12, y 12 bits
    x=(l>>38); z=((l>>12)&((1<<26)-1)); y=l&0xFFF
    if x>=1<<25: x-=1<<26
    if z>=1<<25: z-=1<<26
    if y>=1<<11: y-=1<<12
    return x,y,z
if __name__=='__main__':
    c=load(sys.argv[1])['schematicsContent']
    pal=c['offset_palette']; data=c['block_data']
    cnt=collections.Counter(); xs=[];ys=[];zs=[]
    for k,b in data.items():
        if not isinstance(b,dict): continue
        cnt[b['paletteId']]+=1; x,y,z=unpack(b['pos']); xs.append(x);ys.append(y);zs.append(z)
    print('blocks',sum(cnt.values()),'bounds',min(xs),max(xs),min(ys),max(ys),min(zs),max(zs))
    names=collections.Counter()
    for i,n in cnt.items():
        p=pal[str(i)]; names[p['Name']]+=n
    for n,v in names.most_common(40): print(v,n)
