"""Bundle the verified take, source PNG/WAV exports and local one-command conform."""
import argparse, json, sys, subprocess, shutil, re, math, hashlib
from pathlib import Path
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
from assemble_cut import executable
from validate_director_plan import duration,require,read_json,validate
from preflight import verify

def bundle(run,dest):
    root=run/'game/config/radaraddon/director'
    plan=read_json(root/'director_plan.json')
    key=plan['takeId']
    file=root/'takes'/(key+'.json')
    require(hashlib.sha256(file.read_bytes()).hexdigest() in (root/'gate.txt').read_text(),'take changed')
    take,shots=verify(root,file,save=False)
    validate(plan,take)
    dest.mkdir(exist_ok=False,parents=True)
    for name in ('director_plan.json','batch1.json','batch2.json','stage.txt','squads.txt','headings.txt','s50_gait.csv',
                 'raw_client.json','action.jsonl','clock.txt','gate.txt','metrics.json','fx.json','clearance.json'):
        shutil.copy2(root/name,dest/name)
    for name in ('takes','exports'):shutil.copytree(root/name,dest/name)
    movie='final_cut_38s_v2.mp4'
    shutil.copy2(run/movie,dest/movie)
    if (run/'gate-regression.txt').is_file():shutil.copy2(run/'gate-regression.txt',dest/'gate-regression.txt')
    for name,output in [('logs/latest.log','director-trace.txt'),('checks.txt','stage-checks.txt')]:
        source=run/'game'/name
        subprocess.run([sys.executable,'-B',HERE.parents[1]/'ai/workspace.py','log',source,'--groups','1','--frames','1'],
                       check=True,stdout=subprocess.DEVNULL)
        lines=source.read_text('utf-8',errors='replace').splitlines()
        if name!='checks.txt':
            lines=[f'{i} {s}' for i,s in enumerate(lines,1) if '[DirectorTrace]' in s or '[导演]' in s]
        (dest/output).write_text('\n'.join(lines)+'\n','utf8')
    trace=(dest/'director-trace.txt').read_text('utf8').splitlines()
    cameras=[s for s in trace if ' camera=' in s and 'delta=' in s]
    ships=[s for s in trace if 'transformError=' in s]
    guns=[s for s in trace if 'BE=radaraddon:heavymachinegun' in s]
    synched=sum('delta=0.0 entities=true blockEntities=true flywheel=INSTANCING layerPasses=5' in s for s in cameras)
    loaded=sum('loaded=true fallback=false' in s and 'missing=0' in s for s in ships)
    stats=dict(take=key,ticks=take['durationTicks'],summary=take['summary'],stageSamples=len(cameras),
               synchronizedSamples=synched,residentSamples=loaded,shipSamples=len(ships),
               hmgChecks=len(guns),hmgBER=sum('BER=true' in s for s in guns),
               hmgVisible=sum('frustum=true' in s for s in guns),
               hmgVisibleBER=sum('frustum=true' in s and 'BER=true' in s for s in guns))
    stats['actors']={}
    for model,uid in {**take['fieldSurvey']['ships'],'fighter':take['fieldSurvey']['plane']['id']}.items():
        subset=[s for s in ships if ' ship='+uid[5:]+' ' in s]
        stats['actors'][model]=dict(id=uid,samples=len(subset),
            resident=sum('loaded=true fallback=false' in s for s in subset),
            maxError=max((float(re.search(r'transformError=(\S+)',s)[1]) for s in subset),default=None),
            maxContraptions=max((int(re.search(r'contraptions=(\d+)',s)[1]) for s in subset),default=0),
            maxDispatched=max((int(re.search(r'dispatch=(\d+)',s)[1]) for s in subset),default=0))
    (dest/'capture.json').write_text(json.dumps(stats,indent=2),'utf8')
    print({k:v for k,v in stats.items() if k!='summary'})
    evidence=(dest/'stage-checks.txt').read_text('utf8')
    require(evidence.index('PREFLIGHT PASS - ready')<evidence.index('export batch1.json') and
            evidence.index('batch 1 complete')<evidence.index('export batch2.json') and
            'PASS promo' in evidence,'sequence or preflight missing')
    require('source-clock soldier pose proxies 24' in evidence,'missing infantry doubles')
    require(len(cameras)>0 and len(cameras)==synched and loaded==len(ships) and all(v['samples'] for v in stats['actors'].values()),
            'incomplete camera or ship residency diagnostics')
    require(stats['hmgVisibleBER'] and stats['actors']['s50']['maxDispatched'] and
            stats['actors']['n1000']['maxDispatched'],'no live mount render observed')
    tools=dest/'tools/director'
    (tools/'promo').mkdir(parents=True)
    for name in ('assemble_promo.py','assemble_cut.py','battle_audio.py','validate_director_plan.py'):
        shutil.copy2(HERE.parent/name,tools/name)
    shutil.copy2(HERE/'audit.py',tools/'promo/audit.py')
    for name in ('fallout/wind','engine_loop','naval_cannon_fire','warium_farblast','warium_explosionsmall','warium_smallexplosiondistant'):
        sound=Path(name+'.ogg')
        target=dest/'exports'/key/'sound'/sound
        target.parent.mkdir(exist_ok=True,parents=True)
        shutil.copy2(HERE.parents[2]/'src/main/resources/assets/radaraddon/sounds'/sound,target)
    (dest/'rebuild.cmd').write_text('\n'.join(['@echo off','setlocal','cd /d "%~dp0"','set PYTHONUTF8=1',
        r'python -B tools\director\assemble_promo.py director_plan.json --bgm "%USERPROFILE%\Desktop\202612270631.mp4" -o rebuilt.mp4 --force',
        'if errorlevel 1 exit /b 1',r'python -B tools\director\promo\audit.py director_plan.json rebuilt.mp4 recheck',
        'exit /b %errorlevel%','']),'ascii')
    data=take['summary']['battle']
    def group(g):return format(data['sections'][g]['meanNetXZ'],'.2f')
    def advance(g):return format(data['netXZ'][g],'.2f')
    aircraft=take['fieldSurvey']['plane']
    (dest/'README.md').write_text(f"""# 黄昏战线

[播放 37.8 秒成片](final_cut_38s_v2.mp4) · [抽帧总览](review.jpg) · [半秒间隔预览](sequence.jpg)

N1000 与步兵从一侧推进，迎击 S50 和 N90M。炮弹击中对方侧翼土堤。片中步兵用原生射线武器，车炮和重机枪使用 CBC 弹丸。飞机按编排的 VS 航线飞行。回放依据实录事件和轨迹补绘炮口闪光、曳光、烟尘和飞机尾烟。

| 实录项目 | 实测 |
| --- | --- |
| 主壕连续长度 | {data['continuousTrench']:.0f} 格 |
| Alpha 和 Bravo 班平均净位移 | {group('alpha')} 和 {group('bravo')} 格 |
| N1000、S50、N90M 净位移 | {advance('n1000')}、{advance('s50')}、{advance('n90m')} 格 |
| 战斗机 | {aircraft['blueprint']} · {aircraft['id']} |

[导出前统计](gate.txt)和[片场时序记录](stage-checks.txt)保留验收和放行顺序。逐发实测保存在 action.jsonl，按 projectileId 配对。原始客户端录制保存在 raw_client.json。合并后的 [take](takes/{key}.json) 在 summary.battle 中按班组、车型和发射源列出计数。命中代表实块接触，不等于载具受损。

[剪辑计划](director_plan.json)以 30 fps 输出 1134 帧。第 25.5 至 29.5 秒为 0.8 倍速，配乐短时降低 3.6 dB，第 30 秒恢复。最后 24 帧淡出。[逐帧检查](audit/report.json)包含各段的亮度、时间戳、声轨响度及缺失资源统计。

双击 rebuild.cmd 可用保留的 PNG 和 WAV 重新生成 rebuilt.mp4。需要 Python 3.11 或更新版本、FFmpeg，以及原桌面文件 202612270631.mp4。此操作不会启动游戏或覆盖成片。效果音使用本地游戏资源，包内两个空文件的替代记录保存在 capture.json 的 summary.soundSubstitutions。
""",'utf8')

