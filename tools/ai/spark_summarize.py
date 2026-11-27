import json,sys,collections,datetime
src,outdir,rid=sys.argv[1],sys.argv[2],sys.argv[3]
d=json.load(open(src))
th=d['threads'][0]; N=th['children']; cs=d.get('classSources',{})
for x in N: x['time']=sum(x.get('times') or [x['time']])
def mod(c):
    c0=c.split('$')[0]
    if c0 in cs: return cs[c0]
    for p,m in [('net.minecraft.','minecraft'),('java.','java'),('jdk.','java'),('sun.','java'),('com.mojang.','minecraft'),('net.minecraftforge.','forge'),('it.unimi.','fastutil')]:
        if c.startswith(p): return m
    return '?'
tot=sum(N[r]['time'] for r in th['childrenRefs'])
def lbl(x): return f"{x['className']}.{x['methodName']}"
selfm=collections.Counter(); selfmod=collections.Counter(); incl=collections.Counter(); inclmod=collections.Counter()
def walk(i,stack_m,stack_mod):
    x=N[i]; t=x['time']; L=lbl(x); M=mod(x['className'])
    s=t-sum(N[c]['time'] for c in x['childrenRefs'])
    selfm[L]+=s; selfmod[M]+=s
    if L not in stack_m: incl[L]+=t
    if M not in stack_mod: inclmod[M]+=t
    for c in x['childrenRefs']: walk(c,stack_m|{L},stack_mod|{M})
sys.setrecursionlimit(100000)
for r in th['childrenRefs']: walk(r,frozenset(),frozenset())
pct=lambda v:100.0*v/tot
md=meta=d['metadata']; ps=meta['platformStatistics']
o=[f"# spark 服务端采样报告 {rid}（已脱敏摘要）\n",
f"- 来源：spark.lucko.me/{rid}；采样线程：Server thread；间隔 {meta['interval']/1000:.0f} ms；时长 {(meta['endTime']-meta['startTime'])/1000:.0f} s；{meta['numberOfTicks']} tick；平台 {meta['platform'].get('brand','')} {meta['platform'].get('minecraftVersion','')} spark {meta['platform'].get('sparkVersion','')}",
f"- TPS 1m/5m/15m：{ps['tps']['last1m']:.2f}/{ps['tps']['last5m']:.2f}/{ps['tps']['last15m']:.2f}",
f"- MSPT 1m：mean {ps['mspt']['last1m']['mean']:.1f} median {ps['mspt']['last1m']['median']:.1f} p95 {ps['mspt']['last1m']['percentile95']:.1f} max {ps['mspt']['last1m']['max']:.0f}；5m：mean {ps['mspt']['last5m']['mean']:.1f} median {ps['mspt']['last5m']['median']:.1f} p95 {ps['mspt']['last5m']['percentile95']:.1f} max {ps['mspt']['last5m']['max']:.0f}",
"- 脱敏：去掉了发起人名字/UUID、网络/IP、JVM 参数、磁盘路径；只保留调用树与统计。百分比 = 占采样总时间。\n",
"## 时间窗（每窗约 1 分钟左右）\n","| 窗 | ticks | TPS | MSPT 中位 | MSPT 最大 | 实体 | 区块 |","|---|---|---|---|---|---|---|"]
for k,w in sorted(d.get('timeWindowStatistics',{}).items()):
    o.append(f"| {k} | {w['ticks']} | {w['tps']:.1f} | {w['msptMedian']:.1f} | {w['msptMax']:.0f} | {w['entities']} | {w['chunks']} |")
o+=["\n## 按模组：含子调用（inclusive，每条栈只计一次）\n","| 模组 | % |","|---|---|"]
o+=[f"| {m} | {pct(v):.1f} |" for m,v in inclmod.most_common(30)]
o+=["\n## 按模组：自身耗时（self）\n","| 模组 | % |","|---|---|"]
o+=[f"| {m} | {pct(v):.1f} |" for m,v in selfmod.most_common(20)]
o+=["\n## 自身耗时最高的方法（前 50）\n","| % | 模组 | 方法 |","|---|---|---|"]
o+=[f"| {pct(v):.2f} | {mod(k.rsplit('.',1)[0])} | `{k}` |" for k,v in selfm.most_common(50)]
o+=["\n## 含子调用最高的方法（前 80，忽略 <0.5%）\n","| % | 模组 | 方法 |","|---|---|---|"]
o+=[f"| {pct(v):.2f} | {mod(k.rsplit('.',1)[0])} | `{k}` |" for k,v in incl.most_common(80) if pct(v)>=0.5]
o+=["\n## 热路径树（只展开 ≥1% 的分支，深度 ≤60）\n","```"]
def tree(i,dep):
    x=N[i]
    if pct(x['time'])<1 or dep>60: return
    o.append(f"{'  '*min(dep,30)}{pct(x['time']):5.1f}% [{mod(x['className'])}] {lbl(x)}:{x['lineNumber']}")
    for c in sorted(x['childrenRefs'],key=lambda c:-N[c]['time']): tree(c,dep+1)
for r in th['childrenRefs']: tree(r,0)
o.append("```")
open(f"{outdir}/README.md",'w',encoding='utf-8').write('\n'.join(o)+'\n')
# pruned tree JSON (>=0.1%)
def jt(i):
    x=N[i]
    if pct(x['time'])<0.1: return None
    ch=[y for y in (jt(c) for c in sorted(x['childrenRefs'],key=lambda c:-N[c]['time'])) if y]
    r={'m':lbl(x),'line':x['lineNumber'],'mod':mod(x['className']),'pct':round(pct(x['time']),3)}
    if ch: r['c']=ch
    return r
json.dump({'report':rid,'thread':'Server thread','note':'pct of total samples; pruned <0.1%; sanitized','tree':[jt(r) for r in th['childrenRefs']]},open(f"{outdir}/tree-pruned.json",'w'),ensure_ascii=False,separators=(',',':'))
