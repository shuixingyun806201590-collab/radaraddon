from pathlib import Path
import csv,json,sys
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.font_manager import FontProperties
p=Path(__file__).resolve().parent
data=json.loads(Path(sys.argv[1]).read_text(encoding='utf-8'))
assert len(data)==6 and all(x['routeQualified'] and not x['photos'] for x in data)
rows=[]
for i in range(3):
 pair=sorted(data[i*2:i*2+2],key=lambda x:x['clouds'])
 assert [x['clouds'] for x in pair]==[False,True]
 for r in pair:
  f=r['frames'];rows.append(dict(round=i+1,clouds='on' if r['clouds'] else 'off',low=f['fps1pctLow'],p95=f['p95Ms'],median=f['medianMs'],max=f['worstMs'],over50=f['thresholdsMs']['50.0']['count'],over50PerMinute=f['thresholdsMs']['50.0']['perMinute'],tps=r['server']['tps'],run=r['run']))
out=Path(sys.argv[1]).with_suffix('')
with out.with_suffix('.csv').open('w',encoding='utf-8-sig',newline='') as f:
 writer=csv.DictWriter(f,fieldnames=list(rows[0]));writer.writeheader();writer.writerows(rows)
font=FontProperties(fname='C:/Windows/Fonts/msyh.ttc')
plt.rcParams['font.family']=font.get_name();plt.rcParams['axes.unicode_minus']=False
fig,axes=plt.subplots(1,3,figsize=(14,4.6),layout='constrained')
combined=any(r.get('comparisonMode')=='clouds-plus-gc' for r in data)
for on,color,label in [('off','#3178b4','原有云层 / 原调度' if combined else '原有云层'),('on','#e88a27','体积云 / 3+3 调度' if combined else '新体积云')]:
 selected=[r for r in rows if r['clouds']==on];x=[r['round'] for r in selected]
 for ax,key in zip(axes,['low','p95','over50PerMinute']):
  y=[r[key] for r in selected];ax.plot(x,y,'o-',color=color,label=label,linewidth=2)
  for a,b in zip(x,y):ax.annotate(f'{b:.1f}',(a,b),xytext=(0,8 if on=='off' else -16),textcoords='offset points',ha='center',fontsize=10,color=color)
axes[0].axhline(30,color='#8a8a8a',linestyle='--',linewidth=1,label='30 帧目标')
for ax,title,ylabel in zip(axes,['1% low','95% 帧耗时','超过 50 毫秒的帧'],['帧/秒，越高越好','毫秒，越低越好','次/分钟，越少越好']):
 ax.set_title(title);ax.set_ylabel(ylabel);ax.set_xticks([1,2,3],['第 1 轮','第 2 轮','第 3 轮']);ax.grid(axis='y',alpha=.2);ax.set_ylim(0,ax.get_ylim()[1]*1.2)
axes[0].legend(loc='best',fontsize=9)
fig.suptitle(('云层与清理调度 · 发布候选同航线对照' if combined else '动态云层 · 同航线配对实测')+'\n13 区块 / 256 远景 · 1600×900 · 全新地形 · 无截图录制',fontsize=15)
fig.savefig(out.with_suffix('.png'),dpi=140)
print(out.with_suffix('.png'));print(json.dumps(rows,ensure_ascii=False,indent=2))
