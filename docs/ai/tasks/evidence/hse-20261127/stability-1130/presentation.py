"""Human-readable report and standalone chart for the frame interval records."""
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

TERRAINS = ('全新地形','磁盘已有','已驻留')
MODES = ('旧 C127 · 自动','R9 · 自动','R9 · 手动')
C = ('#60718B','#176EAB','#0A7960')
TITLES = ('1% low','超过 50 毫秒的帧')
COL = ('1% low FPS','>50 每分钟')

def chart(byrun,groups,out,partial):
    coarse=['全新','磁盘','驻留']
    image=Image.new('RGB',(1640,965),'#FFFFFF')
    draw=ImageDraw.Draw(image)
    fonts={}
    def label(x,y,s,size,*,bold=False,color='#172B3D',anchor='lm'):
        key=(size,bold)
        if key not in fonts:
            fonts[key] = ImageFont.truetype(str(Path('C:/Windows/Fonts')/('msyhbd.ttc' if bold else 'msyh.ttc')),size)
        draw.text((x,y),s,fill=color,font=fonts[key],anchor=anchor)
    label(55,64,'同一条航线上的帧时稳定性',44,bold=True)
    label(55,123,'第三人称连续两次减速、加速   /   854 × 480   /   13 区块完整细节与 256 区块远景',23,color='#40566B')
    label(55,174,'圆点为单轮，菱形与右侧数值为合并结果',21,color='#40566B')
    label(1582,174,'等待全部轮次' if partial else '每种配置、每种地形各实飞 3 轮',21,color='#40566B',anchor='rm')
    panes=((345,830),(994,1480))
    rows=[r for r in byrun if r['轮次']<=3]
    maxima=[]
    draw.line((55,218,1585,218),fill='#C8D3DB',width=2)
    for index in range(2):
        a,b=panes[index]
        k=COL[index]
        maxn=max(float(r[k]) for r in rows+groups)
        spacing=(5 if maxn<50 else 10)
        upper=max(spacing*2,int(math.ceil(maxn/spacing))*spacing)
        maxima.append(upper)
        label(a,250,TITLES[index],30,bold=True)
        label(a,293,'帧/秒   ·   越高越好' if index==0 else '次/分钟   ·   越少越好',20,color='#40566B')
        for t in range(0,upper+1,spacing):
            xp=round(a+(b-a)*t/upper)
            draw.line((xp,352,xp,817),fill='#DFE7EB',width=1)
            label(xp,330,str(t),17,anchor='mm',color='#53657A')
    for ti,terrain in enumerate(TERRAINS):
        top=361+ti*159
        label(55,top+57,coarse[ti],31,bold=True)
        if ti:
            draw.line((55,top-21,1585,top-21),fill='#C8D3DB',width=2)
        for mi,mode in enumerate(MODES):
            y=top+mi*43+14
            label(157,y,mode,20,color=C[mi],bold=mi==2)
            subset=[r for r in rows if r['地形']==terrain and r['配置']==mode]
            allr=next((r for r in groups if r['地形']==terrain and r['配置']==mode),None)
            if allr is None:
                continue
            for index,(a,b) in enumerate(panes):
                k=COL[index]
                def xp(v): return round(a+(b-a)*v/maxima[index])
                xs=[xp(r[k]) for r in subset]
                if xs:
                    draw.line((min(xs),y,max(xs),y),fill='#B9C7D0',width=2)
                for r,xx in zip(subset,xs):
                    v=y+(r['轮次']-2)*8
                    draw.ellipse((xx-6,v-6,xx+6,v+6),fill='white',outline=C[mi],width=2)
                xx=xp(allr[k]);rad=7
                draw.polygon(((xx,y-rad),(xx+rad,y),(xx,y+rad),(xx-rad,y)),fill=C[mi])
                label(b+66,y,f"{allr[k]:.1f}",21,color=C[mi],bold=True,anchor='rm')
    draw.line((55,849,1585,849),fill='#C8D3DB',width=2)
    label(55,886,'自动模式下 spark 每 10 毫秒请求服务器线程栈。手动模式关闭后台采样，保留手动分析。',20,color='#40566B')
    label(55,927,'图中合并值按原始帧间隔计算。磁盘手动第 4 轮作为独立复测，见报告。',20,color='#40566B')
    image.save(out/'航线稳定性.png',optimize=False)