def stills(dest):
    movie=dest/'final_cut_38s_v2.mp4'
    ff=executable()
    def export(destfile,*args):
        subprocess.run([ff,'-loglevel','error','-y','-nostdin',*args,'-an','-frames:v','1','-threads','2',str(destfile)],check=True)
    start=0
    frames={}
    for clip in read_json(dest/'director_plan.json')['timeline']:
        name=clip['camId']
        length=duration(clip)
        offsets=[.48*length]
        if name in ('first_fire','salvo','counter','detonation'):
            offsets=[min(length-.04,clip['weaponCues'][0]['offset']+.07)]
        if name=='stride':offsets=[.18,.7,1.2,1.85]
        if name in ('charge','air','shoulder'):offsets=[.31*length,.67*length]
        if name=='withdraw':offsets=[1.15,2.39]
        if name=='parapet':offsets=[.34,.67]
        if name=='shoulder':offsets=[.51,.61,1.3]
        if name=='air':offsets=[.38,.8,1.22]
        for offset in offsets:frames[round(30*(start+offset))]=name
        start+=length
    frames.update({3:'opening',431:'hmg',749:'exchange',900:'impact',960:'advance',1105:'overview'})
    frames=dict(sorted(frames.items()))
    out=dest/'stills'
    out.mkdir(exist_ok=True)
    for n,name in frames.items():
        export(out/('%04d_%s.png'%(n,name)),'-ss',f'{n/30:.9f}','-i',str(movie))
    export(dest/'review.jpg','-i',str(movie),'-vf',"select='"+'+'.join('eq(n,%d)'%i for i in frames)+
           f"',scale=448:252,tile=4x{math.ceil(len(frames)/4)}",'-q:v','2')
    export(dest/'sequence.jpg','-i',str(movie),'-vf',"select='not(mod(n,15))',scale=272:154,tile=5x16",'-q:v','2')

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('run',type=Path)
    parser.add_argument('dest',type=Path)
    args=parser.parse_args()
    bundle(args.run,args.dest)
    stills(args.dest)
    subprocess.run([sys.executable,'-B',HERE/'audit.py',args.dest/'director_plan.json',args.dest/'final_cut_38s_v2.mp4',args.dest/'audit'],check=True)
