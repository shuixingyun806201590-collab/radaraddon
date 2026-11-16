"""Reads a spark profiler report without the web viewer: per thread, the time spent under frames whose class or method
name contains one of the given words (only the topmost such frame on each path is counted), and the hottest self times.

  curl -sSL -o report.bin https://spark-usercontent.lucko.me/<id>     # <id> = the code at the end of the spark.lucko.me link
  python3 tools/ai/spark_report.py report.bin "radaraddon.airc,Airc,airc" "Render thread,Server thread,Physics"

Second argument: words to look for (comma separated; default radaraddon). Third (optional): only threads whose name
contains one of these; without it the twelve busiest. Mixin handlers show under the class they were mixed into, with the
mod's name in the method (handler$...$radaraddon$...), so give a word of the method name too. A report taken without
"--thread *" holds the server thread alone. The format is spark's own protobuf (spark_sampler.proto), read by hand here.
"""
import sys, struct, collections
def varint(b,i):
    r=0;s=0
    while True:
        c=b[i]; i+=1; r|=(c&0x7f)<<s; s+=7
        if c<0x80: return r,i
def fields(b):
    i=0;n=len(b)
    while i<n:
        k,i=varint(b,i); f=k>>3; w=k&7
        if w==0: v,i=varint(b,i)
        elif w==1: v=b[i:i+8]; i+=8
        elif w==2:
            l,i=varint(b,i); v=b[i:i+l]; i+=l
        elif w==5: v=b[i:i+4]; i+=4
        else: raise ValueError(w)
        yield f,w,v
def doubles(v): return struct.unpack('<%dd'%(len(v)//8), v)
def ints(v):
    out=[];i=0
    while i<len(v):
        x,i=varint(v,i); out.append(x)
    return out
data=open(sys.argv[1],'rb').read()
want=sys.argv[2] if len(sys.argv)>2 else 'radaraddon'
threads=[]
for f,w,v in fields(data):
    if f!=2: continue
    name='';nodes=[];times=0.0;refs=[]
    for f2,w2,v2 in fields(v):
        if f2==1: name=v2.decode()
        elif f2==3:
            cn=mn='';t=0.0;cr=[]
            for f3,w3,v3 in fields(v2):
                if f3==3: cn=v3.decode()
                elif f3==4: mn=v3.decode()
                elif f3==8: t+=sum(doubles(v3)) if w3==2 else struct.unpack('<d',v3)[0]
                elif f3==9: cr+= ints(v3) if w3==2 else [v3]
            nodes.append((cn,mn,t,cr))
        elif f2==4: times+=sum(doubles(v2)) if w2==2 else struct.unpack('<d',v2)[0]
        elif f2==5: refs+= ints(v2) if w2==2 else [v2]
    threads.append((name,times,nodes,refs))
threads.sort(key=lambda t:-t[1])
print('threads:', len(threads))
only=sys.argv[3].split(',') if len(sys.argv)>3 else None
for name,total,nodes,refs in (threads[:12] if not only else [t for t in threads if any(o.lower() in t[0].lower() for o in only)]):
    # total time of frames matching `want`, counting only the topmost matching frame on each path
    hit=collections.Counter(); selfc=collections.Counter()
    stack=[(r,False) for r in refs]
    while stack:
        i,inside=stack.pop()
        cn,mn,t,cr=nodes[i]
        m = any(w in cn or w in mn for w in want.split(','))
        if m and not inside: hit[cn.split('.')[-1]+'.'+mn]+=t
        st=t-sum(nodes[c][2] for c in cr)
        if st>0: selfc[cn.split('.')[-1]+'.'+mn]+=st
        for c in cr: stack.append((c, inside or m))
    ours=sum(hit.values())
    print('\n== %s: %.0f ms total, %s frames %.0f ms (%.2f%%)'%(name,total,want,ours,100*ours/total if total else 0))
    for k,v in hit.most_common(8): print('   %-70s %8.0f ms %5.2f%%'%(k[:70],v,100*v/total))
    print('   -- hottest self time:')
    for k,v in selfc.most_common(14): print('   %-70s %8.0f ms %5.2f%%'%(k[:70],v,100*v/total))
