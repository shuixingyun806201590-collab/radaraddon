"""Reproject recorded front infantry. Only bracketed positions from adjacent 5-tick surveys."""
from collections import defaultdict
import math,json
from wing_replay import sha,publish,require

def march(game,wing):
    root=game/'config/radaraddon/director'
    path=root/'takes'/wing['take']
    field=game/'field.tsv'
    require(sha(field)==wing['notesSha256'] and sha(path)==wing['sha256'],'unexpected projection input')
    source=json.loads(path.read_text(encoding='utf8'))
    take=path.with_name(path.stem+'_line.json')
    poses=defaultdict(dict)
    clocks={}
    counts=defaultdict(int)
    with field.open(encoding='utf8') as f:
        for line,text in enumerate(f,1):
            age,r,k,data=text.split(' ',3)
            rec=int(r)
            if k=='CLOCK':clocks[int(data.split()[0])]=rec
            if rec<0 or k!='INF':continue
            row=data.split()
            if len(row)!=17 or float(row[15])<=0:continue
            key='living_'+row[3]
            require(rec%5==0 and rec not in poses[key],'ambiguous survey')
            poses[key][rec]=(line,int(row[0]),tuple(map(float,row[8:13])))
    samples=[]
    total=sum(len(f['actors']) for f in source['frames'])
    for frame in source['frames']:
        t=frame['t']
        # Only the camera intervals used for the formation, infantry and fighting silhouettes.
        if not (20<=t<=490 or 1835<=t<=1975 or 2600<=t<=2900):continue
        r=clocks[t]
        if r<0:continue
        a=r-r%5
        b=a+5
        u=(r-a)/5
        actors=frame['actors']
        present={v['id'] for v in actors}
        for key,table in poses.items():
            if key in present or a not in table or b not in table:continue
            start,side,x=table[a]
            end,other,y=table[b]
            if side!=other or math.dist(x[:3],y[:3])>3.2:continue
            if abs(x[0]-22976)>92 or abs(x[2]-6376)>136:continue
            if t>=490 and abs(x[2]-6376)>65:continue
            if len(actors)>=128 or total>=262144:continue
            pos=[x[j]+(y[j]-x[j])*u for j in range(3)]
            vel=[(y[j]-x[j])*4 for j in range(3)]
            yaw=x[3]+((y[3]-x[3]+180)%360-180)*u
            kind={1:'siege_soldier',-1:'friendly_soldier'}[side]
            actors.append(dict(id=key,kind='living',type='radaraddon:'+kind,pos=pos,vel=vel,
                               yaw=yaw,pitch=x[4]+(y[4]-x[4])*u,roll=0))
            total+=1
            counts[side]+=1
            samples.append([t,r,start,end,key])
    source['takeId']=take.stem
    proof=dict(take=take.name,sha256=publish(take,source),source=path.name,sourceSha256=wing['sha256'],
               notesSha256=wing['notesSha256'],counts=dict(counts),added=len(samples),total=total,
               columns=['frame','serverSample','earlierLine','laterLine','actor'],
               method='linear between adjacent 5 tick INF samples only, no extrapolation; no event changes',samples=samples)
    publish(root/'march_evidence.json',proof)
    return proof