def report(byrun,groups,phases,out,partial):
    T=TERRAINS; M=MODES
    def g(t,m):return next(r for r in groups if r['地形']==t and r['配置']==m)
    def fmt(r,metric,precision=1):return f'{r[metric]:.{precision}f}'
    def triplet(m,k,precision=1):return '、'.join(fmt(g(t,m),k,precision) for t in T)
    def trow(xs): return '| '+' | '.join(map(str,xs))+' |'
    formal=[r for r in byrun if r['统计组']=='预定正式']
    extra=next((r for r in byrun if r['统计组']=='独立补测'),None)
    txt=['# 高速航线的帧时与服务器稳定性','',
         ('正在收集正式数据。' if partial else '同一条高速 VS 载机航线共完成 27 轮正式实飞，另有 1 轮独立磁盘复测。')+
         ' 每轮连续执行两次从高速减到低速、再加速回到高速的过程，第三人称乘员视角覆盖整个统计窗口。',
         '', '![三种配置在三种地形的逐轮散点与合并结果](航线稳定性.png)','',
         '## 同样开启后台采样时，换模组版本的变化','',
         f'地形依次为全新、磁盘已有、已驻留。旧 C127 的 1% low 依次为 {triplet(M[0],"1% low FPS")} FPS，R9 为 {triplet(M[1],"1% low FPS")} FPS。'
         f' 相同次序下，每分钟超过 50 毫秒的帧从 {triplet(M[0],">50 每分钟")} 次变为 {triplet(M[1],">50 每分钟")} 次。',
         '','## 同一 R9 包切换为手动性能分析时的变化','',
         f'全新、磁盘已有、已驻留的 1% low 分别为 {triplet(M[2],"1% low FPS")} FPS，每分钟超过 50 毫秒的帧分别有 {triplet(M[2],">50 每分钟")} 次。'
         ' 下表按地形列出平均帧率、尾部帧时及服务器操作耗时，可据此区分屏幕停顿和服务器停顿。','',
         trow(['地形','配置','均帧 FPS','1% low FPS','P99 ms','>50 次 / 每分钟','>100 次 / 每分钟','最长帧 ms','最长连续慢帧','减速段 TPS','减速最慢 tick ms']),
         trow(['---']*11)]
    for r in groups:
        txt.append(trow([r['地形'],r['配置'],fmt(r,'平均FPS'),fmt(r,'1% low FPS'),fmt(r,'P99 毫秒'),
                         f'{r[">50 毫秒次数"]} / {r[">50 每分钟"]:.1f}',
                         f'{r[">100 毫秒次数"]} / {r[">100 每分钟"]:.1f}',
                         fmt(r,'最长帧毫秒'),r['最长连续>50帧数'],fmt(r,'减速及低速TPS',2),fmt(r,'减速及低速最长tick毫秒')]))
    txt+=['','## 慢帧集中在哪一段','',
          trow(['配置','加速','高速','减速','低速','合计 >50 ms','合计 >100 ms']),
          trow(['---']*7)]
    for m in M:
        p=[r for r in phases if r['配置']==m and r['轮次']<=3]
        counts=[sum(r['>50 毫秒次数'] for r in p if r['阶段代码'].startswith(prefix)) for prefix in ('up','high','down','low')]
        txt.append(trow([m,*counts,sum(counts),sum(r['>100 毫秒次数'] for r in p)]))
    txt+=['', '每一帧的实飞编号、具体阶段、毫秒数、航线 tick、原始 CSV 行号与起止纳秒见[慢帧明细](慢帧明细.csv)。'
          ' 八个阶段各自的帧数与时长见[各阶段数据](各阶段.csv)。','',
          '## 逐轮变化与独立复测','']
    for terrain in T:
        rr=[r for r in formal if r['地形']==terrain and r['配置']==M[2]]
        values='、'.join(fmt(r,'1% low FPS') for r in rr)
        rates='、'.join(fmt(r,'>50 每分钟') for r in rr)
        txt.append(f'- {terrain}，R9 手动各轮 1% low 为 {values} FPS，对应慢帧为每分钟 {rates} 次。')
    if extra:
        txt+=['',f'额外的磁盘 R9 手动第 4 轮平均 {extra["平均FPS"]:.1f} FPS，1% low 为 {extra["1% low FPS"]:.1f} FPS，P99 为 {extra["P99 毫秒"]:.1f} 毫秒。'
                 f' 超过 50 毫秒 {extra[">50 毫秒次数"]} 帧（{extra[">50 每分钟"]:.1f} 次/分钟），超过 100 毫秒 {extra[">100 毫秒次数"]} 帧，最长 {extra["最长帧毫秒"]:.1f} 毫秒。'
                 f' 减速及低速 {extra["减速及低速TPS"]:.2f} TPS，最慢 tick 为 {extra["减速及低速最长tick毫秒"]:.1f} 毫秒。正式表格保留预定的头三轮。']
    txt+=['', '## 实验边界与复算方式','',
          '- 每轮为同一世界种子 742011、同一架飞机、同一条路线。全新地形是模板内从未生成的路段。磁盘已有指存在已生成列的存档，无强制驻留。已驻留指航线减速核心列已由区块票保持加载。',
          '- 台架与 PCL 最近一次启动原存档的初始窗口都是 854 × 480。原版细节距离 13 区块，远景 256 区块，模拟距离 6，开启垂直同步，帧率上限 120。手动放大窗口或全屏后的帧率尚未验证。每个组合三轮，数据给出观测范围。',
          '- 自动模式由 spark 每 10 毫秒请求一次服务器线程栈，可能影响服务器和同一进程的渲染。手动模式关闭后台取样，仍可发起手动分析。三组均保留台架自身的飞行记录。',
          '- 预定的磁盘手动第 1 轮与一次单核后台字节码核查短暂重叠（约 15:40:20 至 15:41）。该轮保留在正式比较中，额外第 4 轮独立列出。此重叠无法单独归因为某帧的耗时。',
          '- 逐对相减相邻渲染帧的起点纳秒，以起点所在阶段归类。仅取 down1 至 high2 八个连续航线阶段，剔除接近、启动和退出。平均 FPS = 帧间隔数 / 总秒数。1% low 取耗时最长的向上取整 1% 帧的平均时长，再换算 FPS。P99 为排序后向上取整 99% 对应的毫秒数。',
          '- 慢帧用严格大于 50 和 100 毫秒计数，再按入选帧间隔的总时长换算每分钟。最长连续慢帧只连接同一轮中相邻的 >50 毫秒帧。合并时使用全部原始帧重新计算。',
          '- 减速段包含 down1、low1、down2、low2。按终点阶段筛选连续服务器 tick 的起点间隔，用其总秒数换算 TPS。最慢 tick 按起点阶段归类，是服务器一次 tick 的实际工作时长。逐轮表也单列全程最长 tick。',
          '', '完整记录见[逐轮数据](逐轮.csv)、[正式合并数据](正式合并.csv)及[数据处理脚本](recalculate.py)。逐轮数据含原始帧与 tick 文件的目录和 SHA-256。']
    if not partial and (out/'slow-frames/说明.md').is_file():
        txt+=['','R9 手动模式五个超过 100 毫秒的帧，以及磁盘连续八帧这一段的渲染线程证据，见[逐帧诊断](slow-frames/说明.md)。']
    (out/'结果.md').write_text('\n'.join(txt)+'\n',encoding='utf8')
